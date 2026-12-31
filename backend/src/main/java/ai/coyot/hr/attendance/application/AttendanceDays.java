package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.AttendanceCorrection;
import ai.coyot.hr.attendance.domain.AttendanceDay;
import ai.coyot.hr.attendance.domain.ExtraShift;
import ai.coyot.hr.attendance.infrastructure.ExtraShiftRepository;
import ai.coyot.hr.attendance.infrastructure.AttendanceCorrectionRepository;
import ai.coyot.hr.audit.AuditLog;
import ai.coyot.hr.workflow.Approvals;
import java.math.BigDecimal;
import java.time.Clock;
import ai.coyot.hr.attendance.infrastructure.AttendanceDayRepository;
import ai.coyot.hr.attendance.infrastructure.ShiftRepository;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Reads the calculated days: my own month (Me → My attendance) and the list HR and managers see (People → Attendance),
 * who sees whom being the same as for punches. Also HR's "calculate again" for a stretch of days.
 */
@Service
public class AttendanceDays {

    static final int MOST_DAYS_LISTED = 62;
    static final int MOST_PER_PAGE = 200;
    static final int MOST_SUMMARY = 1000;

    @Schema(name = "AttendanceDayView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID employeeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String employeeNumber,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String employeeName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate date,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) AttendanceDay.Status status,
            String branchName,
            String shiftName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int workedMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int lateMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int earlyMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int overtimeMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) AttendanceDay.OvertimeStatus overtimeStatus,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean workedOnOffDay,
            Instant firstIn,
            Instant lastOut,
            String timeZone,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean markedAbsent,
            /** The effect of an approved regularization. */
            String regularized,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean requestWaiting,
            /** Overtime that waits for HR here, because the person has no sign-in and so no request went out. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean overtimeForHr,
            /** The approval of work on a weekly off or holiday; NONE when it needs none, or the day is not over. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) AttendanceDay.OvertimeStatus dayOffStatus,
            /** Work on a day off that waits for HR here, for the same reason as overtime. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean dayOffForHr,
            /** Missed time credited by the approver of an excuse; not part of the worked minutes. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int creditMinutes,
            /** Overtime worked beyond the daily limit; not counted. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int overLimitMinutes,
            /** The length of a duty that began on this day, when it was longer than the company's warning; else 0. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int longDutyMinutes,
            /** The agreed extra work of the day; its hours are not in the worked minutes above. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<ExtraWorkViews.View> extraWork,
            /** Approved leave on the day: 0, 0.5 or 1 of each. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal paidLeaveDays,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal unpaidLeaveDays) {
    }

    @Schema(name = "AttendanceDayPage")
    public record Page(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<View> items,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long total,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canManage) {
    }

    @Schema(name = "AttendanceTotals")
    public record Totals(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID employeeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String employeeNumber,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String employeeName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int present,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int halfDays,
            /** With half a day for a day of half leave whose other half was not worked. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal absent,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int weeklyOffs,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int holidays,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int missingPunch,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int noShift,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int lateDays,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int earlyDays,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int workedOffDays,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int workedMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int overtimeApprovedMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int overtimePendingMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int workedOffPendingDays,
            /** Approved extra shifts that count as a shift of their own; half a shift is 0.5. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double extraShiftsApproved,
            /** The approved overtime of extra shifts that count as overtime; not part of the overtime above. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int extraOvertimeApprovedMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int extraShiftsPending,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int overLimitMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int longDutyDays,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal paidLeaveDays,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal unpaidLeaveDays,
            /** Confirmed work on days off whose benefit is extra pay (or both), for payroll. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int dayOffExtraPayMinutes) {
    }

    private final AttendanceDayRepository days;
    private final ShiftRepository shifts;
    private final PunchService punches;
    private final DailyAttendance daily;
    private final PeopleLookup people;
    private final OrganizationLookup organization;
    private final TransactionTemplate transaction;
    private final AttendanceCorrectionRepository corrections;
    private final AttendanceLocks locks;
    private final Approvals approvals;
    private final ExtraWorkViews extras;
    private final ExtraShiftRepository extraRows;
    private final AuditLog audit;
    private final Clock clock;

    AttendanceDays(AttendanceDayRepository days, ShiftRepository shifts, PunchService punches, DailyAttendance daily,
            PeopleLookup people, OrganizationLookup organization, TransactionTemplate transaction,
            AttendanceCorrectionRepository corrections, AttendanceLocks locks, Approvals approvals, AuditLog audit,
            ExtraWorkViews extras, ExtraShiftRepository extraRows, Clock clock) {
        this.extras = extras;
        this.extraRows = extraRows;
        this.corrections = corrections;
        this.locks = locks;
        this.approvals = approvals;
        this.audit = audit;
        this.clock = clock;
        this.days = days;
        this.shifts = shifts;
        this.punches = punches;
        this.daily = daily;
        this.people = people;
        this.organization = organization;
        this.transaction = transaction;
    }

    // ----- Me → My attendance -----

    /** My own days from {@code from} to {@code to} (at most 62 days), oldest first. */
    public List<View> mine(LocalDate from, LocalDate to) {
        checkRange(from, to);
        var me = people.myEmployeeId().orElseThrow(() -> new AttendanceException("attendance.no-record"));
        return transaction.execute(tx -> views(days.findByEmployeeIdAndWorkDateBetweenOrderByWorkDateAsc(me, from, to)));
    }

