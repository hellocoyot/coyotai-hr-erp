package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.application.DayCalculator.Entry;
import ai.coyot.hr.attendance.application.DayCalculator.OvertimeRule;
import ai.coyot.hr.attendance.domain.AttendanceCorrection;
import ai.coyot.hr.attendance.domain.AttendanceDay;
import ai.coyot.hr.attendance.domain.AttendanceDay.OvertimeStatus;
import ai.coyot.hr.attendance.domain.ExtraShift;
import ai.coyot.hr.attendance.domain.Punch;
import ai.coyot.hr.attendance.infrastructure.AttendanceDayRepository;
import ai.coyot.hr.attendance.infrastructure.ExtraShiftRepository;
import ai.coyot.hr.attendance.infrastructure.PunchRepository;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.ModuleLookup;
import ai.coyot.hr.tenancy.application.TenantContext;
import ai.coyot.hr.workflow.ApprovalFinished;
import ai.coyot.hr.workflow.ApprovalType;
import ai.coyot.hr.workflow.Approvals;
import ai.coyot.hr.workflow.StepDef;
import ai.coyot.hr.workflow.StepKind;
import ai.coyot.hr.workflow.WorkflowException;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Works out each person's days from their punches, shift and calendar, keeps the result, and asks for approval of
 * overtime and of work on a day off. The arithmetic itself is {@link DayCalculator}. Locked months are never touched.
 * Overtime is only counted, and both are only sent for approval, once the day is closed.
 */
@Service
public class DailyAttendance {

    static final String OVERTIME_TYPE = "attendance.overtime";
    static final String DAY_OFF_TYPE = "attendance.dayoff";
    static final String EXTRA_SHIFT_TYPE = "attendance.extrashift";
    static final int MOST_DAYS = WorkCalendar.MOST_DAYS;

    private final WorkCalendar calendar;
    private final PunchRepository punches;
    private final AttendanceDayRepository days;
    private final AttendanceRules rules;
    private final AttendanceLocks locks;
    private final PeopleLookup people;
    private final OrganizationLookup organization;
    private final Approvals approvals;
    private final Clock clock;

    private final ai.coyot.hr.attendance.infrastructure.AttendanceCorrectionRepository corrections;
    private final CorrectionPayload payload;
    private final ModuleLookup modules;
    private final JdbcTemplate jdbc;
    private final PunchDating dating;
    private final ExtraShiftRepository extraShifts;
    private final org.springframework.beans.factory.ObjectProvider<LeaveOnDays> leave;
    private final org.springframework.context.ApplicationEventPublisher events;

    DailyAttendance(WorkCalendar calendar, PunchRepository punches, AttendanceDayRepository days,
            AttendanceRules rules, AttendanceLocks locks, PeopleLookup people, OrganizationLookup organization,
            Approvals approvals, Clock clock, ai.coyot.hr.attendance.infrastructure.AttendanceCorrectionRepository corrections,
            CorrectionPayload payload, ModuleLookup modules, JdbcTemplate jdbc,
            PunchDating dating, ExtraShiftRepository extraShifts,
            org.springframework.beans.factory.ObjectProvider<LeaveOnDays> leave,
            org.springframework.context.ApplicationEventPublisher events) {
        this.events = events;
        this.leave = leave;
        this.extraShifts = extraShifts;
        this.dating = dating;
        this.jdbc = jdbc;
        this.modules = modules;
        this.calendar = calendar;
        this.punches = punches;
        this.corrections = corrections;
        this.payload = payload;
        this.days = days;
        this.rules = rules;
        this.locks = locks;
        this.people = people;
        this.organization = organization;
        this.approvals = approvals;
        this.clock = clock;
    }

