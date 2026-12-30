package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.EmployeeShift;
import ai.coyot.hr.attendance.domain.LocationDefaultShift;
import ai.coyot.hr.attendance.domain.Shift;
import ai.coyot.hr.attendance.infrastructure.EmployeeShiftRepository;
import ai.coyot.hr.attendance.infrastructure.LocationDefaultShiftRepository;
import ai.coyot.hr.attendance.domain.ShiftVersion;
import ai.coyot.hr.attendance.infrastructure.ShiftRepository;
import ai.coyot.hr.attendance.infrastructure.ShiftVersionRepository;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Shifts (start and end, night shifts, flexible windows, breaks, grace time, full-day and half-day hours), who works
 * which shift from which date, and the default shift of each branch. HR with {@code attendance.setup} manages shifts;
 * {@code attendance.assign} gives people their shift (limited to the people that role reaches).
 */
@Service
public class ShiftService {

    static final int MOST_SHIFTS = 100;
    static final int MOST_AT_ONCE = 200;

    /** What HR types about a shift. Times are the branch's local clock times. */
    public record Details(String name, String code, boolean flexible, LocalTime startTime, LocalTime endTime,
            int breakMinutes, int fullDayMinutes, int halfDayMinutes, int lateGraceMinutes, int earlyGraceMinutes,
            LocalDate appliesFrom) {

        public Details(String name, String code, boolean flexible, LocalTime startTime, LocalTime endTime,
                int breakMinutes, int fullDayMinutes, int halfDayMinutes, int lateGraceMinutes, int earlyGraceMinutes) {
            this(name, code, flexible, startTime, endTime, breakMinutes, fullDayMinutes, halfDayMinutes,
                    lateGraceMinutes, earlyGraceMinutes, null);
        }
    }

    @Schema(name = "ShiftView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String code,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean flexible,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalTime startTime,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalTime endTime,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean crossesMidnight,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int breakMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int fullDayMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int halfDayMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int lateGraceMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int earlyGraceMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean active) {
    }

    @Schema(name = "BranchDefaultShift")
    public record BranchDefault(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID locationId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID shiftId,
            /** The day this choice counts from; empty when it was the branch's first. */
            LocalDate validFrom) {
    }

    /** One line of a person's shift history. No shift id means "the branch's default shift" from that date. */
    @Schema(name = "PersonShiftLine")
    public record Line(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate validFrom,
            UUID shiftId,
            String shiftName) {
    }

    /** Where today's shift of a person comes from. */
    public enum Source { OWN, BRANCH_DEFAULT, NONE }

    @Schema(name = "PersonShifts")
    public record PersonShifts(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Line> history,
            ShiftSummary current,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Source source,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canAssign) {
    }

    @Schema(name = "ShiftSummary")
    public record ShiftSummary(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean flexible,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalTime startTime,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalTime endTime) {
    }

    @Schema(name = "AssignResult")
    public record AssignResult(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID employeeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean done,
            String code) {
    }

    private final ShiftRepository shifts;
    private final EmployeeShiftRepository employeeShifts;
    private final LocationDefaultShiftRepository defaults;
    private final PeopleLookup people;
    private final OrganizationLookup organization;
    private final ShiftVersionRepository versions;
    private final AttendanceLocks locks;
    private final DailyAttendance daily;
    private final TransactionTemplate transaction;
    private final Clock clock;

    ShiftService(ShiftRepository shifts, EmployeeShiftRepository employeeShifts,
            LocationDefaultShiftRepository defaults, PeopleLookup people, OrganizationLookup organization,
            ShiftVersionRepository versions, AttendanceLocks locks, DailyAttendance daily,
            TransactionTemplate transaction, Clock clock) {
        this.versions = versions;
        this.locks = locks;
        this.daily = daily;
        this.shifts = shifts;
        this.employeeShifts = employeeShifts;
        this.defaults = defaults;
        this.people = people;
        this.organization = organization;
        this.transaction = transaction;
        this.clock = clock;
    }

