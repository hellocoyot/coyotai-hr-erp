package ai.coyot.hr.leave.application;

import ai.coyot.hr.attendance.application.OptionalHolidays;
import ai.coyot.hr.attendance.application.WorkCalendar;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.leave.domain.LeavePart;
import ai.coyot.hr.leave.domain.LeaveRequest;
import ai.coyot.hr.leave.domain.LeaveRequestDay;
import ai.coyot.hr.leave.domain.LeaveType;
import ai.coyot.hr.leave.infrastructure.LeaveRequestDayRepository;
import ai.coyot.hr.leave.infrastructure.LeaveRequestRepository;
import ai.coyot.hr.leave.infrastructure.LeaveTypeRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Who is away in a month. Managers see their direct reports and HR the people their role reaches, with the kind of
 * leave and also leave that still waits. Everyone else sees only the names in their own department at their own branch.
 * The reason and the certificate are never part of it.
 */
@Service
public class LeaveCalendar {

    @Schema(name = "LeaveCalendarPerson")
    public record Away(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID employeeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LeavePart part,
            /** Empty for an optional holiday. */
            String leaveType,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean waiting) {
    }

    @Schema(name = "LeaveCalendarDay")
    public record Day(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate date,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean weeklyOff,
            /** Only half of the day is a weekly off. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean half,
            String holiday,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Away> people) {
    }

    @Schema(name = "LeaveCalendarMonth")
    public record Month(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate month,
            /** The branch whose weekly offs and holidays are marked; empty when there is none to choose. */
            String offsOf,
            /** The person looking has direct reports, so "my team" is a choice. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean hasTeam,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Day> days) {
    }

    @Schema(name = "AwayColleague")
    public record Colleague(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            /** Half of the day only. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean half) {
    }

    @Schema(name = "AwayDay")
    public record AwayDay(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate date,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean weeklyOff,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean half,
            String holiday,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Colleague> people) {
    }

    @Schema(name = "AwayMonth")
    public record AwayMonth(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate month,
            /** Empty: the person has no department, so there are no colleagues to show. */
            String department,
            String branch,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<AwayDay> days) {
    }

    private final TeamLeaveService team;
    private final LeaveRequestRepository requests;
    private final LeaveRequestDayRepository days;
    private final LeaveTypeRepository types;
    private final OptionalHolidays picks;
    private final WorkCalendar calendar;
    private final PeopleLookup people;
    private final OrganizationLookup organization;
    private final TransactionTemplate transaction;
    private final Clock clock;

    LeaveCalendar(TeamLeaveService team, LeaveRequestRepository requests, LeaveRequestDayRepository days, LeaveTypeRepository types,
            OptionalHolidays picks, WorkCalendar calendar, PeopleLookup people, OrganizationLookup organization,
            TransactionTemplate transaction, Clock clock) {
        this.team = team;
        this.requests = requests;
        this.days = days;
        this.types = types;
        this.picks = picks;
        this.calendar = calendar;
        this.people = people;
        this.organization = organization;
        this.transaction = transaction;
        this.clock = clock;
    }

    /** For managers and HR. {@code onlyTeam}: only the direct reports. */
    public Month team(LocalDate month, UUID branch, UUID department, boolean onlyTeam) {
        var first = first(month);
        return transaction.execute(tx -> {
            var visible = team.visible(branch, department, null);
            var reports = Set.copyOf(people.myDirectReports());
            if (onlyTeam) {
                visible = java.util.Optional.of(visible.map(ids -> reports.stream().filter(ids::contains).collect(Collectors.toSet())).orElse(reports));
            }
            var ids = visible.orElse(null);
            var byDay = away(first, true);
            byDay.values().forEach(rows -> rows.removeIf(a -> ids != null && !ids.contains(a.employeeId())));
            var marks = marks(branch == null ? myBranch() : branch, first);
            return new Month(first, marks.name(), !reports.isEmpty(), marks.days().stream()
                    .map(d -> new Day(d.date(), d.weeklyOff(), d.half(), d.holidayName(), byDay.getOrDefault(d.date(), List.of()))).toList());
        });
    }