    /**
     * Calculates (again) the days of one person from {@code from} to {@code to}. Days in the future and days in a locked
     * month are left alone. A day on which Attendance was switched off stays empty, unless it has a punch or an approved
     * correction. Returns how many days were written. No permission check: callers do that.
     */
    @Transactional
    public int recalculate(UUID employeeId, LocalDate from, LocalDate to) {
        if (to.isBefore(from) || from.plusDays(MOST_DAYS).isBefore(to)) {
            throw new AttendanceException("calendar.range");
        }
        PunchDating.oneAtATime(jdbc, employeeId);
        var now = clock.instant();
        var rulesByDay = rules.byDay();
        var worked = calendar.days(employeeId, from, to);
        var employed = people.employedDays(employeeId, from, to);
        var stored = new HashMap<LocalDate, AttendanceDay>();
        days.findByEmployeeIdAndWorkDateBetweenOrderByWorkDateAsc(employeeId, from, to)
                .forEach(d -> stored.put(d.getWorkDate(), d));
        var byDay = new HashMap<LocalDate, List<Punch>>();
        // Two days more on each side: a duty may have begun before the stretch, or go on after it.
        punches.findByEmployeeIdAndBusinessDateBetweenOrderByPunchedAtAscIdAsc(employeeId, from.minusDays(2), to.plusDays(2)).stream()
                .filter(p -> !p.isCancelled()).forEach(p -> byDay.computeIfAbsent(p.getBusinessDate(), k -> new ArrayList<>()).add(p));
        var zones = new HashMap<UUID, ZoneId>();
        var written = 0;
        var requests = corrections.findByEmployeeIdAndWorkDateBetweenOrderByWorkDateAscCreatedAtAsc(employeeId, from, to);
        var regularized = new HashMap<LocalDate, DayCalculator.Override>();
        requests.stream().filter(c -> c.getStatus() == AttendanceCorrection.Status.APPROVED && c.getEffect() != null)
                .forEach(c -> regularized.put(c.getWorkDate(), DayCalculator.Override.valueOf(c.getEffect().name())));
        var credited = requests.stream().filter(c -> c.getStatus() == AttendanceCorrection.Status.APPROVED && c.isCreditMissedTime())
                .map(AttendanceCorrection::getWorkDate).collect(java.util.stream.Collectors.toSet());
        var extraRows = new HashMap<LocalDate, List<ExtraShift>>();
        extraShifts.findByEmployeeIdAndWorkDateBetweenAndRemovedFalse(employeeId, from.minusDays(3), to.plusDays(3))
                .forEach(e -> extraRows.computeIfAbsent(e.getWorkDate(), k -> new ArrayList<>()).add(e));
        var around = new Around(employeeId, worked, byDay, extraRows.keySet());
        var longest = longestDuties(around, from, to, zones);
        var onLeave = leave.stream().findFirst().map(l -> l.approved(employeeId, from, to)).orElse(Map.of());
        var breaks = modules.breaksOf(TenantContext.current().tenantId(), "attendance");
        for (var day : worked) {
            var dayRules = rulesByDay.apply(day.date());
            var rule = new OvertimeRule(dayRules.overtimeMinMinutes(), dayRules.overtimeDailyLimitMinutes());
            var existing = stored.get(day.date());
            var location = day.locationId();
            var zone = location == null ? null : zones.computeIfAbsent(location, this::zone);
            var punched = byDay.getOrDefault(day.date(), List.of());
            if (zone == null && !punched.isEmpty()) {
                zone = zone(punched.getFirst().getLocationId());
            }
            var isEmployed = employed.contains(day.date());
            if (zone == null) {
                if (existing != null && existing.getStatus() != AttendanceDay.Status.NOT_EMPLOYED) {
                    write(existing, DayCalculator.calculate(day, false, List.of(), true, rule), day, now, dayRules, null, false, 0, null);
                    written++;
                }
                forget(extraRows.get(day.date()));
                continue;
            }
            var today = now.atZone(zone).toLocalDate();
            if (day.date().isAfter(today) || locks.isLockedFor(employeeId, day.date())
                    || (existing != null && locks.isLockedAt(existing.getLocationId(), day.date()))) {
                continue;
            }
            var entries = new ArrayList<Entry>();
            for (var p : punched) {
                entries.add(new Entry(p.getKind() == Punch.Kind.IN, p.getPunchedAt().atZone(zone).toLocalDateTime()));
            }
            var closed = closed(day, zone, now) && !stillIn(around, day, punched, now.atZone(zone).toLocalDateTime());
            var extras = around.extra(day.date()) ? sharedOut(around, day, entries, rule, zones) : null;
            var away = isEmployed ? onLeave.get(day.date()) : null;
            var halfAway = away != null && !away.wholeDay() && day.kind() == WorkCalendar.Kind.WORKING;
            var credit = credited.contains(day.date());
            java.util.function.Function<List<Entry>, DayCalculator.Result> ownShift = own -> halfAway
                    ? DayCalculator.calculateBesideLeave(day, away.firstHalf(), isEmployed, own, closed, rule, credit)
                    : DayCalculator.calculate(day, isEmployed, own, closed, rule, credit);
            var result = extras == null ? ownShift.apply(entries) : extras.own(ownShift, isEmployed, closed);
            if (!day.punchNeeded()) {
                result = DayCalculator.withoutPunching(result, day.kind(), closed);
            }
            if (!isEmployed) {
                forget(extraRows.get(day.date()));
            }
            if (!isEmployed && existing == null) {
                continue;
            }
            if (isEmployed && punched.isEmpty() && !regularized.containsKey(day.date()) && inBreak(day, zone, breaks)) {
                // Nobody could punch: no "Absent". Only what was begun before the break has to go.
                forget(extraRows.get(day.date()));
                if (existing == null) {
                    continue;
                }
                if (day.kind() == WorkCalendar.Kind.WORKING) {
                    cancelPending(existing.getOvertimeStatus(), existing.getOvertimeRequestId());
                    cancelPending(existing.getDayOffStatus(), existing.getDayOffRequestId());
                    days.delete(existing);
                    if (existing.isWorkedOnOffDay()) {
                        days.flush();
                        dayOffWorkChanged(existing);
                    }
                    written++;
                    continue;
                }
            }
            if (!closed) { // overtime is decided once the day is over
                result = new DayCalculator.Result(result.status(), result.workedMinutes(), result.lateMinutes(),
                        result.earlyMinutes(), 0, result.workedOnOffDay(), result.firstIn(), result.lastOut(), result.creditMinutes(), 0);
            }
            var row = existing != null ? existing : new AttendanceDay(employeeId, day.date());
            if (result.status() != DayCalculator.Status.MISSING_PUNCH && result.status() != DayCalculator.Status.IN_PROGRESS) {
                row.setMarkedAbsentReason(null); // the punches were put right
            }
            result = DayCalculator.adjust(result, day.kind(), row.getMarkedAbsentReason() != null, regularized.get(day.date()));
            if (halfAway) {
                result = DayCalculator.withHalfLeave(result);
            } else if (away != null && away.wholeDay()) {
                result = DayCalculator.onLeave(result, away.paid().signum() > 0);
            }
            var duty = longest.getOrDefault(day.date(), 0);
            var tooLong = isEmployed && dayRules.longDutyMinutes() > 0 && duty > dayRules.longDutyMinutes() ? duty : 0;
            if (write(row, result, day, now, dayRules, zone, closed, tooLong, away)) {
                written++;
            }
            if (isEmployed && !day.extras().isEmpty()) {
                writeExtras(extraRows.getOrDefault(day.date(), List.of()), day, extras, row, rule, dayRules, closed, now);
            }
        }
        // A waiting request shows its approver the day as it is now.
        requests.stream().filter(c -> c.getStatus() == AttendanceCorrection.Status.OPEN && c.getApprovalRequestId() != null)
                .forEach(c -> approvals.refresh(c.getApprovalRequestId(), payload.of(c)));
        return written;
    }