    // ----- Setup → Shifts -----

    /** The company's shifts. Whoever manages or assigns shifts sees them all; others with employee access, the active ones. */
    public List<View> list() {
        var scope = TenantContext.current();
        var permissions = scope.permissions();
        var manager = permissions.contains(Permission.ATTENDANCE_SETUP);
        if (!manager && !permissions.contains(Permission.ATTENDANCE_ASSIGN)
                && !permissions.contains(Permission.EMPLOYEE_VIEW)) {
            TenantContext.require(Permission.ATTENDANCE_SETUP);
        }
        return transaction.execute(tx -> shifts.findAllByOrderByNameAscIdAsc().stream()
                .filter(s -> manager || s.isActive()).map(ShiftService::view).toList());
    }

    public UUID save(UUID id, Long version, Details details) {
        var scope = TenantContext.require(Permission.ATTENDANCE_SETUP);
        var name = details.name() == null ? "" : details.name().strip();
        var code = details.code() == null ? "" : details.code().strip();
        if (name.isEmpty() || name.length() > 100) {
            throw new AttendanceException("shift.name");
        }
        if (code.isEmpty() || code.length() > 20) {
            throw new AttendanceException("shift.code");
        }
        validate(details);
        try {
            return transaction.execute(tx -> {
                Shift shift;
                if (id == null) {
                    if (shifts.count() >= MOST_SHIFTS) {
                        throw new AttendanceException("shift.too-many");
                    }
                    shift = new Shift();
                } else {
                    shift = shifts.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
                    if (!shift.getVersion().equals(version)) {
                        throw new AttendanceException("record.changed");
                    }
                }
                var hoursFrom = id == null ? null : saveVersions(scope.userId(), shift, details);
                shift.setName(name);
                shift.setCode(code);
                shift.setFlexible(details.flexible());
                shift.setStartTime(details.startTime());
                shift.setEndTime(details.endTime());
                shift.setBreakMinutes(details.breakMinutes());
                shift.setFullDayMinutes(details.fullDayMinutes());
                shift.setHalfDayMinutes(details.halfDayMinutes());
                // A flexible shift has no fixed start or end, so it has no lateness to grace.
                shift.setLateGraceMinutes(details.flexible() ? 0 : details.lateGraceMinutes());
                shift.setEarlyGraceMinutes(details.flexible() ? 0 : details.earlyGraceMinutes());
                shift.touch(scope.userId(), clock.instant());
                var saved = shifts.saveAndFlush(shift).getId();
                if (hoursFrom != null) {
                    daily.recalculateShiftUsers(saved, hoursFrom);
                }
                return saved;
            });
        } catch (DataIntegrityViolationException e) {
            throw new AttendanceException("shift.name-taken");
        }
    }

