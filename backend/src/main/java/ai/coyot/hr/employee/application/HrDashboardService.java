package ai.coyot.hr.employee.application;

import ai.coyot.hr.employee.domain.Employee;
import ai.coyot.hr.employee.domain.EmployeeJob;
import ai.coyot.hr.employee.domain.PersonDocument;
import ai.coyot.hr.employee.infrastructure.EmployeeJobRepository;
import ai.coyot.hr.employee.infrastructure.PersonDocumentRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import ai.coyot.hr.workflow.Approvals;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.Month;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The HR dashboard, part 1: live numbers about the people the signed-in person may see (employee.view, limited to
 * their branch, legal company or department when their role is limited). Nothing is stored. Each number is one small
 * piece of {@link #get}; people whose current job is Exited are left out of every number.
 */
@Service
public class HrDashboardService {

    /** Joined within this many days counts as a new joining. */
    static final int NEW_JOINING_DAYS = 30;
    /** Birthdays and work anniversaries within this many days are listed. */
    static final int UPCOMING_DAYS = 30;
    /** Contracts that end within this many days are due for renewal. */
    static final int RENEWAL_DAYS = 60;
    /** The most names a list carries; the count is always complete. */
    static final int MOST_ITEMS = 500;

    @Schema(name = "DashboardPerson")
    public record Item(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID employeeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String employeeNumber,
            /** The joining, birthday, anniversary, probation-end or contract-end date, when the list has one. */
            LocalDate date,
            /** Years (anniversaries) or notice days (notice period), when the list has one. */
            Integer number) {
    }

    @Schema(name = "DashboardList")
    public record Widget(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long count,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Item> items) {
    }

    @Schema(name = "DashboardBar")
    public record Bar(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long count) {
    }

    @Schema(name = "HrDashboard")
    public record Dashboard(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate today,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long total,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long active,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Widget newJoinings,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Widget onProbation,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Widget birthdays,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Widget anniversaries,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Widget renewals,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Widget onNotice,
            /** Documents waiting for HR to accept; empty for someone who may not see documents. */
            Long pendingDocuments,
            /** Requests waiting for the signed-in person to decide. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long pendingApprovals,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Bar> byDepartment,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Bar> byBranch) {
    }

    /** One person with the job that applies today (none if they have no job yet). */
    private record Who(Employee employee, EmployeeJob job) {
    }

    private final EmployeeService employees;
    private final EmployeeAccess access;
    private final EmployeeJobRepository jobRows;
    private final PersonDocumentRepository documentRows;
    private final DocumentTypeService types;
    private final OrganizationLookup organization;
    private final Approvals approvals;
    private final TransactionTemplate transaction;

    HrDashboardService(EmployeeService employees, EmployeeAccess access, EmployeeJobRepository jobRows,
            PersonDocumentRepository documentRows, DocumentTypeService types, OrganizationLookup organization,
            Approvals approvals, TransactionTemplate transaction) {
        this.employees = employees;
        this.access = access;
        this.jobRows = jobRows;
        this.documentRows = documentRows;
        this.types = types;
        this.organization = organization;
        this.approvals = approvals;
        this.transaction = transaction;
    }

    /** The numbers, optionally for one legal company and/or one branch. */
    public Dashboard get(UUID legalEntityId, UUID branchId) {
        TenantContext.require(Permission.EMPLOYEE_VIEW);
        var today = access.today();
        var viewable = employees.reachable(Permission.EMPLOYEE_VIEW, null, null, null, null, Integer.MAX_VALUE);
        var pendingApprovals = approvals.inboxCount();
        return transaction.execute(tx -> {
            var people = current(viewable, today, legalEntityId, branchId);
            var onNotice = people.stream().filter(p -> status(p) == EmployeeJob.Status.ON_NOTICE).toList();
            var withJob = people.stream().filter(p -> p.job() != null).toList();
            return new Dashboard(today, people.size(),
                    people.stream().filter(p -> status(p) == EmployeeJob.Status.ACTIVE).count(),
                    widget(people, p -> {
                        var joined = p.employee().getDateOfJoining();
                        return joined != null && !joined.isBefore(today.minusDays(NEW_JOINING_DAYS)) && !joined.isAfter(today)
                                ? item(p, joined, null) : null;
                    }, byDate()),
                    widget(people, p -> {
                        var end = probationEnd(p);
                        return end != null && today.isBefore(end) ? item(p, end, null) : null;
                    }, byDate()),
                    widget(people, p -> {
                        var born = p.employee().getDateOfBirth();
                        if (born == null) {
                            return null;
                        }
                        var next = nextOccurrence(born, today);
                        return !next.isAfter(today.plusDays(UPCOMING_DAYS)) ? item(p, next, null) : null;
                    }, byDate()),
                    widget(people, p -> {
                        var joined = p.employee().getDateOfJoining();
                        if (joined == null) {
                            return null;
                        }
                        var next = nextOccurrence(joined, today);
                        var years = next.getYear() - joined.getYear();
                        return years >= 1 && !next.isAfter(today.plusDays(UPCOMING_DAYS)) ? item(p, next, years) : null;
                    }, byDate()),
                    widget(people, p -> {
                        var end = p.job() == null ? null : p.job().getContractEndDate();
                        return end != null && !end.isBefore(today) && !end.isAfter(today.plusDays(RENEWAL_DAYS))
                                ? item(p, end, null) : null;
                    }, byDate()),
                    widget(onNotice, p -> item(p, null, p.job().getNoticePeriodDays()),
                            Comparator.comparing((Item i) -> i.name().toLowerCase()).thenComparing(Item::employeeId)),
                    pendingDocuments(people, today),
                    pendingApprovals,
                    bars(withJob, p -> p.job().getDepartmentId(), organization::departmentNames),
                    bars(withJob, p -> p.job().getLocationId(), organization::branchNames));
        });
    }

    // ----- inside -----

    /** The people who are not Exited and, if a filter is chosen, work in that legal company and/or branch. */
    private List<Who> current(List<Employee> viewable, LocalDate today, UUID legalEntityId, UUID branchId) {
        var jobs = new HashMap<UUID, EmployeeJob>();
        for (var from = 0; from < viewable.size(); from += 1000) {
            var ids = viewable.subList(from, Math.min(viewable.size(), from + 1000)).stream().map(Employee::getId).toList();
            jobRows.applying(ids, today).forEach(j -> jobs.putIfAbsent(j.getEmployeeId(), j));
        }
        var out = new ArrayList<Who>();
        for (var employee : viewable) {
            var job = jobs.get(employee.getId());
            if (job != null && job.getEmploymentStatus() == EmployeeJob.Status.EXITED) {
                continue;
            }
            if ((legalEntityId != null || branchId != null) && (job == null
                    || (legalEntityId != null && !legalEntityId.equals(job.getLegalEntityId()))
                    || (branchId != null && !branchId.equals(job.getLocationId())))) {
                continue;
            }
            out.add(new Who(employee, job));
        }
        return out;
    }

    private static EmployeeJob.Status status(Who who) {
        return who.job() == null ? null : who.job().getEmploymentStatus();
    }

    /** The confirmation date if HR set one, otherwise joining date plus the job's probation months; none if neither. */
    static LocalDate probationEnd(Who who) {
        if (who.job() == null) {
            return null;
        }
        if (who.job().getConfirmationDate() != null) {
            return who.job().getConfirmationDate();
        }
        var months = who.job().getProbationMonths();
        var joined = who.employee().getDateOfJoining();
        return months == null || months <= 0 || joined == null ? null : joined.plusMonths(months);
    }

    /** The next day (today or later) on which this date's day and month come round; 29 February falls on 28 February in other years. */
    static LocalDate nextOccurrence(LocalDate date, LocalDate today) {
        var thisYear = inYear(date, today.getYear());
        return thisYear.isBefore(today) ? inYear(date, today.getYear() + 1) : thisYear;
    }

    private static LocalDate inYear(LocalDate date, int year) {
        var leap = java.time.Year.isLeap(year);
        return date.getMonth() == Month.FEBRUARY && date.getDayOfMonth() == 29 && !leap
                ? LocalDate.of(year, 2, 28) : LocalDate.of(year, date.getMonth(), date.getDayOfMonth());
    }

    private static Item item(Who who, LocalDate date, Integer number) {
        return new Item(who.employee().getId(), who.employee().getName(), who.employee().getEmployeeNumber(), date, number);
    }

    private static Comparator<Item> byDate() {
        return Comparator.comparing(Item::date).thenComparing(i -> i.name().toLowerCase()).thenComparing(Item::employeeId);
    }

    private static Widget widget(List<Who> people, Function<Who, Item> pick, Comparator<Item> order) {
        var all = people.stream().map(pick).filter(i -> i != null).sorted(order).toList();
        return new Widget(all.size(), all.stream().limit(MOST_ITEMS).toList());
    }

    private static List<Bar> bars(List<Who> people, Function<Who, UUID> group,
            Function<List<UUID>, Map<UUID, String>> names) {
        var counts = people.stream().filter(p -> group.apply(p) != null)
                .collect(Collectors.groupingBy(group, Collectors.counting()));
        var label = names.apply(new ArrayList<>(counts.keySet()));
        return counts.entrySet().stream()
                .map(e -> new Bar(e.getKey(), label.getOrDefault(e.getKey(), ""), e.getValue()))
                .sorted(Comparator.comparingLong(Bar::count).reversed().thenComparing(b -> b.name().toLowerCase())
                        .thenComparing(Bar::id))
                .toList();
    }

    /** Documents waiting for HR to accept, for the people in the numbers whom the viewer may see documents of. */
    private Long pendingDocuments(List<Who> people, LocalDate today) {
        var scope = TenantContext.current();
        if (!scope.permissions().contains(Permission.EMPLOYEE_DOCUMENTS_VIEW)) {
            return null;
        }
        var theirs = people.stream().filter(p -> p.job() != null && reaches(Permission.EMPLOYEE_DOCUMENTS_VIEW, p.job()))
                .collect(Collectors.toMap(p -> p.employee().getId(), p -> p));
        var allTypes = types.all();
        long count = 0;
        var ids = new ArrayList<>(theirs.keySet());
        for (var from = 0; from < ids.size(); from += 1000) {
            for (var document : documentRows.findByEmployeeIdIn(ids.subList(from, Math.min(ids.size(), from + 1000)))) {
                if (!document.isActive() || document.getStatus() != PersonDocument.Status.PENDING) {
                    continue;
                }
                var type = allTypes.get(document.getDocumentTypeId());
                if (type != null && type.isConfidential()
                        && !reaches(Permission.EMPLOYEE_DOCUMENTS_CONFIDENTIAL, theirs.get(document.getEmployeeId()).job())) {
                    continue;
                }
                count++;
            }
        }
        return count;
    }

    /** Whether the signed-in person's {@code permission} reaches someone whose job is this one. */
    private static boolean reaches(Permission permission, EmployeeJob job) {
        var scope = TenantContext.current();
        return scope.permissions().contains(permission) && scope.limit(permission)
                .map(l -> l.covers(job.getLocationId(), job.getLegalEntityId(), job.getDepartmentId())).orElse(true);
    }
}