    /** One task at a time for one person, until the transaction ends. For the leave module, which takes the same turn. */
    public void oneAtATime(UUID employeeId) {
        PunchDating.oneAtATime(jdbc, employeeId);
    }

    /** Leave was approved or given back on these days: those that have come are worked out again. */
    @Transactional
    public void leaveChanged(UUID employeeId, LocalDate from, LocalDate to) {
        var last = to.isAfter(lastDay()) ? lastDay() : to;
        if (!from.isAfter(last)) {
            recalculate(employeeId, from, last);
        }
    }

    /** A punch of this day was added or cancelled: the punches after it may now count for another day. */
    @Transactional
    public void punchesChanged(UUID employeeId, LocalDate day) {
        var moved = dating.settle(employeeId, day, day);
        moved.add(day);
        around(employeeId, moved);
    }

    /** An extra shift was added or removed on this day: the punches near it may now count for another day. */
    @Transactional
    public void shiftsChangedOn(UUID employeeId, LocalDate day) {
        var moved = dating.settle(employeeId, day.minusDays(1), day.plusDays(1));
        moved.add(day);
        moved.removeIf(d -> d.isAfter(lastDay()));
        if (!moved.isEmpty()) {
            around(employeeId, moved);
        }
    }

    /** After a new punch: its day, and the days beside it that a long duty or an extra shift may tie to it. */
    @Transactional
    public void punched(UUID employeeId, LocalDate day) {
        around(employeeId, new java.util.TreeSet<>(java.util.Set.of(day)));
    }

    /** These days, and the ones beside them that already have a result (the days before someone's first punch stay empty). */
    private void around(UUID employeeId, java.util.SortedSet<LocalDate> chosen) {
        var beside = new java.util.TreeSet<LocalDate>();
        for (var d : chosen) {
            for (var other : List.of(d.minusDays(1), d.plusDays(1))) {
                if (!chosen.contains(other) && days.findByEmployeeIdAndWorkDate(employeeId, other).isPresent()) {
                    beside.add(other);
                }
            }
        }
        chosen.forEach(d -> recalculate(employeeId, d, d));
        beside.forEach(d -> recalculate(employeeId, d, d));
    }

    /**
     * The person's shift or calendar changed for past days: works out again which day each punch counts for, then the
     * days themselves. Days before {@code from} only change when a punch of theirs is for the shift of {@code from}.
     */
    @Transactional
    public int calendarChanged(UUID employeeId, LocalDate from, LocalDate to) {
        var outside = dating.settle(employeeId, from, to);
        outside.removeIf(d -> !d.isBefore(from) && !d.isAfter(to));
        var count = recalculate(employeeId, from, to);
        for (var day : outside) {
            count += recalculate(employeeId, day, day);
        }
        return count;
    }

    /** Calculates again, for each person who has days with this shift from that date, up to today. */
    @Transactional
    public int recalculateShiftUsers(UUID shiftId, LocalDate from) {
        var to = lastDay();
        if (from.isAfter(to)) {
            return 0;
        }
        var start = from.plusDays(MOST_DAYS).isBefore(to) ? to.minusDays(MOST_DAYS) : from;
        var count = 0;
        var ids = new java.util.LinkedHashSet<>(days.employeesWithShiftSince(shiftId, from));
        extraShifts.findByShiftIdAndWorkDateGreaterThanEqualAndRemovedFalse(shiftId, from).forEach(e -> ids.add(e.getEmployeeId()));
        for (var id : ids) {
            count += calendarChanged(id, start, to);
        }
        return count;
    }

