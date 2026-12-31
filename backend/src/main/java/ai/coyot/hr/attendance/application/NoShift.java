package ai.coyot.hr.attendance.application;

import ai.coyot.hr.access.application.RoleLookup;
import ai.coyot.hr.attendance.domain.AttendanceDay;
import ai.coyot.hr.attendance.domain.EmployeeShift;
import ai.coyot.hr.attendance.domain.ExtraShift;
import ai.coyot.hr.attendance.domain.LocationDefaultShift;
import ai.coyot.hr.attendance.infrastructure.AttendanceDayRepository;
import ai.coyot.hr.attendance.infrastructure.EmployeeShiftRepository;
import ai.coyot.hr.attendance.infrastructure.ExtraShiftRepository;
import ai.coyot.hr.attendance.infrastructure.LocationDefaultShiftRepository;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.notification.Notice;
import ai.coyot.hr.notification.Notifications;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.access.domain.BuiltinRole;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * People whose days cannot be worked out because they have no shift. The app never guesses present or absent for them:
 * it reminds HR, and lists them with the first day they need a shift for.
 */
@Service
@Transactional(readOnly = true)
public class NoShift {

    private static final int DAYS_BACK = 400;
    private static final int MOST_PEOPLE = 10_000;
    private static final int MOST_NAMES = 10;
    static final int DAYS_BEFORE_MONTH_END = 3;

