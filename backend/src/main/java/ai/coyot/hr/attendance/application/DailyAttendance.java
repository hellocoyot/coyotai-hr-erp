package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.application.DayCalculator.Entry;
import ai.coyot.hr.attendance.application.DayCalculator.OvertimeRule;
import ai.coyot.hr.attendance.domain.AttendanceDay;
import ai.coyot.hr.attendance.domain.AttendanceDay.OvertimeStatus;
import ai.coyot.hr.attendance.domain.Punch;
import ai.coyot.hr.attendance.infrastructure.AttendanceDayRepository;
import ai.coyot.hr.attendance.infrastructure.PunchRepository;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.workflow.ApprovalFinished;
import ai.coyot.hr.workflow.ApprovalType;
import ai.coyot.hr.workflow.Approvals;
import ai.coyot.hr.workflow.StepDef;
import ai.coyot.hr.workflow.StepKind;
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

    DailyAttendance(WorkCalendar calendar, PunchRepository punches, AttendanceDayRepository days,
            AttendanceRules rules, AttendanceLocks locks, PeopleLookup people, OrganizationLookup organization,
            Approvals approvals, Clock clock) {
        this.calendar = calendar;
        this.punches = punches;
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
     * month are left alone. Returns how many days were written. No permission check: callers do that.
     */
    @Transactional
    public int recalculate(UUID employeeId, LocalDate from, LocalDate to) {
        if (to.isBefore(from) || from.plusDays(MOST_DAYS).isBefore(to)) {
            throw new AttendanceException("calendar.range");
        }
        var now = clock.instant();
        var settings = rules.current();
        var rule = new OvertimeRule(settings.getOvertimeMinMinutes(), settings.getOvertimeDailyLimitMinutes());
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
        for (var day : worked) {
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
                    write(existing, DayCalculator.calculate(day, false, List.of(), true, rule), day, now, settings.isOvertimeNeedsApproval());
                    written++;
                }
                continue;
            }
            var today = now.atZone(zone).toLocalDate();
            if (day.date().isAfter(today) || locks.isLockedFor(employeeId, day.date())) {
                continue;
            }
            var entries = new ArrayList<Entry>();
            for (var p : punched) {
                entries.add(new Entry(p.getKind() == Punch.Kind.IN, p.getPunchedAt().atZone(zone).toLocalDateTime()));
            }
            var closed = closed(day, zone, now);
            var result = DayCalculator.calculate(day, isEmployed, entries, closed, rule);
            if (!isEmployed && existing == null) {
                continue;
            }
            if (!closed) { // overtime is decided once the day is over
                result = new DayCalculator.Result(result.status(), result.workedMinutes(), result.lateMinutes(),
                        result.earlyMinutes(), 0, result.workedOnOffDay(), result.firstIn(), result.lastOut());
            }
            var row = existing != null ? existing : new AttendanceDay(employeeId, day.date());
            if (write(row, result, day, now, settings.isOvertimeNeedsApproval(), zone)) {
                written++;
            }
        }
        return written;
    }

    /** Calculates again, for each person who has days with this shift from that date, up to today. */
    @Transactional
    public int recalculateShiftUsers(UUID shiftId, LocalDate from) {
        var to = clock.instant().atZone(ZoneOffset.UTC).toLocalDate();
        if (from.isAfter(to)) {
            return 0;
        }
        var start = from.plusDays(MOST_DAYS).isBefore(to) ? to.minusDays(MOST_DAYS) : from;
        var count = 0;
        for (var id : days.employeesWithShiftSince(shiftId, from)) {
            count += recalculate(id, start, to);
        }
        return count;
    }

    /** One person from a date up to today (at most the last 400 days), when they have any calculated days. */
    @Transactional
    public void recalculateFrom(UUID employeeId, LocalDate from) {
        var to = clock.instant().atZone(ZoneOffset.UTC).toLocalDate();
        if (from.isAfter(to) || !days.existsByEmployeeId(employeeId)) {
            return;
        }
        recalculate(employeeId, from.plusDays(MOST_DAYS).isBefore(to) ? to.minusDays(MOST_DAYS) : from, to);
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

    private boolean write(AttendanceDay row, DayCalculator.Result r, WorkCalendar.WorkDay day, Instant now, boolean needsApproval) {
        return write(row, r, day, now, needsApproval, null);
    }

    /** Saves the result when anything changed. Returns whether it did. */
    private boolean write(AttendanceDay row, DayCalculator.Result r, WorkCalendar.WorkDay day, Instant now,
            boolean needsApproval, ZoneId zone) {
        var status = AttendanceDay.Status.valueOf(r.status().name());
        var shiftId = day.shift() == null ? null : day.shift().id();
        var firstIn = r.firstIn() == null || zone == null ? null : r.firstIn().atZone(zone).toInstant();
        var lastOut = r.lastOut() == null || zone == null ? null : r.lastOut().atZone(zone).toInstant();
        var unchanged = row.getId() != null && row.getStatus() == status && row.getWorkedMinutes() == r.workedMinutes()
                && row.getLateMinutes() == r.lateMinutes() && row.getEarlyMinutes() == r.earlyMinutes()
                && row.getOvertimeMinutes() == r.overtimeMinutes() && row.isWorkedOnOffDay() == r.workedOnOffDay()
                && java.util.Objects.equals(row.getLocationId(), day.locationId())
                && java.util.Objects.equals(row.getShiftId(), shiftId)
                && java.util.Objects.equals(row.getFirstIn(), firstIn) && java.util.Objects.equals(row.getLastOut(), lastOut);
        if (unchanged) {
            return false;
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
        var oldMinutes = row.getOvertimeMinutes();
        var oldStatus = row.getOvertimeStatus();
        var newMinutes = r.overtimeMinutes();
        if (newMinutes == 0) {
            cancelPending(row);
            row.setOvertimeMinutes(0);
            row.setOvertimeStatus(OvertimeStatus.NONE);
            row.setOvertimeRequestId(null);
            days.saveAndFlush(row);
            return true;
        }
        if (newMinutes == oldMinutes && oldStatus != OvertimeStatus.NONE) {
            days.saveAndFlush(row);
            return true;
        }
        cancelPending(row);
        row.setOvertimeMinutes(newMinutes);
        row.setOvertimeRequestId(null);
        if (!needsApproval) {
            row.setOvertimeStatus(OvertimeStatus.APPROVED);
            days.saveAndFlush(row);
            return true;
        }
        row.setOvertimeStatus(OvertimeStatus.PENDING);
        var saved = days.saveAndFlush(row);
        var user = people.userIdOf(row.getEmployeeId());
        if (user.isPresent()) {
            var requestId = approvals.submitFor(user.get(), new Approvals.Submission(OVERTIME_TYPE,
                    "Overtime on " + DATE.format(row.getWorkDate()) + ": " + hours(newMinutes), null, saved.getId().toString(),
                    Map.of("Date", DATE.format(row.getWorkDate()), "Worked", hours(row.getWorkedMinutes()),
                            "Overtime", hours(newMinutes))));
            saved.setOvertimeRequestId(requestId);
            days.saveAndFlush(saved);
        }
        return true;
    }

    private void cancelPending(AttendanceDay row) {
        if (row.getOvertimeStatus() == OvertimeStatus.PENDING && row.getOvertimeRequestId() != null) {
            approvals.cancelBySystem(row.getOvertimeRequestId());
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
