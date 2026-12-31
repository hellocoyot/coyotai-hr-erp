package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.AttendanceCorrection;
import ai.coyot.hr.attendance.domain.AttendanceDay;
import ai.coyot.hr.attendance.domain.AttendanceDay.OvertimeStatus;
import ai.coyot.hr.attendance.domain.AttendanceLock;
import ai.coyot.hr.attendance.domain.AttendanceStart;
import ai.coyot.hr.attendance.domain.ExtraShift;
import ai.coyot.hr.attendance.infrastructure.AttendanceCorrectionRepository;
import ai.coyot.hr.attendance.infrastructure.AttendanceDayRepository;
import ai.coyot.hr.attendance.infrastructure.AttendanceLockRepository;
import ai.coyot.hr.attendance.infrastructure.AttendanceStartRepository;
import ai.coyot.hr.attendance.infrastructure.ExtraShiftRepository;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Setup → Attendance rules → "Attendance starts on": showing, checking and changing the date of a legal company. */
@Service
public class AttendanceStartSetup {

    private static final LocalDate EARLIEST = LocalDate.of(2000, 1, 1);
    private static final int MOST_DAYS_AHEAD = 366;
    private static final int MOST_NAMES = 20;

    @Schema(name = "AttendanceStartView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID legalEntityId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String legalEntityName,
            LocalDate startsOn,
            /** -1 while no date was ever saved. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version) {
    }

    /** What saving a date would do. */
    @Schema(name = "AttendanceStartPreview")
    public record Preview(
            /** Saved days that become empty, and of how many people. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int emptiedDays,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int emptiedPeople,
            /** Days that are empty now begin to count: working days without a punch become Absent. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean fills) {
    }

    /** The days that change hands, first and last included. */
    private record Stretch(LocalDate from, LocalDate to, boolean empties) {
    }

    private final AttendanceStartRepository starts;
    private final AttendanceDayRepository days;
    private final ExtraShiftRepository extraShifts;
    private final AttendanceCorrectionRepository corrections;
    private final AttendanceLockRepository lockRows;
    private final AttendanceLocks locks;
    private final AttendanceRules rules;
    private final DailyAttendance daily;
    private final PeopleLookup people;
    private final OrganizationLookup organization;
    private final TransactionTemplate transaction;
    private final Clock clock;

    AttendanceStartSetup(AttendanceStartRepository starts, AttendanceDayRepository days, ExtraShiftRepository extraShifts,
            AttendanceCorrectionRepository corrections, AttendanceLockRepository lockRows, AttendanceLocks locks,
            AttendanceRules rules, DailyAttendance daily, PeopleLookup people, OrganizationLookup organization,
            TransactionTemplate transaction, Clock clock) {
        this.starts = starts;
        this.days = days;
        this.extraShifts = extraShifts;
        this.corrections = corrections;
        this.lockRows = lockRows;
        this.locks = locks;
        this.rules = rules;
        this.daily = daily;
        this.people = people;
        this.organization = organization;
        this.transaction = transaction;
        this.clock = clock;
    }

    public List<View> list() {
        TenantContext.require(Permission.ATTENDANCE_SETUP);
        return transaction.execute(tx -> {
            var rows = starts.findAll().stream().collect(Collectors.toMap(AttendanceStart::getLegalEntityId, r -> r));
            return organization.legalEntitiesByName().values().stream().sorted(Comparator.comparing(OrganizationLookup.Entry::name))
                    .map(e -> {
                        var row = rows.get(e.id());
                        return new View(e.id(), e.name(), row == null ? null : row.getStartsOn(), row == null ? -1 : row.getVersion());
                    }).toList();
        });
    }

    /** Counts what would change, and refuses what {@link #save} would refuse. {@code startsOn} empty: no date. */
    public Preview preview(UUID legalEntityId, LocalDate startsOn) {
        TenantContext.require(Permission.ATTENDANCE_SETUP);
        return transaction.execute(tx -> {
            var stretch = check(legalEntityId, current(legalEntityId), startsOn);
            if (stretch == null || !stretch.empties()) {
                return new Preview(0, 0, stretch != null && !stretch.from().isAfter(organization.today(clock.instant())));
            }
            var saved = saved(legalEntityId, stretch);
            return new Preview(saved.size(), (int) saved.stream().map(AttendanceDay::getEmployeeId).distinct().count(), false);
        });
    }

    /** Saves the date and works out again the open days that it empties or brings back. */
    public void save(UUID legalEntityId, LocalDate startsOn, Long version) {
        var scope = TenantContext.require(Permission.ATTENDANCE_SETUP);
        transaction.executeWithoutResult(tx -> {
            var row = starts.findByLegalEntityId(legalEntityId).orElse(null);
            if (!Objects.equals(row == null ? Long.valueOf(-1) : row.getVersion(), version)) {
                throw new AttendanceException("record.changed");
            }
            var before = row == null ? null : row.getStartsOn();
            var stretch = check(legalEntityId, before, startsOn);
            if (stretch == null) {
                return;
            }
            // Read before the date changes: afterwards nothing tells which days had a result.
            var emptied = stretch.empties() ? toEmpty(legalEntityId, stretch) : Map.<UUID, TreeSet<LocalDate>>of();
            var changed = row == null ? new AttendanceStart(legalEntityId) : row;
            changed.setStartsOn(startsOn);
            changed.touch(scope.userId(), clock.instant());
            starts.saveAndFlush(changed);
            emptied.forEach(daily::recalculateDays);
            if (!stretch.empties()) {
                people.allEmployeeIds().forEach(id -> {
                    if (startsOn == null) {
                        daily.startRemoved(id, stretch.to());
                    } else {
                        fill(legalEntityId, id, stretch);
                    }
                });
            }
        });
    }

    private LocalDate current(UUID legalEntityId) {
        return starts.findByLegalEntityId(legalEntityId).map(AttendanceStart::getStartsOn).orElse(null);
    }

    /** The days that change, or null when none does. Refuses a date that is not possible. */
    private Stretch check(UUID legalEntityId, LocalDate before, LocalDate startsOn) {
        if (organization.legalEntitiesByName().values().stream().noneMatch(e -> e.id().equals(legalEntityId))) {
            throw new AttendanceException("lock.entity");
        }
        if (startsOn != null && (startsOn.isBefore(EARLIEST)
                || startsOn.isAfter(organization.today(clock.instant()).plusDays(MOST_DAYS_AHEAD)))) {
            throw new AttendanceException("start.date");
        }
        if (Objects.equals(before, startsOn)) {
            return null;
        }
        var empties = startsOn != null && (before == null || startsOn.isAfter(before));
        var stretch = empties ? new Stretch(before == null ? EARLIEST : before, startsOn.minusDays(1), true)
                : new Stretch(startsOn == null ? EARLIEST : startsOn, before.minusDays(1), false);
        requireNoLockedDays(legalEntityId, stretch);
        if (empties) {
            requireNothingApproved(legalEntityId, stretch);
        }
        return stretch;
    }

    /** A locked month keeps its days: it may not lose saved ones, nor get days that were empty when it was locked. */
    private void requireNoLockedDays(UUID legalEntityId, Stretch stretch) {
        var months = lockRows.findByLegalEntityIdAndMonthStartBetween(legalEntityId, stretch.from().withDayOfMonth(1), stretch.to())
                .stream().filter(AttendanceLock::isLocked).map(AttendanceLock::getMonthStart).sorted().toList();
        var touched = new ArrayList<String>();
        for (var month : months) {
            var from = month.isBefore(stretch.from()) ? stretch.from() : month;
            var last = month.plusMonths(1).minusDays(1);
            var part = new Stretch(from, last.isAfter(stretch.to()) ? stretch.to() : last, stretch.empties());
            if (!stretch.empties() || !saved(legalEntityId, part).isEmpty()) {
                touched.add(month.toString());
            }
        }
        if (!touched.isEmpty()) {
            throw new AttendanceException("start.locked", touched);
        }
    }

    /** Nobody loses overtime or a comp off that they were already given. */
    private void requireNothingApproved(UUID legalEntityId, Stretch stretch) {
        var ruleOf = rules.byDay();
        var found = new ArrayList<Map.Entry<UUID, LocalDate>>();
        saved(legalEntityId, stretch).stream().filter(d -> d.getOvertimeMinutes() > 0 && d.getOvertimeStatus() == OvertimeStatus.APPROVED
                || d.isWorkedOnOffDay() && (d.getDayOffStatus() == OvertimeStatus.APPROVED
                        // Work on a day off that needed no approval has earned its comp off too.
                        || d.getDayOffStatus() == OvertimeStatus.NONE && d.getShiftId() != null
                                && d.getWorkDate().isBefore(DayCalculator.PLANNED_WORK_FROM)
                                && !ruleOf.apply(d.getWorkDate()).dayOffNeedsApproval()))
                .forEach(d -> found.add(Map.entry(d.getEmployeeId(), d.getWorkDate())));
        var today = organization.today(clock.instant());
        extras(legalEntityId, stretch).stream().filter(e -> e.getApprovalStatus() == OvertimeStatus.APPROVED
                        || !e.getWorkDate().isBefore(today)) // still planned
                .forEach(e -> found.add(Map.entry(e.getEmployeeId(), e.getWorkDate())));
        if (!found.isEmpty()) {
            var labels = people.labels(found.stream().map(Map.Entry::getKey).distinct().toList());
            throw new AttendanceException("start.approved", found.stream().distinct().sorted(Map.Entry.comparingByValue())
                    .map(f -> labels.get(f.getKey()).name() + ", " + f.getValue()).distinct().limit(MOST_NAMES).toList());
        }
    }

    /** The days with a result in the legal company. */
    private List<AttendanceDay> saved(UUID legalEntityId, Stretch stretch) {
        var ours = new HashMap<UUID, Boolean>();
        return days.findByWorkDateBetween(stretch.from(), stretch.to()).stream()
                .filter(d -> d.getStatus() != AttendanceDay.Status.NOT_EMPLOYED && d.getLocationId() != null
                        && ours.computeIfAbsent(d.getLocationId(), id -> organization.branch(id)
                                .filter(b -> b.legalEntityId().equals(legalEntityId)).isPresent())).toList();
    }

    /** Extra work that was asked for and not cancelled or declined. */
    private List<ExtraShift> extras(UUID legalEntityId, Stretch stretch) {
        return extraShifts.findByWorkDateBetween(stretch.from(), stretch.to()).stream()
                .filter(e -> !e.isRemoved() && (e.getAnswer() == ExtraShift.Answer.ACCEPTED || e.getAnswer() == ExtraShift.Answer.WAITING))
                .filter(e -> locks.legalEntityOn(e.getEmployeeId(), e.getWorkDate()).filter(legalEntityId::equals).isPresent()).toList();
    }

    /** Every day that has something to take away: a result, extra work or a waiting correction request. */
    private Map<UUID, TreeSet<LocalDate>> toEmpty(UUID legalEntityId, Stretch stretch) {
        var out = new HashMap<UUID, TreeSet<LocalDate>>();
        saved(legalEntityId, stretch).forEach(d -> out.computeIfAbsent(d.getEmployeeId(), k -> new TreeSet<>()).add(d.getWorkDate()));
        extras(legalEntityId, stretch).forEach(e -> out.computeIfAbsent(e.getEmployeeId(), k -> new TreeSet<>()).add(e.getWorkDate()));
        corrections.findByStatusAndWorkDateBetween(AttendanceCorrection.Status.OPEN, stretch.from(), stretch.to()).stream()
                .filter(c -> locks.legalEntityOn(c.getEmployeeId(), c.getWorkDate()).filter(legalEntityId::equals).isPresent())
                .forEach(c -> out.computeIfAbsent(c.getEmployeeId(), k -> new TreeSet<>()).add(c.getWorkDate()));
        return out;
    }

    /** The date moved earlier: every day in between that the person worked for this company counts from now on. */
    private void fill(UUID legalEntityId, UUID employeeId, Stretch stretch) {
        var today = organization.today(clock.instant());
        var to = stretch.to().isAfter(today) ? today : stretch.to();
        var from = stretch.from().plusDays(DailyAttendance.MOST_DAYS).isBefore(to) ? to.minusDays(DailyAttendance.MOST_DAYS) : stretch.from();
        if (from.isAfter(to)) {
            return;
        }
        var ours = new HashMap<UUID, Boolean>();
        var chosen = new TreeSet<LocalDate>();
        people.branchByDay(employeeId, from, to).forEach((day, branch) -> {
            if (branch != null && ours.computeIfAbsent(branch, id -> organization.branch(id)
                    .filter(b -> b.legalEntityId().equals(legalEntityId)).isPresent())) {
                chosen.add(day);
            }
        });
        daily.recalculateDays(employeeId, chosen);
    }
}
