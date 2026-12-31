package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.AttendanceCorrection;
import ai.coyot.hr.attendance.domain.AttendanceDay;
import ai.coyot.hr.attendance.domain.AttendanceLock;
import ai.coyot.hr.attendance.infrastructure.AttendanceCorrectionRepository;
import ai.coyot.hr.attendance.infrastructure.AttendanceDayRepository;
import ai.coyot.hr.attendance.infrastructure.AttendanceLockRepository;
import ai.coyot.hr.audit.AuditLog;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import ai.coyot.hr.attendance.domain.ExtraShift;
import ai.coyot.hr.attendance.infrastructure.ExtraShiftRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Month locks, one per legal company and month. A locked month cannot change: no punch, shift or weekly-off change may
 * touch its days and it is not recalculated. HR managers and Company admins lock; only a Company admin unlocks, with
 * a reason, and the audit log keeps both.
 */
@Service
public class AttendanceLocks {

    @Schema(name = "AttendanceMonth")
    public record Month(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID legalEntityId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String legalEntityName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate monthStart,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean locked,
            String reason) {
    }

    @Schema(name = "AttendanceLockList")
    public record Overview(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Month> months,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canUnlock) {
    }

    private final AttendanceLockRepository locks;
    private final AttendanceStarts starts;
    private final PeopleLookup people;
    private final OrganizationLookup organization;
    private final AuditLog audit;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final AttendanceDayRepository days;
    private final AttendanceCorrectionRepository corrections;
    private final ExtraShiftRepository extraShifts;
    /** Asked for late: the calculation itself asks this class whether a month is locked. */
    private final ObjectProvider<DailyAttendance> daily;
    private final ObjectProvider<LeaveOnDays> leave;

    AttendanceLocks(AttendanceLockRepository locks, AttendanceStarts starts, PeopleLookup people, OrganizationLookup organization,
            AuditLog audit, TransactionTemplate transaction, Clock clock, AttendanceDayRepository days,
            AttendanceCorrectionRepository corrections, ObjectProvider<DailyAttendance> daily,
            ExtraShiftRepository extraShifts, ObjectProvider<LeaveOnDays> leave) {
        this.leave = leave;
        this.starts = starts;
        this.extraShifts = extraShifts;
        this.days = days;
        this.corrections = corrections;
        this.daily = daily;
        this.locks = locks;
        this.people = people;
        this.organization = organization;
        this.audit = audit;
        this.transaction = transaction;
        this.clock = clock;
    }

    // ----- used by the other attendance services (no permission check) -----

    /** The legal company the person belonged to on that day, if they had a job. */
    java.util.Optional<UUID> legalEntityOn(UUID employeeId, LocalDate day) {
        return people.placementOn(employeeId, day).map(p -> p.branchId())
                .flatMap(b -> b == null ? java.util.Optional.empty() : organization.branch(b))
                .map(OrganizationLookup.Branch::legalEntityId);
    }

    /** Whether the month is locked for the legal company the person belonged to on that day. For other modules too. */
    public boolean isLockedFor(UUID employeeId, LocalDate day) {
        return legalEntityOn(employeeId, day).map(e -> isLocked(e, day)).orElse(false);
    }

    /** Whether the legal company of this branch has the day's month locked. */
    boolean isLockedAt(UUID locationId, LocalDate day) {
        return locationId != null
                && organization.branch(locationId).map(b -> isLocked(b.legalEntityId(), day)).orElse(false);
    }

    boolean isLocked(UUID legalEntityId, LocalDate day) {
        return locks.findByLegalEntityIdAndMonthStart(legalEntityId, YearMonth.from(day).atDay(1))
                .map(AttendanceLock::isLocked).orElse(false);
    }

    /** Whether any legal company has this day's month locked. */
    boolean anyLocked(LocalDate day) {
        var start = YearMonth.from(day).atDay(1);
        return locks.findByMonthStartBetweenOrderByMonthStartDesc(start, start).stream().anyMatch(AttendanceLock::isLocked);
    }

    /** Whether this legal company has the month of {@code day}, or any later month, locked. For other modules too. */
    public boolean isLockedSince(UUID legalEntityId, LocalDate day) {
        return !openFrom(legalEntityId, day).equals(day);
    }

    /** The first day from {@code day} on with no locked month in it or after it. For other modules too. */
    public LocalDate openFrom(UUID legalEntityId, LocalDate day) {
        return locks.findByLegalEntityIdAndMonthStartBetween(legalEntityId, YearMonth.from(day).atDay(1),
                        LocalDate.of(2200, 1, 1)).stream().filter(AttendanceLock::isLocked)
                .map(l -> l.getMonthStart().plusMonths(1)).max(LocalDate::compareTo).orElse(day);
    }

    /** Refuses a change to a locked day. */
    void requireOpen(UUID employeeId, LocalDate day) {
        if (isLockedFor(employeeId, day)) {
            throw new AttendanceException("month.locked");
        }
    }