    // ----- People → Attendance -----

    public Page list(LocalDate from, LocalDate to, UUID branch, UUID department, UUID employee, boolean waiting,
            int page, int size) {
        checkRange(from, to);
        if (page < 0 || size < 1 || size > MOST_PER_PAGE) {
            throw new AttendanceException("punch.page");
        }
        var visible = punches.visible(branch, department, employee);
        var canManage = TenantContext.current().permissions().contains(Permission.ATTENDANCE_MANAGE);
        return transaction.execute(tx -> {
            var found = days.findAll(wanted(from, to, visible, waiting), PageRequest.of(page, size,
                    Sort.by(Sort.Order.desc("workDate"), Sort.Order.asc("employeeId"))));
            return new Page(views(found.getContent()), found.getTotalElements(), canManage);
        });
    }

    /** One line of totals for each person (at most 1000), for a month or any stretch of up to 62 days. */
    public List<Totals> totals(LocalDate from, LocalDate to, UUID branch, UUID department) {
        return totals(from, to, branch, department, null, MOST_SUMMARY);
    }

    /** The same totals for the Excel file, which may be narrowed to one person. */
    List<Totals> totalsForExport(LocalDate from, LocalDate to, UUID branch, UUID department, UUID employee, int most) {
        TenantContext.require(Permission.ATTENDANCE_VIEW);
        return totals(from, to, branch, department, employee, most);
    }

    /** The saved days and agreed extra work of one person. */
    record PersonDays(UUID id, PeopleLookup.Label label, List<AttendanceDay> rows, List<ExtraShift> extras) {

        String name() {
            return label == null ? "" : label.name();
        }

        String number() {
            return label == null ? "" : label.number();
        }
    }

    /** What the totals are made of, by name, for the other reports. Needs {@code attendance.view}. */
    List<PersonDays> forReport(LocalDate from, LocalDate to, UUID branch, UUID department, UUID employee) {
        TenantContext.require(Permission.ATTENDANCE_VIEW);
        checkRange(from, to);
        return byPerson(from, to, branch, department, employee);
    }

    private List<Totals> totals(LocalDate from, LocalDate to, UUID branch, UUID department, UUID employee, int most) {
        checkRange(from, to);
        var out = byPerson(from, to, branch, department, employee).stream().map(p -> total(p.id(), p.label(), p.rows(), p.extras())).toList();
        return out.size() > most ? out.subList(0, most) : out;
    }