    /** One person from a date up to today (at most the last 400 days), when they have any calculated days. */
    @Transactional
    public void recalculateFrom(UUID employeeId, LocalDate from) {
        stretch(employeeId, from).ifPresent(start -> recalculate(employeeId, start, lastDay()));
    }

    /** The same, also for someone who has no calculated days yet. */
    @Transactional
    public void calculateFrom(UUID employeeId, LocalDate from) {
        var to = lastDay();
        if (!from.isAfter(to)) {
            recalculate(employeeId, from.plusDays(MOST_DAYS).isBefore(to) ? to.minusDays(MOST_DAYS) : from, to);
        }
    }

    /** The same after a change of shift, branch or weekly offs: the punches may count for other days now. */
    @Transactional
    public void calendarChangedFrom(UUID employeeId, LocalDate from) {
        stretch(employeeId, from).ifPresent(start -> calendarChanged(employeeId, start, lastDay()));
    }

    private java.util.Optional<LocalDate> stretch(UUID employeeId, LocalDate from) {
        var to = lastDay();
        if (from.isAfter(to) || !days.existsByEmployeeId(employeeId)) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(from.plusDays(MOST_DAYS).isBefore(to) ? to.minusDays(MOST_DAYS) : from);
    }

    /** The latest date it can be anywhere now; {@link #recalculate} leaves out the days a branch has not reached. */
    private LocalDate lastDay() {
        return clock.instant().atZone(ZoneOffset.UTC).toLocalDate().plusDays(1);
    }

    /** True when the day is over for the branch: past midnight, and past the 4-hour window after a night shift. */
    static boolean closed(WorkCalendar.WorkDay day, ZoneId zone, Instant now) {
        var local = now.atZone(zone).toLocalDateTime();
        var limit = day.date().plusDays(1).atStartOfDay();
        var shift = day.shift();
        if (shift != null && !shift.flexible() && shift.crossesMidnight()) {
            var end = day.date().plusDays(1).atTime(shift.endTime()).plus(PunchDays.AFTER_NIGHT_SHIFT);
            if (end.isAfter(limit)) {
                limit = end;
            }
        }
        var extra = PunchDays.extraEndNextDay(day);
        if (extra != null && extra.plus(PunchDays.AFTER_NIGHT_SHIFT).isAfter(limit)) {
            limit = extra.plus(PunchDays.AFTER_NIGHT_SHIFT);
        }
        return !local.isBefore(limit);
    }

    /** After midnight: the person is still in, and a punch-out now would still close the day. */
    private boolean stillIn(Around around, WorkCalendar.WorkDay day, List<Punch> punched, java.time.LocalDateTime local) {
        var next = day.date().plusDays(1);
        if (punched.isEmpty() || punched.getLast().getKind() != Punch.Kind.IN) {
            return false;
        }
        if (around.extra(day.date())) {
            return !around.punches(next).stream().findFirst().filter(p -> p.getKind() == Punch.Kind.OUT).isPresent()
                    && !local.isAfter(PunchDays.lastOutOfDuty(day, around.day(next), List.of()));
        }
        if ( local.isAfter(next.atTime(PunchDays.AFTER_OTHER_SHIFTS))) {
            return false;
        }
        return !local.isAfter(PunchDays.lastOut(day, around.day(next), List.of()));
    }

    /** True when Attendance went off before this day was over, and came back on a later day (or is still off). */
    private static boolean inBreak(WorkCalendar.WorkDay day, ZoneId zone, List<ModuleLookup.Break> breaks) {
        return breaks.stream().anyMatch(b -> !closed(day, zone, b.offAt())
                && (b.onAt() == null || day.date().isBefore(b.onAt().atZone(zone).toLocalDate())));
    }