    @Schema(name = "PersonWithoutShift")
    public record Person(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID employeeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String employeeNumber,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String employeeName,
            /** The first open day that needs a shift; today when they only lack one now. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate since,
            /** The open days that wait for a shift. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int days) {
    }

    private record Missing(LocalDate since, int days) {
    }

    private final PeopleLookup people;
    private final OrganizationLookup organization;
    private final EmployeeShiftRepository employeeShifts;
    private final LocationDefaultShiftRepository defaults;
    private final AttendanceDayRepository days;
    private final ExtraShiftRepository extras;
    private final AttendanceLocks locks;
    private final AttendanceStarts starts;
    private final RoleLookup roles;
    private final Notifications notifications;
    private final Clock clock;

    NoShift(PeopleLookup people, OrganizationLookup organization, EmployeeShiftRepository employeeShifts,
            LocationDefaultShiftRepository defaults, AttendanceDayRepository days, ExtraShiftRepository extras, AttendanceLocks locks,
            AttendanceStarts starts, RoleLookup roles, Notifications notifications, Clock clock) {
        this.people = people;
        this.organization = organization;
        this.employeeShifts = employeeShifts;
        this.defaults = defaults;
        this.days = days;
        this.extras = extras;
        this.locks = locks;
        this.starts = starts;
        this.roles = roles;
        this.notifications = notifications;
        this.clock = clock;
    }

    /** The people the signed-in person may give a shift, who need one; the longest without first. */
    public List<Person> list() {
        TenantContext.require(Permission.ATTENDANCE_ASSIGN);
        var reach = people.reachable(Permission.ATTENDANCE_ASSIGN, null, null, MOST_PEOPLE).stream()
                .collect(Collectors.toMap(PeopleLookup.Person::id, p -> p));
        return missing().entrySet().stream().filter(e -> reach.containsKey(e.getKey())).map(e -> {
            var p = reach.get(e.getKey());
            return new Person(p.id(), p.number(), p.name(), e.getValue().since(), e.getValue().days());
        }).sorted(Comparator.comparing(Person::since).thenComparing(Person::employeeName, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Person::employeeId)).toList();
    }

    /** Tells HR the names, on Mondays and three days before the month ends. Returns how many were told. */
    @Transactional
    public int remind() {
        var today = organization.today(clock.instant());
        if (today.getDayOfWeek() != DayOfWeek.MONDAY && today.getDayOfMonth() != today.lengthOfMonth() - DAYS_BEFORE_MONTH_END) {
            return 0;
        }
        var ids = missing().keySet();
        if (ids.isEmpty()) {
            return 0;
        }
        var names = people.labels(ids);
        var admins = new ArrayList<UUID>();
        var perReader = new HashMap<UUID, TreeSet<String>>();
        for (var id : ids) {
            var place = people.placementOn(id, today).filter(p -> p.branchId() != null).flatMap(p -> organization.branch(p.branchId())
                    .map(b -> new RoleLookup.Place(p.branchId(), b.legalEntityId(), p.departmentId())));
            var readers = roles.holdersFor(BuiltinRole.HR_MANAGER.name(), null, place);
            if (readers.isEmpty()) {
                if (admins.isEmpty()) {
                    admins.addAll(roles.companyAdmins());
                }
                readers = admins;
            }
            var label = names.get(id);
            readers.forEach(r -> perReader.computeIfAbsent(r, k -> new TreeSet<>(String.CASE_INSENSITIVE_ORDER))
                    .add(label.name() + " (" + label.number() + ")"));
        }
        perReader.forEach((reader, all) -> notifications.send(new Notice(reader, "attendance.no-shift", Map.of(
                "count", all.size() == 1 ? "1 person is" : all.size() + " people are",
                "names", all.stream().limit(MOST_NAMES).collect(Collectors.joining(", "))
                        + (all.size() > MOST_NAMES ? " and " + (all.size() - MOST_NAMES) + " more" : "")),
                "/people/attendance?noShift=1")));
        return perReader.size();
    }

    private Map<UUID, Missing> missing() {
        var today = organization.today(clock.instant());
        var out = new HashMap<UUID, Missing>();
        withoutShift(today).forEach(id -> out.put(id, new Missing(today, 0)));
        var from = today.minusDays(DAYS_BACK);
        var asked = extras.agreed(from, today).stream().filter(e -> e.getKind() == ExtraShift.Kind.DAY_OFF)
                .map(e -> Map.entry(e.getEmployeeId(), e.getWorkDate())).collect(Collectors.toSet());
        var waiting = new ArrayList<>(days.findByStatusAndWorkDateBetween(AttendanceDay.Status.NO_SHIFT, from, today));
        days.findByWorkedOnOffDayTrueAndShiftIdIsNullAndWorkDateBetween(from, today).stream()
                .filter(d -> AttendanceLocks.withoutShiftOnDayOff(d, asked)).forEach(waiting::add);
        for (var d : waiting) {
            if (!locks.isLockedFor(d.getEmployeeId(), d.getWorkDate())) {
                out.merge(d.getEmployeeId(), new Missing(d.getWorkDate(), 1), (a, b) ->
                        new Missing(a.since().isBefore(b.since()) ? a.since() : b.since(), a.days() + b.days()));
            }
        }
        return out;
    }

    /** The people who work today and have neither a shift of their own nor a branch default. Before attendance starts nobody needs one. */
    List<UUID> withoutShift(LocalDate today) {
        var own = new HashMap<UUID, EmployeeShift>();
        employeeShifts.findAll().stream().filter(s -> !s.getValidFrom().isAfter(today))
                .sorted(Comparator.comparing(EmployeeShift::getValidFrom)).forEach(s -> own.put(s.getEmployeeId(), s));
        var usual = new HashMap<UUID, LocationDefaultShift>();
        defaults.findAll().stream().filter(d -> !d.getValidFrom().isAfter(today))
                .sorted(Comparator.comparing(LocationDefaultShift::getValidFrom)).forEach(d -> usual.put(d.getLocationId(), d));
        var startDates = starts.dates();
        return people.termsOn(today).entrySet().stream().filter(e -> e.getValue().branchId() != null
                && !startDates.isBefore(e.getValue().branchId(), today)).filter(e -> {
            var mine = own.get(e.getKey());
            var branch = usual.get(e.getValue().branchId());
            return (mine == null || mine.getShiftId() == null) && (branch == null || branch.getShiftId() == null);
        }).map(Map.Entry::getKey).toList();
    }
}
