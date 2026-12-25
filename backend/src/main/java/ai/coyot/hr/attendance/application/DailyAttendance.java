package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.application.DayCalculator.Entry;
import ai.coyot.hr.attendance.application.DayCalculator.OvertimeRule;
import ai.coyot.hr.attendance.domain.AttendanceCorrection;
import ai.coyot.hr.attendance.domain.AttendanceDay;
import ai.coyot.hr.attendance.domain.AttendanceDay.OvertimeStatus;
import ai.coyot.hr.attendance.domain.Punch;
import ai.coyot.hr.attendance.infrastructure.AttendanceDayRepository;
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
 * overtime. The arithmetic itself is {@link DayCalculator}. Locked months are never touched. Overtime is only counted
 * once the day is closed.
 */
@Service
public class DailyAttendance {

    static final String OVERTIME_TYPE = "attendance.overtime";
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

    DailyAttendance(WorkCalendar calendar, PunchRepository punches, AttendanceDayRepository days,
            AttendanceRules rules, AttendanceLocks locks, PeopleLookup people, OrganizationLookup organization,
            Approvals approvals, Clock clock, ai.coyot.hr.attendance.infrastructure.AttendanceCorrectionRepository corrections,
            CorrectionPayload payload, ModuleLookup modules, JdbcTemplate jdbc,
            PunchDating dating) {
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
        var overtimeByDay = rules.overtimeByDay();
        var worked = calendar.days(employeeId, from, to);
        var employed = people.employedDays(employeeId, from, to);
        var stored = new HashMap<LocalDate, AttendanceDay>();
        days.findByEmployeeIdAndWorkDateBetweenOrderByWorkDateAsc(employeeId, from, to)
                .forEach(d -> stored.put(d.getWorkDate(), d));
        var byDay = new HashMap<LocalDate, List<Punch>>();
        punches.findByEmployeeIdAndBusinessDateBetweenOrderByPunchedAtAscIdAsc(employeeId, from, to).stream()
                .filter(p -> !p.isCancelled()).forEach(p -> byDay.computeIfAbsent(p.getBusinessDate(), k -> new ArrayList<>()).add(p));
        var zones = new HashMap<UUID, ZoneId>();
        var written = 0;
        var requests = corrections.findByEmployeeIdAndWorkDateBetweenOrderByWorkDateAscCreatedAtAsc(employeeId, from, to);
        var regularized = new HashMap<LocalDate, DayCalculator.Override>();
        requests.stream().filter(c -> c.getStatus() == AttendanceCorrection.Status.APPROVED && c.getEffect() != null)
                .forEach(c -> regularized.put(c.getWorkDate(), DayCalculator.Override.valueOf(c.getEffect().name())));
        var breaks = modules.breaksOf(TenantContext.current().tenantId(), "attendance");
        for (var day : worked) {
            var overtime = overtimeByDay.apply(day.date());
            var rule = new OvertimeRule(overtime.minMinutes(), overtime.dailyLimitMinutes());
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
                    write(existing, DayCalculator.calculate(day, false, List.of(), true, rule), day, now, overtime.needsApproval(), null, false);
                    written++;
                }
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
            var closed = closed(day, zone, now) && !stillIn(employeeId, day, punched, now.atZone(zone).toLocalDateTime());
            var result = DayCalculator.calculate(day, isEmployed, entries, closed, rule);
            if (!isEmployed && existing == null) {
                continue;
            }
            if (isEmployed && punched.isEmpty() && !regularized.containsKey(day.date()) && inBreak(day, zone, breaks)) {
                // Nobody could punch: no "Absent". Only what was begun before the break has to go.
                if (existing == null) {
                    continue;
                }
                if (day.kind() == WorkCalendar.Kind.WORKING) {
                    cancelPending(existing.getOvertimeStatus(), existing.getOvertimeRequestId());
                    days.delete(existing);
                    written++;
                    continue;
                }
            }
            if (!closed) { // overtime is decided once the day is over
                result = new DayCalculator.Result(result.status(), result.workedMinutes(), result.lateMinutes(),
                        result.earlyMinutes(), 0, result.workedOnOffDay(), result.firstIn(), result.lastOut());
            }
            var row = existing != null ? existing : new AttendanceDay(employeeId, day.date());
            if (result.status() != DayCalculator.Status.MISSING_PUNCH && result.status() != DayCalculator.Status.IN_PROGRESS) {
                row.setMarkedAbsentReason(null); // the punches were put right
            }
            result = DayCalculator.adjust(result, day.kind(), row.getMarkedAbsentReason() != null, regularized.get(day.date()));
            if (write(row, result, day, now, overtime.needsApproval(), zone, closed)) {
                written++;
            }
        }
        // A waiting request shows its approver the day as it is now.
        requests.stream().filter(c -> c.getStatus() == AttendanceCorrection.Status.OPEN && c.getApprovalRequestId() != null)
                .forEach(c -> approvals.refresh(c.getApprovalRequestId(), payload.of(c)));
        return written;
    }

    /** A punch of this day was added or cancelled: the punches after it may now count for another day. */
    @Transactional
    public void punchesChanged(UUID employeeId, LocalDate day) {
        var moved = dating.settle(employeeId, day, day);
        moved.add(day);
        moved.forEach(d -> recalculate(employeeId, d, d));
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
        for (var id : days.employeesWithShiftSince(shiftId, from)) {
            count += calendarChanged(id, start, to);
        }
        return count;
    }

    /** One person from a date up to today (at most the last 400 days), when they have any calculated days. */
    @Transactional
    public void recalculateFrom(UUID employeeId, LocalDate from) {
        stretch(employeeId, from).ifPresent(start -> recalculate(employeeId, start, lastDay()));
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
        return !local.isBefore(limit);
    }

    /** After midnight: the person is still in, and a punch-out now would still close the day. */
    private boolean stillIn(UUID employeeId, WorkCalendar.WorkDay day, List<Punch> punched, java.time.LocalDateTime local) {
        var next = day.date().plusDays(1);
        if (punched.isEmpty() || punched.getLast().getKind() != Punch.Kind.IN
                || local.isAfter(next.atTime(PunchDays.AFTER_OTHER_SHIFTS))) {
            return false;
        }
        return !local.isAfter(PunchDays.lastOut(day, calendar.day(employeeId, next), List.of()));
    }

    /** True when Attendance went off before this day was over, and came back on a later day (or is still off). */
    private static boolean inBreak(WorkCalendar.WorkDay day, ZoneId zone, List<ModuleLookup.Break> breaks) {
        return breaks.stream().anyMatch(b -> !closed(day, zone, b.offAt())
                && (b.onAt() == null || day.date().isBefore(b.onAt().atZone(zone).toLocalDate())));
    }

    /** Saves the result when anything changed, and sends what now needs approval. Returns whether it did. */
    private boolean write(AttendanceDay row, DayCalculator.Result r, WorkCalendar.WorkDay day, Instant now,
            boolean needsApproval, ZoneId zone, boolean closed) {
        var status = AttendanceDay.Status.valueOf(r.status().name());
        var shiftId = day.shift() == null ? null : day.shift().id();
        var firstIn = r.firstIn() == null || zone == null ? null : r.firstIn().atZone(zone).toInstant();
        var lastOut = r.lastOut() == null || zone == null ? null : r.lastOut().atZone(zone).toInstant();
        var sameOvertime = r.overtimeMinutes() == row.getOvertimeMinutes()
                && (r.overtimeMinutes() == 0 || row.getOvertimeStatus() != OvertimeStatus.NONE);
        var unchanged = row.getId() != null && row.getStatus() == status && row.getWorkedMinutes() == r.workedMinutes()
                && row.getLateMinutes() == r.lateMinutes() && row.getEarlyMinutes() == r.earlyMinutes()
                && row.isWorkedOnOffDay() == r.workedOnOffDay() && sameOvertime
                && java.util.Objects.equals(row.getLocationId(), day.locationId())
                && java.util.Objects.equals(row.getShiftId(), shiftId)
                && java.util.Objects.equals(row.getFirstIn(), firstIn) && java.util.Objects.equals(row.getLastOut(), lastOut);
        if (unchanged) {
            return false;
        }
        if (!sameOvertime) {
            cancelPending(row.getOvertimeStatus(), row.getOvertimeRequestId());
            row.setOvertimeRequestId(null);
            row.setOvertimeMinutes(r.overtimeMinutes());
            row.setOvertimeStatus(r.overtimeMinutes() == 0 ? OvertimeStatus.NONE
                    : needsApproval ? OvertimeStatus.PENDING : OvertimeStatus.APPROVED);
        }
        row.setStatus(status);
        row.setLocationId(day.locationId());
        row.setShiftId(shiftId);
        row.setWorkedMinutes(r.workedMinutes());
        row.setLateMinutes(r.lateMinutes());
        row.setEarlyMinutes(r.earlyMinutes());
        row.setWorkedOnOffDay(r.workedOnOffDay());
        row.setFirstIn(firstIn);
        row.setLastOut(lastOut);
        row.setCalculatedAt(now);
        row.touch(null, now);
        var saved = days.saveAndFlush(row);
        var user = people.userIdOf(saved.getEmployeeId());
        if (user.isEmpty()) {
            return true; // no sign-in, so nobody can ask for them: HR decides the overtime on the Attendance page
        }
        var date = DATE.format(saved.getWorkDate());
        if (!sameOvertime && saved.getOvertimeStatus() == OvertimeStatus.PENDING) {
            saved.setOvertimeRequestId(approvals.submitFor(user.get(), new Approvals.Submission(OVERTIME_TYPE,
                    "Overtime on " + date + ": " + hours(saved.getOvertimeMinutes()), null, saved.getId().toString(),
                    Map.of("Date", date, "Worked", hours(saved.getWorkedMinutes()),
                            "Overtime", hours(saved.getOvertimeMinutes())))));
        }
        days.saveAndFlush(saved);
        return true;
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
    void overtimeDecided(ApprovalFinished event) {
        if (!OVERTIME_TYPE.equals(event.type()) || event.outcome() == ApprovalFinished.Outcome.CANCELLED) {
            return;
        }
        days.findByOvertimeRequestId(event.requestId()).ifPresent(day -> {
            if (locks.isLockedFor(day.getEmployeeId(), day.getWorkDate())
                    || locks.isLockedAt(day.getLocationId(), day.getWorkDate())) {
                throw new WorkflowException("month.locked");
            }
            day.setOvertimeStatus(event.outcome() == ApprovalFinished.Outcome.APPROVED
                    ? OvertimeStatus.APPROVED : OvertimeStatus.REJECTED);
            day.touch(event.decidedBy(), clock.instant());
            days.saveAndFlush(day);
        });
    }

    /** The kind of request, so the company can set who approves overtime (default: the reporting manager). */
    @Configuration
    static class Types {

        @Bean
        ApprovalType overtime() {
            return new ApprovalType(OVERTIME_TYPE, "Overtime", false, List.of(),
                    List.of(StepDef.of(StepKind.REPORTING_MANAGER)));
        }
    }
}