    /** Saves the result when anything changed, and sends what now needs approval. Returns whether it did. */
    private boolean write(AttendanceDay row, DayCalculator.Result r, WorkCalendar.WorkDay day, Instant now,
            AttendanceRules.DayRules rules, ZoneId zone, boolean closed, int longDuty, LeaveOnDays.DayLeave away) {
        var paidLeave = away == null ? java.math.BigDecimal.ZERO : away.paid();
        var unpaidLeave = away == null ? java.math.BigDecimal.ZERO : away.unpaid();
        var status = AttendanceDay.Status.valueOf(r.status().name());
        var shiftId = day.shift() == null ? null : day.shift().id();
        var firstIn = r.firstIn() == null || zone == null ? null : r.firstIn().atZone(zone).toInstant();
        var lastOut = r.lastOut() == null || zone == null ? null : r.lastOut().atZone(zone).toInstant();
        var sameOvertime = r.overtimeMinutes() == row.getOvertimeMinutes()
                && (r.overtimeMinutes() == 0 || row.getOvertimeStatus() != OvertimeStatus.NONE);
        var dayOffAsks = closed && r.workedOnOffDay() && rules.dayOffNeedsApproval();
        var sameDayOff = sameDayOff(row, r, status, dayOffAsks);
        var unchanged = row.getId() != null && row.getStatus() == status && row.getWorkedMinutes() == r.workedMinutes()
                && row.getLateMinutes() == r.lateMinutes() && row.getEarlyMinutes() == r.earlyMinutes()
                && row.getCreditMinutes() == r.creditMinutes()
                && row.getOverLimitMinutes() == r.overLimitMinutes() && row.getLongDutyMinutes() == longDuty
                && row.getPaidLeaveDays().compareTo(paidLeave) == 0 && row.getUnpaidLeaveDays().compareTo(unpaidLeave) == 0
                && row.isWorkedOnOffDay() == r.workedOnOffDay() && sameOvertime && sameDayOff
                && java.util.Objects.equals(row.getLocationId(), day.locationId())
                && java.util.Objects.equals(row.getShiftId(), shiftId)
                && java.util.Objects.equals(row.getFirstIn(), firstIn) && java.util.Objects.equals(row.getLastOut(), lastOut);
        if (unchanged) {
            return false;
        }
        var concernsDayOff = row.isWorkedOnOffDay() || r.workedOnOffDay();
        if (!sameOvertime) {
            cancelPending(row.getOvertimeStatus(), row.getOvertimeRequestId());
            row.setOvertimeRequestId(null);
            row.setOvertimeMinutes(r.overtimeMinutes());
            row.setOvertimeStatus(r.overtimeMinutes() == 0 ? OvertimeStatus.NONE
                    : rules.overtimeNeedsApproval() ? OvertimeStatus.PENDING : OvertimeStatus.APPROVED);
        }
        if (!sameDayOff) {
            cancelPending(row.getDayOffStatus(), row.getDayOffRequestId());
            row.setDayOffRequestId(null);
            row.setDayOffStatus(dayOffAsks ? OvertimeStatus.PENDING : OvertimeStatus.NONE);
        }
        row.setStatus(status);
        row.setLocationId(day.locationId());
        row.setShiftId(shiftId);
        row.setWorkedMinutes(r.workedMinutes());
        row.setLateMinutes(r.lateMinutes());
        row.setEarlyMinutes(r.earlyMinutes());
        row.setCreditMinutes(r.creditMinutes());
        row.setOverLimitMinutes(r.overLimitMinutes());
        row.setLongDutyMinutes(longDuty);
        row.setWorkedOnOffDay(r.workedOnOffDay());
        row.setPaidLeaveDays(paidLeave);
        row.setUnpaidLeaveDays(unpaidLeave);
        row.setFirstIn(firstIn);
        row.setLastOut(lastOut);
        row.setCalculatedAt(now);
        row.touch(null, now);
        var saved = days.saveAndFlush(row);
        var user = people.userIdOf(saved.getEmployeeId());
        if (user.isEmpty()) {
            if (concernsDayOff) {
                dayOffWorkChanged(saved);
            }
            return true; // no sign-in, so nobody can ask for them: HR decides on the Attendance page
        }
        var date = DATE.format(saved.getWorkDate());
        if (!sameOvertime && saved.getOvertimeStatus() == OvertimeStatus.PENDING) {
            saved.setOvertimeRequestId(approvals.submitFor(user.get(), new Approvals.Submission(OVERTIME_TYPE,
                    "Overtime on " + date + ": " + hours(saved.getOvertimeMinutes()), null, saved.getId().toString(),
                    overtimeFacts(saved, date, rules))));
        } else if (saved.getOvertimeStatus() == OvertimeStatus.PENDING && saved.getOvertimeRequestId() != null) {
            approvals.refresh(saved.getOvertimeRequestId(), overtimeFacts(saved, date, rules)); // the hours over the limit may have changed
        }
        if (!sameDayOff && saved.getDayOffStatus() == OvertimeStatus.PENDING) {
            saved.setDayOffRequestId(approvals.submitFor(user.get(), new Approvals.Submission(DAY_OFF_TYPE,
                    "Work on a day off, " + date + ": " + hours(saved.getWorkedMinutes()), null, saved.getId().toString(),
                    Map.of("Date", date, "Day off", status == AttendanceDay.Status.HOLIDAY ? "Holiday" : "Weekly off",
                            "Worked", hours(saved.getWorkedMinutes())))));
        }
        days.saveAndFlush(saved);
        if (concernsDayOff) {
            dayOffWorkChanged(saved);
        }
        return true;
    }

    /** Leave works out again what the day earns. */
    void dayOffWorkChanged(AttendanceDay day) {
        events.publishEvent(new DayOffWorkChanged(day.getEmployeeId(), day.getWorkDate()));
    }

    private static Map<String, String> overtimeFacts(AttendanceDay day, String date, AttendanceRules.DayRules rules) {
        var facts = new java.util.LinkedHashMap<String, String>();
        facts.put("Date", date);
        facts.put("Worked", hours(day.getWorkedMinutes()));
        facts.put("Overtime", hours(day.getOvertimeMinutes()));
        if (day.getOverLimitMinutes() > 0) {
            facts.put("Over the limit", hours(day.getOverLimitMinutes()) + " more, not counted (limit "
                    + hours(rules.overtimeDailyLimitMinutes()) + " a day)");
        }
        return facts;
    }

    // ----- extra shifts and long duty (docs/specs/working-time-plan.md, R2 and R4) -----

