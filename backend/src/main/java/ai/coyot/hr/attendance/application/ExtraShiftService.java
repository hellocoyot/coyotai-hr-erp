package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.AttendanceDay;
import ai.coyot.hr.attendance.domain.ExtraShift;
import ai.coyot.hr.attendance.domain.Shift;
import ai.coyot.hr.attendance.infrastructure.ExtraShiftRepository;
import ai.coyot.hr.attendance.infrastructure.ShiftRepository;
import ai.coyot.hr.audit.AuditLog;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Extra shifts (docs/specs/working-time-plan.md, R4): one person, one day, one more shift, added before or after the work.
 * Whoever may give people a shift adds and removes them, and a manager does so for their direct reports. What was
 * worked in them is found by {@link DailyAttendance}, and counts only once it is approved.
 */
@Service
public class ExtraShiftService {

    static final int MOST_A_DAY = 2;
    private static final int DAYS_AHEAD = 366;
    private static final int DAYS_LISTED_BACK = 62;
    private static final int MOST_LISTED = 200;

    @Schema(name = "ExtraShiftChoice")
    public record Choice(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalTime startTime,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalTime endTime) {
    }

    @Schema(name = "ExtraShiftView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID employeeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String employeeNumber,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String employeeName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate date,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Choice shift,
            String note,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ExtraShift.State state,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ExtraShift.CountsAs countsAs,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ExtraShift.Part part,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int workedMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int overtimeMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int overLimitMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) AttendanceDay.OvertimeStatus approvalStatus,
            /** Waits for HR here, because the person has no sign-in and so no request went out. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean forHr) {
    }

    /** {@code enabled}: the company uses extra shifts. {@code canAdd}: the signed-in person may add them for somebody. */
    @Schema(name = "ExtraShiftOverview")
    public record Overview(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean enabled,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canAdd,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Choice> shifts,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<View> items) {
    }

    private final ExtraShiftRepository extras;
    private final ShiftRepository shifts;
    private final WorkCalendar calendar;
    private final AttendanceRules rules;
    private final AttendanceLocks locks;
    private final DailyAttendance daily;
    private final PunchService punches;
    private final PeopleLookup people;
    private final OrganizationLookup organization;
    private final AuditLog audit;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final Clock clock;

    ExtraShiftService(ExtraShiftRepository extras, ShiftRepository shifts, WorkCalendar calendar, AttendanceRules rules,
            AttendanceLocks locks, DailyAttendance daily, PunchService punches, PeopleLookup people, OrganizationLookup organization,
            AuditLog audit, JdbcTemplate jdbc, TransactionTemplate transaction, Clock clock) {
        this.extras = extras;
        this.shifts = shifts;
        this.calendar = calendar;
        this.rules = rules;
        this.locks = locks;
        this.daily = daily;
        this.punches = punches;
        this.people = people;
        this.organization = organization;
        this.audit = audit;
        this.jdbc = jdbc;
        this.transaction = transaction;
        this.clock = clock;
    }

    // ----- reading -----

    /** The extra shifts of the people the signed-in person may see: the coming ones and the last two months, latest first. */
    public Overview overview() {
        var visible = punches.visible(null, null, null);
        var canAdd = TenantContext.current().permissions().contains(Permission.ATTENDANCE_ASSIGN) || !people.myDirectReports().isEmpty();
        return transaction.execute(tx -> {
            var today = organization.today(clock.instant());
            var rows = extras.findByWorkDateBetweenAndRemovedFalse(today.minusDays(DAYS_LISTED_BACK), today.plusDays(DAYS_AHEAD)).stream()
                    .filter(e -> visible.isEmpty() || visible.get().contains(e.getEmployeeId())).toList();
            var enabled = rules.current().isExtraShifts();
            return new Overview(enabled, enabled && canAdd, choices(), views(rows).stream().limit(MOST_LISTED).toList());
        });
    }

    /** My own extra shifts that are still to come or running, soonest first. */
    public List<View> mine() {
        var me = people.myEmployeeId().orElseThrow(() -> new AttendanceException("attendance.no-record"));
        return transaction.execute(tx -> {
            var today = organization.today(clock.instant());
            return views(extras.findByEmployeeIdAndWorkDateBetweenAndRemovedFalse(me, today.minusDays(1), today.plusDays(DAYS_AHEAD)).stream()
                    .filter(e -> e.getState() == ExtraShift.State.IN_PROGRESS
                            || e.getState() == ExtraShift.State.PLANNED && !e.getWorkDate().isBefore(today)).toList()).reversed();
        });
    }