    private List<PersonDays> byPerson(LocalDate from, LocalDate to, UUID branch, UUID department, UUID employee) {
        var visible = punches.visible(branch, department, employee);
        return transaction.execute(tx -> {
            var rows = days.findAll(matching(from, to, visible), Sort.by("employeeId", "workDate"));
            var labels = people.labels(rows.stream().map(AttendanceDay::getEmployeeId).distinct().toList());
            var byPerson = new HashMap<UUID, List<AttendanceDay>>();
            rows.forEach(d -> byPerson.computeIfAbsent(d.getEmployeeId(), k -> new ArrayList<>()).add(d));
            var extraByPerson = new HashMap<UUID, List<ExtraShift>>();
            extraRows.agreed(from, to)
                    .forEach(e -> extraByPerson.computeIfAbsent(e.getEmployeeId(), k -> new ArrayList<>()).add(e));
            var out = new ArrayList<PersonDays>();
            for (var entry : byPerson.entrySet()) {
                out.add(new PersonDays(entry.getKey(), labels.get(entry.getKey()), entry.getValue(),
                        extraByPerson.getOrDefault(entry.getKey(), List.of())));
            }
            out.sort(Comparator.comparing(PersonDays::name, String.CASE_INSENSITIVE_ORDER).thenComparing(PersonDays::number));
            return out;
        });
    }

    /** Every day of the list's filters, for the Excel file. */
    List<View> forExport(LocalDate from, LocalDate to, UUID branch, UUID department, UUID employee, boolean waiting,
            int most) {
        TenantContext.require(Permission.ATTENDANCE_VIEW);
        checkRange(from, to);
        var visible = punches.visible(branch, department, employee);
        return transaction.execute(tx -> views(days.findAll(wanted(from, to, visible, waiting),
                PageRequest.of(0, most, Sort.by(Sort.Order.asc("workDate"), Sort.Order.asc("employeeId")))).getContent()));
    }

    // ----- HR: calculate again -----

    /**
     * Calculates the days again (also which day each punch counts for) for one person, or (no person) for everyone HR
     * may reach, for up to 62 days. Locked months are left alone. Returns how many days changed.
     */
    public int recalculate(UUID employeeId, LocalDate from, LocalDate to) {
        TenantContext.require(Permission.ATTENDANCE_MANAGE);
        checkRange(from, to);
        List<UUID> ids;
        if (employeeId != null) {
            people.requireReachForChange(Permission.ATTENDANCE_MANAGE, employeeId);
            ids = List.of(employeeId);
        } else {
            var visible = punches.visible(null, null, null);
            ids = visible.map(set -> (List<UUID>) new ArrayList<>(set)).orElseGet(people::allEmployeeIds);
        }
        var count = new int[1];
        for (var id : ids) {
            transaction.executeWithoutResult(tx -> count[0] += daily.calendarChanged(id, from, to));
        }
        return count[0];
    }

    // ----- HR: mark a missing punch Absent, decide overtime and work on a day off -----

    public void markAbsent(UUID employeeId, LocalDate date, String reason) {
        var scope = TenantContext.require(Permission.ATTENDANCE_MANAGE);
        var why = reason == null ? "" : reason.strip();
        if (why.length() < 5 || why.length() > 500) {
            throw new AttendanceException("punch.reason");
        }
        people.requireReachForChange(Permission.ATTENDANCE_MANAGE, employeeId);
        transaction.executeWithoutResult(tx -> {
            var row = row(employeeId, date);
            locks.requireOpen(employeeId, date);
            if (row.getStatus() != AttendanceDay.Status.MISSING_PUNCH) {
                throw new AttendanceException("absent.not-missing");
            }
            row.setMarkedAbsentReason(why);
            row.touch(scope.userId(), clock.instant());
            days.saveAndFlush(row);
            daily.recalculate(employeeId, date, date);
            audit.record("UPDATE", "Attendance day", row.getId(), "Marked " + date + " absent: " + why);
        });
    }

    /**
     * HR decides the overtime of someone with no sign-in (owner's decision, 2026-12-25). Overtime of everyone else has
     * a request and is decided there. A rejection needs a reason, as for requests.
     */
    public void decideOvertime(UUID employeeId, LocalDate date, boolean approve, String reason) {
        decide(employeeId, date, approve, reason, row -> {
            if (!overtimeForHr(row)) {
                throw new AttendanceException("overtime.not-for-hr");
            }
            row.setOvertimeStatus(approve ? AttendanceDay.OvertimeStatus.APPROVED : AttendanceDay.OvertimeStatus.REJECTED);
            return DailyAttendance.hours(row.getOvertimeMinutes()) + " overtime on ";
        });
    }