    /**
     * Hours that change from a date keep the days before it as they were. The first dated change also writes a "base"
     * version holding the hours as they are now; later changes only add a version.
     */
    private LocalDate saveVersions(UUID by, Shift shift, Details d) {
        var graceLate = d.flexible() ? 0 : d.lateGraceMinutes();
        var graceEarly = d.flexible() ? 0 : d.earlyGraceMinutes();
        var same = shift.isFlexible() == d.flexible() && shift.getStartTime().equals(d.startTime())
                && shift.getEndTime().equals(d.endTime()) && shift.getBreakMinutes() == d.breakMinutes()
                && shift.getFullDayMinutes() == d.fullDayMinutes() && shift.getHalfDayMinutes() == d.halfDayMinutes()
                && shift.getLateGraceMinutes() == graceLate && shift.getEarlyGraceMinutes() == graceEarly;
        var existing = versions.findByShiftIdOrderByValidFromAsc(shift.getId());
        if (same) {
            return null;
        }
        var from = d.appliesFrom() != null ? d.appliesFrom() : organization.today(clock.instant());
        if (locks.anyLocked(from)) {
            throw new AttendanceException("month.locked");
        }
        var now = clock.instant();
        if (existing.isEmpty()) {
            var base = new ShiftVersion(shift.getId(), ShiftVersion.BEGINNING);
            base.copyHours(shift);
            base.touch(by, now);
            versions.save(base);
        }
        var version = versions.findByShiftIdAndValidFrom(shift.getId(), from)
                .orElseGet(() -> new ShiftVersion(shift.getId(), from));
        var copy = new Shift();
        copy.setFlexible(d.flexible());
        copy.setStartTime(d.startTime());
        copy.setEndTime(d.endTime());
        copy.setBreakMinutes(d.breakMinutes());
        copy.setFullDayMinutes(d.fullDayMinutes());
        copy.setHalfDayMinutes(d.halfDayMinutes());
        copy.setLateGraceMinutes(graceLate);
        copy.setEarlyGraceMinutes(graceEarly);
        version.copyHours(copy);
        version.touch(by, now);
        versions.save(version);
        return from;
    }

    /** The checks that need no database. */
    static void validate(Details d) {
        if (d.startTime() == null || d.endTime() == null) {
            throw new AttendanceException("shift.times");
        }
        if (d.breakMinutes() < 0 || d.breakMinutes() > 240 || d.lateGraceMinutes() < 0 || d.lateGraceMinutes() > 240
                || d.earlyGraceMinutes() < 0 || d.earlyGraceMinutes() > 240) {
            throw new AttendanceException("shift.minutes");
        }
        if (d.halfDayMinutes() < 15 || d.fullDayMinutes() > 24 * 60 || d.halfDayMinutes() >= d.fullDayMinutes()) {
            throw new AttendanceException("shift.hours");
        }
        var span = Math.floorMod((int) java.time.Duration.between(d.startTime(), d.endTime()).toMinutes(), 24 * 60);
        if (d.flexible()) {
            // The window must hold the full day and the break, and must not cross midnight.
            if (!d.startTime().isBefore(d.endTime())) {
                throw new AttendanceException("shift.flexible-window");
            }
            if (span < d.fullDayMinutes() + d.breakMinutes()) {
                throw new AttendanceException("shift.window-short");
            }
        } else {
            if (d.startTime().equals(d.endTime())) {
                throw new AttendanceException("shift.times");
            }
            if (d.breakMinutes() >= span) {
                throw new AttendanceException("shift.break-long");
            }
        }
    }

    public void setActive(UUID id, boolean active) {
        var scope = TenantContext.require(Permission.ATTENDANCE_SETUP);
        transaction.executeWithoutResult(tx -> {
            var shift = shifts.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            if (!active && branchDefaults().stream().anyMatch(d -> id.equals(d.shiftId()))) {
                throw new AttendanceException("shift.is-default");
            }
            shift.setActive(active);
            shift.touch(scope.userId(), clock.instant());
        });
    }

    // ----- default shift of a branch -----

    public List<BranchDefault> branchDefaults() {
        var permissions = TenantContext.current().permissions();
        if (!permissions.contains(Permission.ATTENDANCE_SETUP) && !permissions.contains(Permission.ATTENDANCE_ASSIGN)) {
            TenantContext.require(Permission.ATTENDANCE_SETUP);
        }
        return transaction.execute(tx -> {
            var latest = new HashMap<UUID, LocationDefaultShift>();
            defaults.findAll().stream().sorted(java.util.Comparator.comparing(LocationDefaultShift::getValidFrom))
                    .forEach(d -> latest.put(d.getLocationId(), d));
            return latest.values().stream().filter(d -> d.getShiftId() != null)
                    .map(d -> new BranchDefault(d.getLocationId(), d.getShiftId(),
                            d.getValidFrom().equals(ShiftVersion.BEGINNING) ? null : d.getValidFrom()))
                    .toList();
        });
    }