    /** Refuses new punches and extra work on a locked day, and on a day before attendance starts. */
    void requireOpenAndStarted(UUID employeeId, LocalDate day) {
        requireOpen(employeeId, day);
        starts.requireStarted(employeeId, day);
    }

    // ----- Setup → Attendance rules -----

    public Overview overview(int year) {
        var scope = TenantContext.require(Permission.ATTENDANCE_SETUP);
        if (year < 2000 || year > 2100) {
            throw new AttendanceException("lock.year");
        }
        return transaction.execute(tx -> {
            var entities = organization.legalEntitiesByName().values().stream()
                    .sorted(Comparator.comparing(OrganizationLookup.Entry::name)).toList();
            var rows = locks.findByMonthStartBetweenOrderByMonthStartDesc(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 1));
            var out = new ArrayList<Month>();
            for (var entity : entities) {
                for (var m = 1; m <= 12; m++) {
                    var start = LocalDate.of(year, m, 1);
                    var row = rows.stream().filter(r -> r.getLegalEntityId().equals(entity.id())
                            && r.getMonthStart().equals(start)).findFirst().orElse(null);
                    out.add(new Month(entity.id(), entity.name(), start, row != null && row.isLocked(),
                            row == null ? null : row.getReason()));
                }
            }
            return new Overview(out, scope.companyAdmin());
        });
    }

    /** Locks a finished month. The current month and future months cannot be locked. */
    public void lock(UUID legalEntityId, LocalDate month) {
        var scope = TenantContext.require(Permission.ATTENDANCE_LOCK);
        var start = YearMonth.from(month).atDay(1);
        var today = clock.instant().atZone(ZoneOffset.UTC).toLocalDate();
        if (!YearMonth.from(start).atEndOfMonth().isBefore(today.minusDays(1))) {
            throw new AttendanceException("lock.not-finished");
        }
        // Saved on its own first: overtime found now must reach its approver even when the lock is then refused.
        calculateAgain(legalEntityId, start);
        transaction.executeWithoutResult(tx -> {
            var entity = organization.legalEntitiesByName().values().stream()
                    .filter(e -> e.id().equals(legalEntityId)).findFirst()
                    .orElseThrow(() -> new AttendanceException("lock.entity"));
            var row = locks.findByLegalEntityIdAndMonthStart(legalEntityId, start)
                    .orElseGet(() -> new AttendanceLock(legalEntityId, start));
            if (row.isLocked()) {
                throw new AttendanceException("lock.already");
            }
            requireNothingWaiting(legalEntityId, start);
            row.setLocked(true);
            row.setReason(null);
            row.touch(scope.userId(), clock.instant());
            locks.saveAndFlush(row);
            audit.record("UPDATE", "Attendance month", row.getId(), "Locked " + start.getMonth() + " " + start.getYear()
                    + " for " + entity.name());
        });
    }

    /** Everyone who worked for the legal company on any day of the month. */
    private void calculateAgain(UUID legalEntityId, LocalDate start) {
        var end = YearMonth.from(start).atEndOfMonth();
        for (var id : transaction.execute(tx -> people.allEmployeeIds())) {
            transaction.executeWithoutResult(tx -> {
                var branches = new java.util.HashSet<>(people.branchByDay(id, start, end).values());
                if (branches.stream().anyMatch(b -> organization.branch(b)
                        .filter(found -> found.legalEntityId().equals(legalEntityId)).isPresent())) {
                    daily.getObject().recalculate(id, start, end);
                }
            });
        }
    }

    /** A month with missing punches, days without a shift or undecided requests cannot be locked. */
    private void requireNothingWaiting(UUID legalEntityId, LocalDate start) {
        var end = YearMonth.from(start).atEndOfMonth();
        var calculated = days.findByWorkDateBetween(start, end);
        refuseWith("lock.missing-punch", AttendanceDay.Status.MISSING_PUNCH, calculated, legalEntityId);
        var extra = extraShifts.agreed(start, end);
        var openExtra = extra.stream().filter(e -> e.getState() == ExtraShift.State.MISSING_PUNCH)
                .map(e -> Map.entry(e.getEmployeeId(), e.getWorkDate()))
                .filter(e -> legalEntityOn(e.getKey(), e.getValue()).filter(legalEntityId::equals).isPresent()).toList();
        if (!openExtra.isEmpty()) {
            throw new AttendanceException("lock.missing-punch", named(openExtra));
        }
        refuseWith("lock.no-shift", AttendanceDay.Status.NO_SHIFT, calculated, legalEntityId);
        // Agreed work on a day off without a shift earns nothing yet: nothing says what a full day is.
        var asked = extra.stream().filter(e -> e.getKind() == ExtraShift.Kind.DAY_OFF)
                .map(e -> Map.entry(e.getEmployeeId(), e.getWorkDate())).collect(java.util.stream.Collectors.toSet());
        var unjudged = calculated.stream().filter(d -> withoutShiftOnDayOff(d, asked)).map(d -> Map.entry(d.getEmployeeId(), d.getWorkDate()))
                .filter(e -> legalEntityOn(e.getKey(), e.getValue()).filter(legalEntityId::equals).isPresent()).toList();
        if (!unjudged.isEmpty()) {
            throw new AttendanceException("lock.no-shift", named(unjudged));
        }
        var waiting = new ArrayList<Map.Entry<UUID, LocalDate>>();
        corrections.findByStatusAndWorkDateBetween(AttendanceCorrection.Status.OPEN, start, end)
                .forEach(c -> waiting.add(Map.entry(c.getEmployeeId(), c.getWorkDate())));
        // Also the overtime and day-off work of someone with no sign-in: HR decides it on the Attendance page.
        calculated.stream().filter(d -> d.getOvertimeStatus() == AttendanceDay.OvertimeStatus.PENDING
                        || d.getDayOffStatus() == AttendanceDay.OvertimeStatus.PENDING)
                .forEach(d -> waiting.add(Map.entry(d.getEmployeeId(), d.getWorkDate())));
        extra.stream().filter(e -> e.getApprovalStatus() == AttendanceDay.OvertimeStatus.PENDING)
                .forEach(e -> waiting.add(Map.entry(e.getEmployeeId(), e.getWorkDate())));
        leave.ifAvailable(l -> l.waiting(start, end).forEach(w -> waiting.add(Map.entry(w.employeeId(), w.date()))));
        waiting.removeIf(w -> legalEntityOn(w.getKey(), w.getValue()).filter(legalEntityId::equals).isEmpty());
        if (!waiting.isEmpty()) {
            throw new AttendanceException("lock.waiting", named(waiting));
        }
    }

    static boolean withoutShiftOnDayOff(AttendanceDay d, java.util.Set<Map.Entry<UUID, LocalDate>> asked) {
        return d.isWorkedOnOffDay() && d.getShiftId() == null && (d.getDayOffStatus() == AttendanceDay.OvertimeStatus.APPROVED
                || asked.contains(Map.entry(d.getEmployeeId(), d.getWorkDate())));
    }

    private void refuseWith(String code, AttendanceDay.Status status, List<AttendanceDay> calculated, UUID legalEntityId) {
        var found = calculated.stream().filter(d -> d.getStatus() == status)
                .filter(d -> legalEntityOn(d.getEmployeeId(), d.getWorkDate()).filter(legalEntityId::equals).isPresent())
                .map(d -> Map.entry(d.getEmployeeId(), d.getWorkDate())).toList();
        if (!found.isEmpty()) {
            // Someone without a shift often has none all month: each person once, with their first such day.
            throw new AttendanceException(code, named(status == AttendanceDay.Status.NO_SHIFT ? firstOfEach(found) : found));
        }
    }

    private static List<Map.Entry<UUID, LocalDate>> firstOfEach(List<Map.Entry<UUID, LocalDate>> found) {
        var first = new java.util.HashMap<UUID, LocalDate>();
        found.forEach(f -> first.merge(f.getKey(), f.getValue(), (a, b) -> a.isBefore(b) ? a : b));
        return first.entrySet().stream().map(e -> Map.entry(e.getKey(), e.getValue())).toList();
    }

    private List<String> named(List<Map.Entry<UUID, LocalDate>> found) {
        var labels = people.labels(found.stream().map(Map.Entry::getKey).distinct().toList());
        return found.stream().sorted(Map.Entry.comparingByValue())
                .map(f -> labels.get(f.getKey()).name() + ", " + f.getValue()).distinct().limit(20).toList();
    }

    /** Opens a locked month again. Company admin only; the reason is kept in the audit log. */
    public void unlock(UUID legalEntityId, LocalDate month, String reason) {
        var scope = TenantContext.require(Permission.ATTENDANCE_LOCK);
        if (!scope.companyAdmin()) {
            throw new AttendanceException("lock.admin-only");
        }
        var why = reason == null ? "" : reason.strip();
        if (why.length() < 5 || why.length() > 500) {
            throw new AttendanceException("lock.reason");
        }
        var start = YearMonth.from(month).atDay(1);
        transaction.executeWithoutResult(tx -> {
            var row = locks.findByLegalEntityIdAndMonthStart(legalEntityId, start)
                    .filter(AttendanceLock::isLocked).orElseThrow(() -> new AttendanceException("lock.not-locked"));
            row.setLocked(false);
            row.setReason(why);
            row.touch(scope.userId(), clock.instant());
            locks.saveAndFlush(row);
            audit.record("UPDATE", "Attendance month", row.getId(), "Unlocked " + start.getMonth() + " " + start.getYear()
                    + ": " + why);
        });
    }
}