    /** The extra shifts of these days, by person and day ("id date"). For the attendance lists; no permission check. */
    Map<String, List<View>> byDay(List<AttendanceDay> days) {
        if (days.isEmpty()) {
            return Map.of();
        }
        var from = days.stream().map(AttendanceDay::getWorkDate).min(Comparator.naturalOrder()).orElseThrow();
        var to = days.stream().map(AttendanceDay::getWorkDate).max(Comparator.naturalOrder()).orElseThrow();
        var ids = days.stream().map(AttendanceDay::getEmployeeId).distinct().toList();
        var out = new HashMap<String, List<View>>();
        views(extras.findByEmployeeIdInAndWorkDateBetweenAndRemovedFalse(ids, from, to)).reversed()
                .forEach(v -> out.computeIfAbsent(v.employeeId() + " " + v.date(), k -> new ArrayList<>()).add(v));
        return out;
    }

    private List<Choice> choices() {
        return shifts.findAllByOrderByNameAscIdAsc().stream().filter(s -> s.isActive() && !s.isFlexible()).map(ExtraShiftService::choice).toList();
    }

    private static Choice choice(Shift s) {
        return new Choice(s.getId(), s.getName(), s.getStartTime(), s.getEndTime());
    }

    private List<View> views(List<ExtraShift> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        var labels = people.labels(rows.stream().map(ExtraShift::getEmployeeId).distinct().toList());
        var byId = new HashMap<UUID, Shift>();
        shifts.findAll().forEach(s -> byId.put(s.getId(), s));
        return rows.stream().map(e -> {
            var label = labels.get(e.getEmployeeId());
            return new View(e.getId(), e.getEmployeeId(), label == null ? "" : label.number(), label == null ? "" : label.name(),
                    e.getWorkDate(), choice(byId.get(e.getShiftId())), e.getNote(), e.getState(), e.getCountsAs(), e.getPart(),
                    e.getWorkedMinutes(), e.getOvertimeMinutes(), e.getOverLimitMinutes(), e.getApprovalStatus(), forHr(e));
        }).sorted(Comparator.comparing(View::date).thenComparing(v -> v.shift().startTime()).reversed()
                .thenComparing(View::employeeName, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    private static boolean forHr(ExtraShift e) {
        return e.getApprovalStatus() == AttendanceDay.OvertimeStatus.PENDING && e.getApprovalRequestId() == null;
    }

    // ----- adding and removing -----

    public UUID add(UUID employeeId, LocalDate date, UUID shiftId, String note) {
        requireMayChange(employeeId);
        var by = TenantContext.current().userId();
        var why = note == null || note.isBlank() ? null : note.strip();
        if (shiftId == null) {
            throw new AttendanceException("extra.shift");
        }
        if (why != null && why.length() > 500) {
            throw new AttendanceException("extra.note");
        }
        if (date == null || date.isBefore(AttendanceRules.EXTRA_SHIFTS_FROM)
                || date.isAfter(organization.today(clock.instant()).plusDays(DAYS_AHEAD))) {
            throw new AttendanceException("extra.date");
        }
        try {
            return transaction.execute(tx -> {
                PunchDating.oneAtATime(jdbc, employeeId);
                if (!rules.byDay().apply(date).extraShifts()) {
                    throw new AttendanceException("extra.off");
                }
                var shift = shifts.findById(shiftId).orElseThrow(() -> new AttendanceException("shift.unknown"));
                if (!shift.isActive()) {
                    throw new AttendanceException("shift.switched-off");
                }
                if (!people.employedDays(employeeId, date, date).contains(date)
                        || people.branchByDay(employeeId, date, date).get(date) == null) {
                    throw new AttendanceException("extra.not-employed");
                }
                locks.requireOpen(employeeId, date);
                var row = new ExtraShift(employeeId, date, shiftId, why);
                row.touch(by, clock.instant());
                var saved = extras.saveAndFlush(row);
                check(employeeId, date, saved.getId());
                calculateAgain(employeeId, date);
                return saved.getId();
            });
        } catch (DataIntegrityViolationException e) {
            throw new AttendanceException("extra.twice");
        }
    }

    /** The new shift must fit between the person's other shifts of the day before, this day and the next one. */
    private void check(UUID employeeId, LocalDate date, UUID id) {
        var days = calendar.days(employeeId, date.minusDays(1), date.plusDays(1));
        var day = days.get(1);
        if (day.extras().size() > MOST_A_DAY) {
            throw new AttendanceException("extra.too-many");
        }
        var mine = Duty.extras(day).stream().filter(s -> s.extraId().equals(id)).findFirst()
                .orElseThrow(() -> new AttendanceException("extra.flexible")); // no fixed hours on this day
        for (var other : days) {
            for (var slot : Duty.expected(other)) {
                // Which half of a half day is worked is not known, so it cannot clash.
                if (!id.equals(slot.extraId()) && !(slot.own() && other.halfDayOff()) && Duty.overlapsTooLong(slot, mine)) {
                    throw new AttendanceException("extra.overlap");
                }
            }
        }
        // In a row with a shift in a locked month, the punches could no longer be shared out rightly.
        if (Duty.following(days.get(0), day) != null && locks.isLockedFor(employeeId, date.minusDays(1))
                || Duty.following(day, days.get(2)) != null && locks.isLockedFor(employeeId, date.plusDays(1))) {
            throw new AttendanceException("extra.beside-locked");
        }
    }

    /** Takes an extra shift away; it stays in the records. Its hours then count as they would have without it. */
    public void remove(UUID id) {
        transaction.executeWithoutResult(tx -> {
            var row = existing(id);
            requireMayChange(row.getEmployeeId());
            PunchDating.oneAtATime(jdbc, row.getEmployeeId());
            locks.requireOpen(row.getEmployeeId(), row.getWorkDate());
            daily.withdrawExtra(row);
            row.remove();
            row.touch(TenantContext.current().userId(), clock.instant());
            extras.saveAndFlush(row);
            calculateAgain(row.getEmployeeId(), row.getWorkDate());
        });
    }

    /** HR decides the extra shift of someone with no sign-in; everyone else's goes to their manager as a request. */
    public void decide(UUID id, boolean approve, String reason) {
        TenantContext.require(Permission.ATTENDANCE_MANAGE);
        var why = reason == null ? "" : reason.strip();
        if (!approve && why.length() < 5 || why.length() > 500) {
            throw new AttendanceException("punch.reason");
        }
        transaction.executeWithoutResult(tx -> {
            var row = existing(id);
            people.requireReachForChange(Permission.ATTENDANCE_MANAGE, row.getEmployeeId());
            locks.requireOpen(row.getEmployeeId(), row.getWorkDate());
            if (!forHr(row)) {
                throw new AttendanceException("extra.not-for-hr");
            }
            row.setApprovalStatus(approve ? AttendanceDay.OvertimeStatus.APPROVED : AttendanceDay.OvertimeStatus.REJECTED);
            row.touch(TenantContext.current().userId(), clock.instant());
            extras.saveAndFlush(row);
            audit.record("UPDATE", "Extra shift", row.getId(), (approve ? "Approved " : "Rejected ")
                    + DailyAttendance.hours(row.getWorkedMinutes()) + " extra shift on " + row.getWorkDate() + (why.isEmpty() ? "" : ": " + why));
        });
    }

    private ExtraShift existing(UUID id) {
        return extras.findById(id).filter(e -> !e.isRemoved()).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    /** The day itself, and the punches just before and after it that may now be for another shift. */
    private void calculateAgain(UUID employeeId, LocalDate date) {
        daily.shiftsChangedOn(employeeId, date);
    }

    /** HR with the right to give people a shift, or the person's manager; nobody for themself as their own manager. */
    private void requireMayChange(UUID employeeId) {
        if (employeeId == null) {
            throw new AttendanceException("extra.person");
        }
        if (TenantContext.current().tenantId() == null) {
            throw new AccessDeniedException("No active company");
        }
        if (people.myDirectReports().contains(employeeId)) {
            return;
        }
        TenantContext.require(Permission.ATTENDANCE_ASSIGN);
        people.requireReachForChange(Permission.ATTENDANCE_ASSIGN, employeeId);
    }
}