    /**
     * Sets (or, with no shift, clears) the default shift of a branch from a day (today when empty), so earlier days
     * keep the one they had. A branch's first default applies from the beginning unless a day is given.
     */
    public void setBranchDefault(UUID locationId, UUID shiftId, LocalDate requestedFrom) {
        var scope = TenantContext.require(Permission.ATTENDANCE_SETUP);
        transaction.executeWithoutResult(tx -> {
            if (!organization.hasAllBranches(List.of(locationId))) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            var history = defaults.findByLocationIdOrderByValidFromAsc(locationId);
            if (history.isEmpty() && shiftId == null) {
                return;
            }
            var from = requestedFrom != null ? requestedFrom
                    : history.isEmpty() ? ShiftVersion.BEGINNING : organization.todayAt(locationId, clock.instant());
            var inForce = history.stream().filter(d -> !d.getValidFrom().isAfter(from)).reduce((a, b) -> b)
                    .map(LocationDefaultShift::getShiftId).orElse(null);
            if (java.util.Objects.equals(inForce, shiftId)) {
                return;
            }
            if (shiftId != null) {
                requireActive(shiftId);
            }
            if (locks.anyLocked(from)) {
                throw new AttendanceException("month.locked");
            }
            var row = history.stream().filter(d -> d.getValidFrom().equals(from)).findFirst()
                    .orElseGet(() -> new LocationDefaultShift(locationId, from));
            row.setShiftId(shiftId);
            row.touch(scope.userId(), clock.instant());
            defaults.saveAndFlush(row);
            // Only days at this branch from this date on can change.
            people.atBranchSince(locationId, from).forEach(id -> daily.calendarChangedFrom(id, from));
        });
    }

    // ----- a person's shift -----

    /** A person's shift history and today's shift. Anyone who may see the person (or the person) can read it. */
    public PersonShifts forEmployee(UUID employeeId) {
        if (!people.mayView(employeeId)) {
            throw new AccessDeniedException("Missing permission " + Permission.EMPLOYEE_VIEW.code());
        }
        var canAssign = TenantContext.current().permissions().contains(Permission.ATTENDANCE_ASSIGN)
                && mayAssign(employeeId);
        return transaction.execute(tx -> {
            var rows = employeeShifts.findByEmployeeIdOrderByValidFromAsc(employeeId);
            var names = new HashMap<UUID, Shift>();
            shifts.findAll().forEach(s -> names.put(s.getId(), s));
            var history = new ArrayList<Line>();
            for (var row : rows) {
                var shift = row.getShiftId() == null ? null : names.get(row.getShiftId());
                history.add(new Line(row.getValidFrom(), row.getShiftId(), shift == null ? null : shift.getName()));
            }
            var today = organization.today(clock.instant());
            var own = rows.stream().filter(r -> !r.getValidFrom().isAfter(today)).reduce((a, b) -> b);
            Shift current = null;
            var source = Source.NONE;
            if (own.isPresent() && own.get().getShiftId() != null) {
                current = names.get(own.get().getShiftId());
                source = Source.OWN;
            } else {
                var branch = people.branchesOn(List.of(employeeId), today).get(employeeId);
                var fallback = branch == null ? null : defaults.findByLocationIdOrderByValidFromAsc(branch).stream()
                        .filter(d -> !d.getValidFrom().isAfter(today)).reduce((a, b) -> b).orElse(null);
                if (fallback != null && fallback.getShiftId() != null) {
                    current = names.get(fallback.getShiftId());
                    source = Source.BRANCH_DEFAULT;
                }
            }
            return new PersonShifts(history, current == null ? null : new ShiftSummary(current.getId(),
                    current.getName(), current.isFlexible(), current.getStartTime(), current.getEndTime()),
                    source, canAssign);
        });
    }