    /** For everyone: the colleagues of the own department at the own branch, by name only and without waiting leave. */
    public AwayMonth colleagues(LocalDate month) {
        var first = first(month);
        var me = people.myEmployeeId().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return transaction.execute(tx -> {
            var mine = people.placementOn(me, organization.today(clock.instant())).filter(p -> !p.exited());
            var branch = mine.map(PeopleLookup.Placement::branchId).orElse(null);
            var department = mine.map(PeopleLookup.Placement::departmentId).orElse(null);
            var marks = marks(branch, first);
            Map<LocalDate, List<Away>> byDay = department == null || branch == null ? Map.of() : away(first, false);
            return new AwayMonth(first, department == null ? null : organization.departmentNames(List.of(department)).get(department),
                    marks.name(), marks.days().stream().map(d -> new AwayDay(d.date(), d.weeklyOff(), d.half(), d.holidayName(),
                            byDay.getOrDefault(d.date(), List.of()).stream()
                                    .filter(a -> !a.employeeId().equals(me) && people.placementOn(a.employeeId(), d.date())
                                            .filter(p -> branch.equals(p.branchId()) && department.equals(p.departmentId())).isPresent())
                                    .collect(Collectors.groupingBy(Away::employeeId, java.util.LinkedHashMap::new, Collectors.toList()))
                                    .values().stream().map(rows -> new Colleague(rows.getFirst().name(),
                                            rows.size() == 1 && rows.getFirst().part() != LeavePart.FULL)).toList())).toList());
        });
    }

    // ----- helpers -----

    private record Marks(String name, List<WorkCalendar.BranchDay> days) {
    }

    /** The weekly offs and holidays of a branch; without one, of the company's only branch. */
    private Marks marks(UUID chosen, LocalDate first) {
        var last = first.plusMonths(1).minusDays(1);
        var places = organization.places().stream().filter(OrganizationLookup.BranchPlace::active).toList();
        var branch = chosen != null ? chosen : places.size() == 1 ? places.getFirst().id() : null;
        return branch == null || organization.branch(branch).isEmpty()
                ? new Marks(null, first.datesUntil(last.plusDays(1)).map(d -> new WorkCalendar.BranchDay(d, false, false, null)).toList())
                : new Marks(organization.branch(branch).get().name(), calendar.branchDays(branch, first, last));
    }

    private UUID myBranch() {
        return people.myEmployeeId().flatMap(me -> people.placementOn(me, organization.today(clock.instant())))
                .map(PeopleLookup.Placement::branchId).orElse(null);
    }

    /** Everybody who is away, by day and name. Days of leave that fall on a day off are no days away. */
    private Map<LocalDate, List<Away>> away(LocalDate first, boolean withWaiting) {
        var last = first.plusMonths(1).minusDays(1);
        var found = days.findByLeaveDateBetweenAndCancelledFalse(first, last).stream().filter(d -> d.getDays().signum() > 0).toList();
        var live = requests.findAllById(found.stream().map(LeaveRequestDay::getRequestId).distinct().toList()).stream()
                .filter(r -> r.getStatus() == LeaveRequest.Status.APPROVED || withWaiting && r.isLive())
                .collect(Collectors.toMap(LeaveRequest::getId, r -> r));
        var names = types.findAll().stream().collect(Collectors.toMap(LeaveType::getId, LeaveType::getName));
        var picked = picks.between(first, last);
        var everyone = new HashSet<UUID>();
        live.values().forEach(r -> everyone.add(r.getEmployeeId()));
        picked.forEach(p -> everyone.add(p.employeeId()));
        var labels = people.labels(List.copyOf(everyone));
        var out = new HashMap<LocalDate, List<Away>>();
        for (var day : found) {
            var request = live.get(day.getRequestId());
            if (request != null) {
                out.computeIfAbsent(day.getLeaveDate(), k -> new ArrayList<>()).add(new Away(day.getEmployeeId(),
                        labels.get(day.getEmployeeId()).name(), day.getPart(), names.get(request.getLeaveTypeId()),
                        request.getStatus() == LeaveRequest.Status.OPEN));
            }
        }
        picked.forEach(p -> out.computeIfAbsent(p.date(), k -> new ArrayList<>())
                .add(new Away(p.employeeId(), labels.get(p.employeeId()).name(), LeavePart.FULL, null, false)));
        out.values().forEach(rows -> rows.sort(Comparator.comparing((Away a) -> a.name().toLowerCase()).thenComparing(Away::employeeId)));
        return out;
    }

    private LocalDate first(LocalDate month) {
        var day = month == null ? organization.today(clock.instant()) : month;
        if (day.getYear() < 2000 || day.getYear() > 2100) {
            throw new LeaveException("leave.dates");
        }
        return day.withDayOfMonth(1);
    }
}