    /** A person's days and punches, also just outside the stretch that is calculated. */
    private final class Around {

        private final UUID employeeId;
        private final Map<LocalDate, WorkCalendar.WorkDay> known = new HashMap<>();
        private final Map<LocalDate, List<Punch>> byDay;
        private final java.util.Set<LocalDate> extraDays;

        Around(UUID employeeId, List<WorkCalendar.WorkDay> worked, Map<LocalDate, List<Punch>> byDay, java.util.Set<LocalDate> extraDays) {
            this.employeeId = employeeId;
            worked.forEach(d -> known.put(d.date(), d));
            this.byDay = byDay;
            this.extraDays = extraDays;
        }

        WorkCalendar.WorkDay day(LocalDate date) {
            return known.computeIfAbsent(date, d -> calendar.day(employeeId, d));
        }

        List<Punch> punches(LocalDate date) {
            return byDay.getOrDefault(date, List.of());
        }

        /** Whether this day or one beside it has an extra shift; without one the ordinary rules hold, untouched. */
        boolean extra(LocalDate date) {
            return extraDays.contains(date) || extraDays.contains(date.minusDays(1)) || extraDays.contains(date.plusDays(1));
        }

        /** The moment the person, who stayed in, went from the last shift of this day into the first of the next; else null. */
        java.time.LocalDateTime wentOn(LocalDate date, Map<UUID, ZoneId> zones) {
            var here = punches(date);
            var after = punches(date.plusDays(1));
            if (!extra(date) && !extra(date.plusDays(1)) || here.isEmpty() || after.isEmpty()
                    || here.getLast().getKind() != Punch.Kind.IN || after.getFirst().getKind() != Punch.Kind.OUT) {
                return null;
            }
            var following = Duty.following(day(date), day(date.plusDays(1)));
            if (following == null) {
                return null;
            }
            var change = Duty.change(Duty.last(Duty.expected(day(date))), following);
            return change.isAfter(local(here.getLast(), zones)) && change.isBefore(local(after.getFirst(), zones)) ? change : null;
        }
    }

    private java.time.LocalDateTime local(Punch punch, Map<UUID, ZoneId> zones) {
        var zone = zones.computeIfAbsent(punch.getLocationId(), this::zone);
        return punch.getPunchedAt().atZone(zone == null ? ZoneOffset.UTC : zone).toLocalDateTime();
    }

    /** The punches of a day shared out among its shifts. */
    private record SharedOut(Duty.Shares shares, java.time.LocalDateTime cameFrom, java.time.LocalDateTime wentTo) {

        /** The person's own shift. The day shows its real first in and last out, and is not finished before its extra shifts are. */
        DayCalculator.Result own(java.util.function.Function<List<Entry>, DayCalculator.Result> ownShift, boolean employed, boolean closed) {
            var r = ownShift.apply(shares.own().entries());
            if (!employed) {
                return r;
            }
            var open = shares.byShift().entrySet().stream().filter(e -> e.getKey() != null)
                    .anyMatch(e -> !e.getValue().entries().isEmpty() && (e.getValue().firstIn() == null || e.getValue().lastOut() == null));
            var firstIn = shares.byShift().values().stream().map(Duty.Share::firstIn).filter(java.util.Objects::nonNull)
                    .min(java.util.Comparator.naturalOrder()).orElse(null);
            var lastOut = open ? null : shares.byShift().values().stream().map(Duty.Share::lastOut).filter(java.util.Objects::nonNull)
                    .max(java.util.Comparator.naturalOrder()).orElse(null);
            return new DayCalculator.Result(open ? closed ? DayCalculator.Status.MISSING_PUNCH : DayCalculator.Status.IN_PROGRESS : r.status(),
                    r.workedMinutes(), r.lateMinutes(), r.earlyMinutes(), r.overtimeMinutes(), r.workedOnOffDay(), firstIn, lastOut,
                    r.creditMinutes(), r.overLimitMinutes());
        }

        DayCalculator.ExtraResult extra(WorkCalendar.WorkDay day, WorkCalendar.Extra extra, boolean closed, OvertimeRule rule) {
            var share = shares.of(extra.id());
            return DayCalculator.extra(day.date(), extra.shift(), share.entries(),
                    share.stayedIn() || cameFrom != null && cameFrom.equals(share.firstIn()),
                    share.stayedOn() || wentTo != null && wentTo.equals(share.lastOut()), closed, rule);
        }
    }

    private SharedOut sharedOut(Around around, WorkCalendar.WorkDay day, List<Entry> punched, OvertimeRule rule, Map<UUID, ZoneId> zones) {
        var cameFrom = around.wentOn(day.date().minusDays(1), zones);
        var wentTo = around.wentOn(day.date(), zones);
        var entries = new ArrayList<Entry>();
        if (cameFrom != null) {
            entries.add(new Entry(true, cameFrom));
        }
        entries.addAll(punched);
        if (wentTo != null) {
            entries.add(new Entry(false, wentTo));
        }
        return new SharedOut(day.extras().isEmpty() ? new Duty.Shares(java.util.Collections.singletonMap(null, new Duty.Share(entries, false, false)))
                : Duty.share(day, entries, rule.minMinutes()), cameFrom, wentTo);
    }