    /** Gives a person a shift from a date (no shift: the branch's default). Same date again corrects that row. */
    public void assign(UUID employeeId, UUID shiftId, LocalDate validFrom) {
        var scope = TenantContext.require(Permission.ATTENDANCE_ASSIGN);
        people.requireReachForChange(Permission.ATTENDANCE_ASSIGN, employeeId);
        try {
            transaction.executeWithoutResult(tx -> assignInside(scope.userId(), employeeId, shiftId, validFrom));
        } catch (DataIntegrityViolationException e) {
            throw new AttendanceException("record.changed");
        }
    }

    /** The same for up to 200 people at once, one result for each; people who cannot be reached are reported, not skipped silently. */
    public List<AssignResult> assignMany(List<UUID> employeeIds, UUID shiftId, LocalDate validFrom) {
        var scope = TenantContext.require(Permission.ATTENDANCE_ASSIGN);
        if (employeeIds == null || employeeIds.isEmpty() || employeeIds.size() > MOST_AT_ONCE) {
            throw new AttendanceException("shift.too-many-people");
        }
        if (validFrom == null) {
            throw new AttendanceException("shift.date");
        }
        if (shiftId != null) {
            transaction.executeWithoutResult(tx -> requireActive(shiftId));
        }
        var out = new ArrayList<AssignResult>();
        for (var employeeId : employeeIds.stream().distinct().toList()) {
            try {
                if (!people.exists(employeeId)) {
                    out.add(new AssignResult(employeeId, false, "not-found"));
                    continue;
                }
                people.requireReachForChange(Permission.ATTENDANCE_ASSIGN, employeeId);
                transaction.executeWithoutResult(tx -> assignInside(scope.userId(), employeeId, shiftId, validFrom));
                out.add(new AssignResult(employeeId, true, null));
            } catch (AccessDeniedException e) {
                out.add(new AssignResult(employeeId, false, "not-allowed"));
            } catch (AttendanceException e) {
                out.add(new AssignResult(employeeId, false, e.code()));
            } catch (DataIntegrityViolationException e) {
                out.add(new AssignResult(employeeId, false, "record.changed"));
            }
        }
        return out;
    }

    private void assignInside(UUID by, UUID employeeId, UUID shiftId, LocalDate validFrom) {
        if (validFrom == null) {
            throw new AttendanceException("shift.date");
        }
        if (shiftId != null) {
            requireActive(shiftId);
        }
        locks.requireOpen(employeeId, validFrom);
        var row = employeeShifts.findByEmployeeIdAndValidFrom(employeeId, validFrom)
                .orElseGet(() -> new EmployeeShift(employeeId, validFrom));
        row.setShiftId(shiftId);
        row.touch(by, clock.instant());
        employeeShifts.saveAndFlush(row);
        daily.calendarChangedFrom(employeeId, validFrom);
    }

    private boolean mayAssign(UUID employeeId) {
        try {
            people.requireReachForChange(Permission.ATTENDANCE_ASSIGN, employeeId);
            return true;
        } catch (AccessDeniedException e) {
            return false;
        }
    }

    private Shift requireActive(UUID shiftId) {
        var shift = shifts.findById(shiftId).orElseThrow(() -> new AttendanceException("shift.unknown"));
        if (!shift.isActive()) {
            throw new AttendanceException("shift.switched-off");
        }
        return shift;
    }

    private static View view(Shift s) {
        return new View(s.getId(), s.getVersion(), s.getName(), s.getCode(), s.isFlexible(), s.getStartTime(),
                s.getEndTime(), s.crossesMidnight(), s.getBreakMinutes(), s.getFullDayMinutes(), s.getHalfDayMinutes(),
                s.getLateGraceMinutes(), s.getEarlyGraceMinutes(), s.isActive());
    }

    /** The shifts by id, for the day rules. Run inside a transaction. */
    Map<UUID, Shift> allById() {
        var out = new HashMap<UUID, Shift>();
        shifts.findAll().forEach(s -> out.put(s.getId(), s));
        return out;
    }
}
