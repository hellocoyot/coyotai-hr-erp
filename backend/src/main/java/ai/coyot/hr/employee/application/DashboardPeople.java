package ai.coyot.hr.employee.application;

import ai.coyot.hr.employee.domain.Employee;
import ai.coyot.hr.employee.domain.EmployeeJob;
import ai.coyot.hr.employee.infrastructure.EmployeeJobRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import java.time.Clock;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Whom the attendance and leave cards of the HR dashboard are about (step 2.8): the people the signed-in person may see
 * both as employees and for the card's own permission, for the chosen legal company and branch.
 */
@Service
@Transactional(readOnly = true)
public class DashboardPeople {

    /**
     * One person. {@code today}: the date at their branch. {@code employed}: they have a job now and have not left;
     * someone who left can still have days of this month that HR must finish.
     */
    public record Who(UUID id, String name, String number, LocalDate today, boolean employed) {
    }

    private final EmployeeService employees;
    private final EmployeeAccess access;
    private final EmployeeJobRepository jobs;
    private final OrganizationLookup organization;
    private final Clock clock;

    DashboardPeople(EmployeeService employees, EmployeeAccess access, EmployeeJobRepository jobs,
            OrganizationLookup organization, Clock clock) {
        this.employees = employees;
        this.access = access;
        this.jobs = jobs;
        this.organization = organization;
        this.clock = clock;
    }

    /** By name. Needs {@code employee.view} and {@code permission}. */
    public List<Who> visible(Permission permission, UUID legalEntityId, UUID branchId) {
        TenantContext.require(Permission.EMPLOYEE_VIEW);
        TenantContext.require(permission);
        var reached = reachable(permission).stream().map(Employee::getId).collect(Collectors.toSet());
        var people = reachable(Permission.EMPLOYEE_VIEW).stream().filter(e -> reached.contains(e.getId())).toList();
        var jobOf = new HashMap<UUID, EmployeeJob>();
        for (var from = 0; from < people.size(); from += 1000) {
            var ids = people.subList(from, Math.min(people.size(), from + 1000)).stream().map(Employee::getId).toList();
            jobs.applying(ids, access.today()).forEach(j -> jobOf.putIfAbsent(j.getEmployeeId(), j));
        }
        var now = clock.instant();
        var company = organization.today(now);
        var todayAt = new HashMap<UUID, LocalDate>();
        return people.stream().map(e -> {
            var job = jobOf.get(e.getId());
            if (legalEntityId != null && (job == null || !legalEntityId.equals(job.getLegalEntityId()))
                    || branchId != null && (job == null || !branchId.equals(job.getLocationId()))) {
                return null;
            }
            var branch = job == null ? null : job.getLocationId();
            return new Who(e.getId(), e.getName(), e.getEmployeeNumber(),
                    branch == null ? company : todayAt.computeIfAbsent(branch, b -> organization.todayAt(b, now)),
                    job != null && job.getEmploymentStatus() != EmployeeJob.Status.EXITED);
        }).filter(Objects::nonNull).toList();
    }

    private List<Employee> reachable(Permission permission) {
        return employees.reachable(permission, null, null, null, null, Integer.MAX_VALUE);
    }
}