    /** How long the longest duty was that began on each day. */
    private Map<LocalDate, Integer> longestDuties(Around around, LocalDate from, LocalDate to, Map<UUID, ZoneId> zones) {
        var all = new ArrayList<Duty.Presence>();
        java.time.LocalDateTime cameFrom = null;
        for (var date = from.minusDays(2); !date.isAfter(to.plusDays(2)); date = date.plusDays(1)) {
            var entries = new ArrayList<Entry>();
            if (cameFrom != null) {
                entries.add(new Entry(true, cameFrom));
            }
            around.punches(date).forEach(p -> entries.add(new Entry(p.getKind() == Punch.Kind.IN, local(p, zones))));
            cameFrom = around.punches(date).isEmpty() ? null : around.wentOn(date, zones);
            if (cameFrom != null) {
                entries.add(new Entry(false, cameFrom));
            }
            for (var s : Duty.sessions(entries)) {
                if (s.in() != null && s.out() != null) {
                    all.add(new Duty.Presence(date, s.in(), s.out()));
                }
            }
        }
        return Duty.longest(all);
    }

    /** Saves what each extra shift of the day came to, and asks for its approval once the day is over. */
    private void writeExtras(List<ExtraShift> rows, WorkCalendar.WorkDay day, SharedOut shared, AttendanceDay own, OvertimeRule rule,
            AttendanceRules.DayRules rules, boolean closed, Instant now) {
        var left = Math.max(0, rules.overtimeDailyLimitMinutes() - own.getOvertimeMinutes());
        for (var extra : day.extras()) {
            var row = rows.stream().filter(e -> e.getId().equals(extra.id())).findFirst().orElseThrow();
            var r = day.punchNeeded() ? shared.extra(day, extra, closed, rule)
                    : DayCalculator.extraWithoutPunching(day.date(), extra.shift(), closed, rule);
            var asOvertime = rules.extraShiftCounts() == ExtraShift.CountsAs.OVERTIME;
            var overtime = asOvertime ? r.overtimeMinutes() : 0;
            var counted = rules.extraShiftLimited() ? Math.min(overtime, left) : overtime;
            left -= rules.extraShiftLimited() ? counted : 0;
            var state = ExtraShift.State.valueOf(r.state().name());
            var part = r.full() ? ExtraShift.Part.FULL : r.half() ? ExtraShift.Part.HALF : ExtraShift.Part.NONE;
            var asks = closed && state == ExtraShift.State.WORKED;
            // A decision holds for the hours it was made for.
            var sameHours = row.getWorkedMinutes() == r.workedMinutes();
            var same = row.getState() == state && row.getCountsAs() == rules.extraShiftCounts() && row.getPart() == part && sameHours
                    && row.getOvertimeMinutes() == counted && row.getOverLimitMinutes() == overtime - counted;
            var decided = switch (row.getApprovalStatus()) {
                case NONE -> !asks;
                case PENDING -> asks && same;
                case APPROVED, REJECTED -> asks && sameHours;
            };
            if (same && decided) {
                continue;
            }
            row.found(state, rules.extraShiftCounts(), part, r.workedMinutes(), counted, overtime - counted);
            if (!decided) {
                cancelPending(row.getApprovalStatus(), row.getApprovalRequestId());
                row.setApprovalRequestId(null);
                row.setApprovalStatus(asks ? OvertimeStatus.PENDING : OvertimeStatus.NONE);
            }
            row.touch(null, now);
            var user = people.userIdOf(row.getEmployeeId());
            if (!decided && asks && user.isPresent()) { // without a sign-in, HR decides on the Attendance page
                var date = DATE.format(row.getWorkDate());
                row.setApprovalRequestId(approvals.submitFor(user.get(), new Approvals.Submission(EXTRA_SHIFT_TYPE,
                        "Extra shift on " + date + ": " + extra.shift().name() + ", " + hours(row.getWorkedMinutes()), row.getNote(),
                        row.getId().toString(), extraFacts(row, extra.shift(), own, date))));
            }
            extraShifts.saveAndFlush(row);
        }
    }

    private static Map<String, String> extraFacts(ExtraShift row, WorkCalendar.ShiftRules shift, AttendanceDay own, String date) {
        var facts = new java.util.LinkedHashMap<String, String>();
        facts.put("Date", date);
        facts.put("Extra shift", shift.name() + ", " + shift.startTime() + " to " + shift.endTime());
        facts.put("Worked", hours(row.getWorkedMinutes()));
        facts.put("Counts as", row.getCountsAs() == ExtraShift.CountsAs.OVERTIME ? hours(row.getOvertimeMinutes()) + " overtime"
                : row.getPart() == ExtraShift.Part.FULL ? "One extra shift"
                        : row.getPart() == ExtraShift.Part.HALF ? "Half an extra shift" : "Less than half a shift: the hours only");
        if (row.getOverLimitMinutes() > 0) {
            facts.put("Over the limit", hours(row.getOverLimitMinutes()) + " more, not counted");
        }
        if (own.getLongDutyMinutes() > 0) {
            facts.put("Long duty", hours(own.getLongDutyMinutes()) + " in one go");
        }
        return facts;
    }