    /** The same for work on a weekly off or holiday. */
    public void decideDayOff(UUID employeeId, LocalDate date, boolean approve, String reason) {
        decide(employeeId, date, approve, reason, row -> {
            if (!dayOffForHr(row)) {
                throw new AttendanceException("day-off.not-for-hr");
            }
            row.setDayOffStatus(approve ? AttendanceDay.OvertimeStatus.APPROVED : AttendanceDay.OvertimeStatus.REJECTED);
            return DailyAttendance.hours(row.getWorkedMinutes()) + " work on the day off ";
        });
    }

    /** Checks and saves a decision of HR; {@code decision} sets it and says in words what was decided. */
    private void decide(UUID employeeId, LocalDate date, boolean approve, String reason,
            java.util.function.Function<AttendanceDay, String> decision) {
        var scope = TenantContext.require(Permission.ATTENDANCE_MANAGE);
        var why = reason == null ? "" : reason.strip();
        if (!approve && why.length() < 5 || why.length() > 500) {
            throw new AttendanceException("punch.reason");
        }
        people.requireReachForChange(Permission.ATTENDANCE_MANAGE, employeeId);
        transaction.executeWithoutResult(tx -> {
            var row = row(employeeId, date);
            locks.requireOpen(employeeId, date);
            var what = decision.apply(row);
            row.touch(scope.userId(), clock.instant());
            days.saveAndFlush(row);
            if (row.isWorkedOnOffDay()) {
                daily.dayOffWorkChanged(row);
            }
            audit.record("UPDATE", "Attendance day", row.getId(),
                    (approve ? "Approved " : "Rejected ") + what + date + (why.isEmpty() ? "" : ": " + why));
        });
    }

    private static boolean overtimeForHr(AttendanceDay day) {
        return day.getOvertimeStatus() == AttendanceDay.OvertimeStatus.PENDING && day.getOvertimeRequestId() == null;
    }

    private static boolean dayOffForHr(AttendanceDay day) {
        return day.getDayOffStatus() == AttendanceDay.OvertimeStatus.PENDING && day.getDayOffRequestId() == null;
    }

    private AttendanceDay row(UUID employeeId, LocalDate date) {
        return days.findByEmployeeIdAndWorkDate(employeeId, date)
                .orElseThrow(() -> new AttendanceException("attendance.no-day"));
    }

    private Specification<AttendanceDay> wanted(LocalDate from, LocalDate to, Optional<Set<UUID>> visible, boolean waiting) {
        var all = matching(from, to, visible);
        return waiting ? all.and(withRequest(from, to)) : all;
    }

    private Specification<AttendanceDay> withRequest(LocalDate from, LocalDate to) {
        var open = corrections.findByStatusAndWorkDateBetween(AttendanceCorrection.Status.OPEN, from, to);
        return (root, query, cb) -> {
            var any = new ArrayList<Predicate>();
            any.add(cb.equal(root.get("overtimeStatus"), AttendanceDay.OvertimeStatus.PENDING));
            any.add(cb.equal(root.get("dayOffStatus"), AttendanceDay.OvertimeStatus.PENDING));
            extraRows.findByApprovalStatusAndWorkDateBetweenAndRemovedFalse(AttendanceDay.OvertimeStatus.PENDING, from, to)
                    .forEach(e -> any.add(cb.and(cb.equal(root.get("employeeId"), e.getEmployeeId()),
                            cb.equal(root.get("workDate"), e.getWorkDate()))));
            open.forEach(c -> any.add(cb.and(cb.equal(root.get("employeeId"), c.getEmployeeId()),
                    cb.equal(root.get("workDate"), c.getWorkDate()))));
            return cb.or(any.toArray(Predicate[]::new));
        };
    }

    // ----- helpers -----

