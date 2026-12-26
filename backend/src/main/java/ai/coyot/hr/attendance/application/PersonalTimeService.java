package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.EmployeePunching;
import ai.coyot.hr.attendance.domain.EmployeeWeeklyOffs;
import ai.coyot.hr.attendance.infrastructure.EmployeePunchingRepository;
import ai.coyot.hr.attendance.infrastructure.EmployeeWeeklyOffsRepository;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.organization.application.WeeklyOffHistory.Rule;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * What HR sets for one person instead of the branch, always from a date: their own weekly offs (shops, hospitals,
 * security), and that they do not need to punch (directors, owners). Same rights as giving someone a shift.
 */
@Service
public class PersonalTimeService {

    /** One day of the week (1 Monday to 7 Sunday), in which weeks of the month (1 to 5), whole or half. */
    @Schema(name = "PersonWeeklyOff")
    public record Off(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int dayOfWeek,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Integer> weeks,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean halfDay) {
    }

    /** One line of the weekly-off history; {@code own} false: the branch's weekly offs from that date. */
    @Schema(name = "PersonWeeklyOffLine")
    public record OffLine(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate validFrom,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean own,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Off> weeklyOffs) {
    }

    @Schema(name = "PersonPunchingLine")
    public record PunchLine(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate validFrom,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean punchNeeded) {
    }

    @Schema(name = "PersonWorkingTime")
    public record View(
            /** Today's weekly offs, their own or the branch's. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Off> weeklyOffs,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean ownWeeklyOffs,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<OffLine> weeklyOffHistory,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean punchNeeded,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<PunchLine> punchingHistory,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canChange) {
    }

    private final EmployeeWeeklyOffsRepository weeklyOffs;
    private final EmployeePunchingRepository punching;
    private final PersonalTime personal;
    private final PeopleLookup people;
    private final OrganizationLookup organization;
    private final AttendanceLocks locks;
    private final DailyAttendance daily;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final org.springframework.context.ApplicationEventPublisher events;

    PersonalTimeService(EmployeeWeeklyOffsRepository weeklyOffs, EmployeePunchingRepository punching, PersonalTime personal,
            PeopleLookup people, OrganizationLookup organization, AttendanceLocks locks, DailyAttendance daily,
            TransactionTemplate transaction, Clock clock, org.springframework.context.ApplicationEventPublisher events) {
        this.events = events;
        this.weeklyOffs = weeklyOffs;
        this.punching = punching;
        this.personal = personal;
        this.people = people;
        this.organization = organization;
        this.locks = locks;
        this.daily = daily;
        this.transaction = transaction;
        this.clock = clock;
    }

    /** Anyone who may see the person (or the person) can read it. */
    public View forEmployee(UUID employeeId) {
        if (!people.mayView(employeeId)) {
            throw new AccessDeniedException("Missing permission " + Permission.EMPLOYEE_VIEW.code());
        }
        var canChange = TenantContext.current().permissions().contains(Permission.ATTENDANCE_ASSIGN) && mayChange(employeeId);
        return transaction.execute(tx -> {
            var today = organization.today(clock.instant());
            var own = personal.weeklyOffs(employeeId).apply(today);
            var branch = people.branchesOn(List.of(employeeId), today).get(employeeId);
            var now = own != null ? own : branch == null ? List.<Rule>of() : organization.weeklyOffs(branch).on(today);
            return new View(offs(now), own != null,
                    weeklyOffs.findByEmployeeIdOrderByValidFromAsc(employeeId).stream().map(r -> new OffLine(r.getValidFrom(),
                            r.getRules() != null, offs(r.getRules() == null ? List.of() : r.getRules()))).toList(),
                    personal.punchNeeded(employeeId).test(today),
                    punching.findByEmployeeIdOrderByValidFromAsc(employeeId).stream()
                            .map(r -> new PunchLine(r.getValidFrom(), r.isPunchNeeded())).toList(),
                    canChange);
        });
    }

    /** Gives a person their own weekly offs from a date; null: the branch's. The same date again corrects that line. */
    public void setWeeklyOffs(UUID employeeId, List<Off> offs, LocalDate validFrom) {
        if (offs != null && (offs.stream().map(Off::dayOfWeek).distinct().count() != offs.size()
                || offs.stream().anyMatch(o -> o.dayOfWeek() < 1 || o.dayOfWeek() > 7 || o.weeks() == null || o.weeks().isEmpty()
                        || o.weeks().stream().anyMatch(w -> w == null || w < 1 || w > 5)))) {
            throw new AttendanceException("weekly-offs.pattern");
        }
        change(employeeId, validFrom, by -> {
            var row = weeklyOffs.findByEmployeeIdAndValidFrom(employeeId, validFrom)
                    .orElseGet(() -> new EmployeeWeeklyOffs(employeeId, validFrom));
            row.setRules(offs == null ? null : offs.stream().map(o -> new Rule(o.dayOfWeek(), o.weeks(), o.halfDay())).toList());
            row.touch(by, clock.instant());
            weeklyOffs.saveAndFlush(row);
            events.publishEvent(new PersonCalendarChanged(employeeId, validFrom)); // leave counts its days again
            daily.calendarChangedFrom(employeeId, validFrom);
        });
    }

    /** Whether a person needs to punch, from a date. Without punching, every working day counts as Present. */
    public void setPunchNeeded(UUID employeeId, boolean needed, LocalDate validFrom) {
        change(employeeId, validFrom, by -> {
            var row = punching.findByEmployeeIdAndValidFrom(employeeId, validFrom)
                    .orElseGet(() -> new EmployeePunching(employeeId, validFrom));
            row.setPunchNeeded(needed);
            row.touch(by, clock.instant());
            punching.saveAndFlush(row);
            // Someone who never punched may have no days yet: they start on this date.
            daily.calculateFrom(employeeId, validFrom);
        });
    }

    private void change(UUID employeeId, LocalDate validFrom, java.util.function.Consumer<UUID> work) {
        var scope = TenantContext.require(Permission.ATTENDANCE_ASSIGN);
        people.requireReachForChange(Permission.ATTENDANCE_ASSIGN, employeeId);
        if (validFrom == null) {
            throw new AttendanceException("shift.date");
        }
        try {
            transaction.executeWithoutResult(tx -> {
                locks.requireOpen(employeeId, validFrom);
                work.accept(scope.userId());
            });
        } catch (DataIntegrityViolationException e) {
            throw new AttendanceException("record.changed");
        }
    }

    private boolean mayChange(UUID employeeId) {
        try {
            people.requireReachForChange(Permission.ATTENDANCE_ASSIGN, employeeId);
            return true;
        } catch (AccessDeniedException e) {
            return false;
        }
    }

    private static List<Off> offs(List<Rule> rules) {
        return rules.stream().map(r -> new Off(r.dayOfWeek(), r.weeks(), r.halfDay())).toList();
    }
}