    /** The extra shift was removed: nobody has to decide about it any more. */
    void withdrawExtra(ExtraShift row) {
        cancelPending(row.getApprovalStatus(), row.getApprovalRequestId());
        row.setApprovalStatus(OvertimeStatus.NONE);
        row.setApprovalRequestId(null);
    }

    /** Extra shifts of a day that has no result, because the person was not employed or Attendance was switched off. */
    private void forget(List<ExtraShift> rows) {
        if (rows != null) {
            for (var row : rows) {
                if (row.getState() != ExtraShift.State.PLANNED || row.getApprovalStatus() != OvertimeStatus.NONE) {
                    withdrawExtra(row);
                    row.found(ExtraShift.State.PLANNED, row.getCountsAs(), ExtraShift.Part.NONE, 0, 0, 0);
                    row.touch(null, clock.instant());
                    extraShifts.saveAndFlush(row);
                }
            }
        }
    }

    /**
     * Whether the approval of work on a day off stays as it is. A decision holds for the hours it was made for, also when
     * the company stops asking; a waiting request goes when nothing is asked any more, and is sent again when it would
     * now show other hours or another kind of day off.
     */
    private static boolean sameDayOff(AttendanceDay row, DayCalculator.Result r, AttendanceDay.Status status, boolean asks) {
        return switch (row.getDayOffStatus()) {
            case NONE -> !asks;
            case PENDING -> asks && row.getWorkedMinutes() == r.workedMinutes() && row.getStatus() == status;
            case APPROVED, REJECTED -> r.workedOnOffDay() && row.getWorkedMinutes() == r.workedMinutes();
        };
    }

    private void cancelPending(OvertimeStatus status, UUID requestId) {
        if (status == OvertimeStatus.PENDING && requestId != null) {
            approvals.cancelBySystem(requestId);
        }
    }

    private ZoneId zone(UUID locationId) {
        if (locationId == null) {
            return null;
        }
        try {
            return organization.timeZoneOf(locationId).map(ZoneId::of).orElse(null);
        } catch (DateTimeException e) {
            return null;
        }
    }

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("EEE d MMM yyyy", java.util.Locale.ENGLISH);

    static String hours(int minutes) {
        return (minutes / 60) + "h " + String.format("%02d", minutes % 60) + "m";
    }

    // ----- the manager's decision -----

    @EventListener
    void decided(ApprovalFinished event) {
        if (event.outcome() == ApprovalFinished.Outcome.CANCELLED) {
            return;
        }
        var status = event.outcome() == ApprovalFinished.Outcome.APPROVED ? OvertimeStatus.APPROVED : OvertimeStatus.REJECTED;
        if (OVERTIME_TYPE.equals(event.type())) {
            days.findByOvertimeRequestId(event.requestId()).ifPresent(day -> {
                requireOpen(day);
                day.setOvertimeStatus(status);
                day.touch(event.decidedBy(), clock.instant());
                days.saveAndFlush(day);
            });
        } else if (DAY_OFF_TYPE.equals(event.type())) {
            days.findByDayOffRequestId(event.requestId()).ifPresent(day -> {
                requireOpen(day);
                day.setDayOffStatus(status);
                day.touch(event.decidedBy(), clock.instant());
                days.saveAndFlush(day);
                dayOffWorkChanged(day);
            });
        } else if (EXTRA_SHIFT_TYPE.equals(event.type())) {
            extraShifts.findByApprovalRequestId(event.requestId()).ifPresent(row -> {
                if (locks.isLockedFor(row.getEmployeeId(), row.getWorkDate())) {
                    throw new WorkflowException("month.locked");
                }
                row.setApprovalStatus(status);
                row.touch(event.decidedBy(), clock.instant());
                extraShifts.saveAndFlush(row);
            });
        }
    }

    private void requireOpen(AttendanceDay day) {
        if (locks.isLockedFor(day.getEmployeeId(), day.getWorkDate())
                || locks.isLockedAt(day.getLocationId(), day.getWorkDate())) {
            throw new WorkflowException("month.locked");
        }
    }

    /** The kinds of request, so the company can set who approves each (default: the reporting manager). */
    @Configuration
    static class Types {

        @Bean
        ApprovalType overtime() {
            return new ApprovalType(OVERTIME_TYPE, "Overtime", false, List.of(),
                    List.of(StepDef.of(StepKind.REPORTING_MANAGER)));
        }

        @Bean
        ApprovalType extraShift() {
            return new ApprovalType(EXTRA_SHIFT_TYPE, "Extra shift", false, List.of(),
                    List.of(StepDef.of(StepKind.REPORTING_MANAGER)));
        }

        @Bean
        ApprovalType dayOffWork() {
            return new ApprovalType(DAY_OFF_TYPE, "Work on a day off", false, List.of(),
                    List.of(StepDef.of(StepKind.REPORTING_MANAGER)));
        }
    }
}
