package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.EmployeeShift;
import ai.coyot.hr.attendance.domain.LocationDefaultShift;
import ai.coyot.hr.attendance.infrastructure.EmployeeShiftRepository;
import ai.coyot.hr.attendance.infrastructure.LocationDefaultShiftRepository;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What is still missing for attendance to be worked out right: nothing refuses to work without it, so days would be
 * wrong without anyone noticing. Only branches where someone works today are looked at.
 */
@Service
@Transactional(readOnly = true)
public class SetupCheck {

    /** From this month on, next year's holiday calendar is asked for too. */
    static final int NEXT_YEAR_FROM_MONTH = 11;
    private static final int MOST_NAMES = 5;

    public enum Kind { NO_SHIFT, NO_WEEKLY_OFF, NO_HOLIDAYS, NO_MANAGER }

    /** One thing to set up. {@code names}: the branches (or people) it is about, at most five of {@code count}. */
    @Schema(name = "AttendanceSetupProblem")
    public record Problem(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Kind kind,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int count,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> names,
            /** The year without holidays. */
            Integer year,
            /** How many people have no shift. */
            Integer people) {
    }

    private final PeopleLookup people;
    private final OrganizationLookup organization;
    private final HolidayService holidays;
    private final EmployeeShiftRepository employeeShifts;
    private final LocationDefaultShiftRepository defaults;
    private final PersonalTime personal;
    private final Clock clock;

    SetupCheck(PeopleLookup people, OrganizationLookup organization, HolidayService holidays,
            EmployeeShiftRepository employeeShifts, LocationDefaultShiftRepository defaults, PersonalTime personal,
            Clock clock) {
        this.personal = personal;
        this.people = people;
        this.organization = organization;
        this.holidays = holidays;
        this.employeeShifts = employeeShifts;
        this.defaults = defaults;
        this.clock = clock;
    }

    public List<Problem> problems() {
        TenantContext.require(Permission.ATTENDANCE_SETUP);
        var today = organization.today(clock.instant());
        var branchOf = new HashMap<UUID, UUID>();
        people.termsOn(today).forEach((id, job) -> {
            if (job.branchId() != null) {
                branchOf.put(id, job.branchId());
            }
        });
        var branchNames = new HashMap<UUID, String>();
        organization.places().forEach(p -> branchNames.put(p.id(), p.name()));
        var branches = branchOf.values().stream().distinct().toList();
        var out = new ArrayList<Problem>();

        var withoutShift = withoutShift(branchOf, today);
        if (!withoutShift.isEmpty()) {
            var where = names(withoutShift.stream().map(branchOf::get).distinct().toList(), branchNames);
            out.add(new Problem(Kind.NO_SHIFT, where.size(), first(where), null, withoutShift.size()));
        }
        var noOff = names(branches.stream().filter(b -> organization.weeklyOffs(b).on(today).isEmpty())
                // A branch where everyone has weekly offs of their own needs none.
                .filter(b -> branchOf.entrySet().stream().filter(e -> e.getValue().equals(b))
                        .anyMatch(e -> personal.weeklyOffs(e.getKey()).apply(today) == null)).toList(), branchNames);
        if (!noOff.isEmpty()) {
            out.add(new Problem(Kind.NO_WEEKLY_OFF, noOff.size(), first(noOff), null, null));
        }
        var lastYear = today.getMonthValue() >= NEXT_YEAR_FROM_MONTH ? today.getYear() + 1 : today.getYear();
        for (var year = today.getYear(); year <= lastYear; year++) {
            var from = LocalDate.of(year, 1, 1);
            var without = names(branches.stream()
                    .filter(b -> holidays.forBranch(b, from, from.plusYears(1).minusDays(1)).isEmpty()).toList(), branchNames);
            if (!without.isEmpty()) {
                out.add(new Problem(Kind.NO_HOLIDAYS, without.size(), first(without), year, null));
            }
        }
        var noManager = people.withoutManager(today);
        if (!noManager.isEmpty()) {
            var labels = people.labels(noManager).values().stream().map(PeopleLookup.Label::name)
                    .sorted(String.CASE_INSENSITIVE_ORDER).toList();
            out.add(new Problem(Kind.NO_MANAGER, noManager.size(), first(labels), null, null));
        }
        return out;
    }

    /** The people who need to punch and have neither a shift of their own nor a branch default today. */
    private List<UUID> withoutShift(Map<UUID, UUID> branchOf, LocalDate today) {
        var own = new HashMap<UUID, EmployeeShift>();
        employeeShifts.findAll().stream().filter(s -> !s.getValidFrom().isAfter(today))
                .sorted(Comparator.comparing(EmployeeShift::getValidFrom)).forEach(s -> own.put(s.getEmployeeId(), s));
        var usual = new HashMap<UUID, LocationDefaultShift>();
        defaults.findAll().stream().filter(d -> !d.getValidFrom().isAfter(today))
                .sorted(Comparator.comparing(LocationDefaultShift::getValidFrom)).forEach(d -> usual.put(d.getLocationId(), d));
        var punchNeeded = personal.punchNeeded(branchOf.keySet());
        return branchOf.entrySet().stream().filter(e -> {
            if (punchNeeded.containsKey(e.getKey()) && !punchNeeded.get(e.getKey()).test(today)) {
                return false;
            }
            var mine = own.get(e.getKey());
            var branch = usual.get(e.getValue());
            return (mine == null || mine.getShiftId() == null) && (branch == null || branch.getShiftId() == null);
        }).map(Map.Entry::getKey).toList();
    }

    private static List<String> names(Collection<UUID> ids, Map<UUID, String> byId) {
        var out = new TreeSet<>(String.CASE_INSENSITIVE_ORDER.thenComparing(Comparator.naturalOrder()));
        ids.forEach(id -> out.add(byId.getOrDefault(id, "")));
        return List.copyOf(out);
    }

    private static List<String> first(List<String> names) {
        return names.stream().limit(MOST_NAMES).toList();
    }
}