    private static void checkRange(LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from) || from.plusDays(MOST_DAYS_LISTED - 1L).isBefore(to)) {
            throw new AttendanceException("attendance.range");
        }
    }

    private static Specification<AttendanceDay> matching(LocalDate from, LocalDate to, Optional<Set<UUID>> visible) {
        return (root, query, cb) -> {
            var all = new ArrayList<Predicate>();
            all.add(cb.between(root.get("workDate"), from, to));
            all.add(cb.notEqual(root.get("status"), AttendanceDay.Status.NOT_EMPLOYED));
            visible.ifPresent(ids -> all.add(ids.isEmpty() ? cb.disjunction() : root.get("employeeId").in(ids)));
            return cb.and(all.toArray(Predicate[]::new));
        };
    }

    private List<View> views(List<AttendanceDay> rows) {
        var labels = people.labels(rows.stream().map(AttendanceDay::getEmployeeId).distinct().toList());
        var places = new HashMap<UUID, OrganizationLookup.BranchPlace>();
        organization.places().forEach(p -> places.put(p.id(), p));
        var shiftNames = new HashMap<UUID, String>();
        shifts.findAll().forEach(s -> shiftNames.put(s.getId(), s.getName()));
        var out = new ArrayList<View>();
        var effects = new HashMap<String, String>();
        var waiting = new java.util.HashSet<String>();
        if (!rows.isEmpty()) {
            var first = rows.stream().map(AttendanceDay::getWorkDate).min(Comparator.naturalOrder()).orElseThrow();
            var last = rows.stream().map(AttendanceDay::getWorkDate).max(Comparator.naturalOrder()).orElseThrow();
            corrections.findByStatusAndWorkDateBetween(AttendanceCorrection.Status.OPEN, first, last)
                    .forEach(c -> waiting.add(c.getEmployeeId() + " " + c.getWorkDate()));
            corrections.findByStatusAndWorkDateBetween(AttendanceCorrection.Status.APPROVED, first, last).stream()
                    .filter(c -> c.getEffect() != null)
                    .forEach(c -> effects.put(c.getEmployeeId() + " " + c.getWorkDate(), c.getEffect().name()));
        }
        var extraByDay = extras.byDay(rows);
        for (var d : rows) {
            var key = d.getEmployeeId() + " " + d.getWorkDate();
            var label = labels.get(d.getEmployeeId());
            var place = d.getLocationId() == null ? null : places.get(d.getLocationId());
            out.add(new View(d.getEmployeeId(), label == null ? "" : label.number(), label == null ? "" : label.name(),
                    d.getWorkDate(), d.getStatus(), place == null ? null : place.name(),
                    d.getShiftId() == null ? null : shiftNames.get(d.getShiftId()), d.getWorkedMinutes(),
                    d.getLateMinutes(), d.getEarlyMinutes(), d.getOvertimeMinutes(), d.getOvertimeStatus(),
                    d.isWorkedOnOffDay(), d.getFirstIn(), d.getLastOut(), place == null ? null : place.timeZone(),
                    d.getMarkedAbsentReason() != null, effects.get(key), waiting.contains(key), overtimeForHr(d),
                    d.getDayOffStatus(), dayOffForHr(d), d.getCreditMinutes(),
                    d.getOverLimitMinutes(), d.getLongDutyMinutes(), extraByDay.getOrDefault(key, List.of()),
                    d.getPaidLeaveDays(), d.getUnpaidLeaveDays()));
        }
        return out;
    }

    static Totals total(UUID id, PeopleLookup.Label label, List<AttendanceDay> rows, List<ExtraShift> extras) {
        int present = 0, half = 0, absentHalves = 0, off = 0, holiday = 0, missing = 0, noShift = 0, late = 0, early = 0,
                worked = 0, otApproved = 0, otPending = 0, overLimit = 0, longDuty = 0, extraOvertime = 0, extraPending = 0, extraPay = 0;
        var extraShifts = 0.0;
        var offDays = new java.util.HashSet<LocalDate>();
        var offDaysPending = new java.util.HashSet<LocalDate>();
        for (var d : rows) {
            // Half a day of leave is in the leave days; here only what became of the other half.
            var halfLeave = d.getPaidLeaveDays().add(d.getUnpaidLeaveDays()).signum() > 0;
            switch (d.getStatus()) {
                case PRESENT -> {
                    present += halfLeave ? 0 : 1;
                    half += halfLeave ? 1 : 0;
                }
                case HALF_DAY -> {
                    half += halfLeave ? 0 : 1;
                    absentHalves += halfLeave ? 1 : 0;
                }
                case ABSENT -> absentHalves += 2;
                case WEEKLY_OFF -> off++;
                case HOLIDAY -> holiday++;
                case MISSING_PUNCH -> missing++;
                case NO_SHIFT -> noShift++;
                default -> { }
            }
            late += d.getLateMinutes() > 0 ? 1 : 0;
            early += d.getEarlyMinutes() > 0 ? 1 : 0;
            if (d.isWorkedOnOffDay()) {
                offDays.add(d.getWorkDate());
            }
            if (d.getDayOffStatus() == AttendanceDay.OvertimeStatus.PENDING) {
                offDaysPending.add(d.getWorkDate());
            }
            worked += d.getWorkedMinutes();
            overLimit += d.getOverLimitMinutes();
            longDuty += d.getLongDutyMinutes() > 0 ? 1 : 0;
            if (d.getOvertimeStatus() == AttendanceDay.OvertimeStatus.APPROVED) {
                otApproved += d.getOvertimeMinutes();
            } else if (d.getOvertimeStatus() == AttendanceDay.OvertimeStatus.PENDING) {
                otPending += d.getOvertimeMinutes();
            }
        }
        for (var e : extras) {
            worked += e.getWorkedMinutes();
            overLimit += e.getOverLimitMinutes();
            var approved = e.getApprovalStatus() == AttendanceDay.OvertimeStatus.APPROVED;
            var pending = e.getApprovalStatus() == AttendanceDay.OvertimeStatus.PENDING;
            if (e.getKind() == ExtraShift.Kind.OVERTIME) {
                otApproved += approved ? e.getOvertimeMinutes() : 0;
                otPending += pending ? e.getOvertimeMinutes() : 0;
                continue;
            }
            if (e.getKind() == ExtraShift.Kind.DAY_OFF) {
                extraPay += approved && e.getBenefit().extraPay() ? e.getCountedMinutes() : 0;
                if (pending) {
                    offDaysPending.add(e.getWorkDate());
                }
                if (e.getState() == ExtraShift.State.WORKED) {
                    offDays.add(e.getWorkDate());
                }
                continue;
            }
            extraPending += pending ? 1 : 0;
            if (approved) {
                extraOvertime += e.getOvertimeMinutes();
                extraShifts += e.getCountsAs() == ExtraShift.CountsAs.OVERTIME || e.getPart() == ExtraShift.Part.NONE ? 0
                        : e.getPart() == ExtraShift.Part.FULL ? 1 : 0.5;
            }
        }
        return new Totals(id, label == null ? "" : label.number(), label == null ? "" : label.name(), present, half,
                absentHalves % 2 == 0 ? BigDecimal.valueOf(absentHalves / 2) : BigDecimal.valueOf(absentHalves * 5L, 1), off, holiday, missing, noShift, late, early, offDays.size(), worked, otApproved, otPending,
                offDaysPending.size(), extraShifts, extraOvertime, extraPending, overLimit, longDuty,
                rows.stream().map(AttendanceDay::getPaidLeaveDays).reduce(BigDecimal.ZERO, BigDecimal::add),
                rows.stream().map(AttendanceDay::getUnpaidLeaveDays).reduce(BigDecimal.ZERO, BigDecimal::add), extraPay);
    }

    /** The totals of several people, or of one person in several places, together. */
    static Totals sum(java.util.Collection<Totals> all) {
        return new Totals(null, null, null, add(all, Totals::present), add(all, Totals::halfDays), days(all, Totals::absent),
                add(all, Totals::weeklyOffs), add(all, Totals::holidays), add(all, Totals::missingPunch), add(all, Totals::noShift),
                add(all, Totals::lateDays), add(all, Totals::earlyDays), add(all, Totals::workedOffDays), add(all, Totals::workedMinutes),
                add(all, Totals::overtimeApprovedMinutes), add(all, Totals::overtimePendingMinutes), add(all, Totals::workedOffPendingDays),
                all.stream().mapToDouble(Totals::extraShiftsApproved).sum(), add(all, Totals::extraOvertimeApprovedMinutes),
                add(all, Totals::extraShiftsPending), add(all, Totals::overLimitMinutes), add(all, Totals::longDutyDays),
                days(all, Totals::paidLeaveDays), days(all, Totals::unpaidLeaveDays), add(all, Totals::dayOffExtraPayMinutes));
    }

    private static int add(java.util.Collection<Totals> all, java.util.function.ToIntFunction<Totals> number) {
        return all.stream().mapToInt(number).sum();
    }

    private static BigDecimal days(java.util.Collection<Totals> all, java.util.function.Function<Totals, BigDecimal> number) {
        return all.stream().map(number).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
