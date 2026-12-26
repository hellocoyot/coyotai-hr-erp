package ai.coyot.hr.employee.application;

import ai.coyot.hr.access.application.RoleLookup;
import ai.coyot.hr.employee.domain.Employee;
import ai.coyot.hr.employee.domain.EmployeeJob;
import ai.coyot.hr.employee.infrastructure.EmployeeJobRepository;
import ai.coyot.hr.employee.infrastructure.EmployeeRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.workflow.OrgChart;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tells the approval engine who a person reports to and where they work, from their job today, and who leads their
 * department (set in the department itself).
 */
@Component
@Transactional(readOnly = true)
class EmployeeOrgChart implements OrgChart {

    private final EmployeeRepository employees;
    private final EmployeeJobRepository jobs;
    private final OrganizationLookup organization;
    private final Clock clock;

    EmployeeOrgChart(EmployeeRepository employees, EmployeeJobRepository jobs,
            OrganizationLookup organization, Clock clock) {
        this.organization = organization;
        this.employees = employees;
        this.jobs = jobs;
        this.clock = clock;
    }

    @Override
    public Optional<UUID> reportingManager(UUID userId) {
        return job(userId)
                .map(EmployeeJob::getReportingManagerId)
                .flatMap(employees::findById)
                .map(Employee::getUserId);
    }

    @Override
    public Optional<UUID> departmentHead(UUID userId) {
        return job(userId).map(EmployeeJob::getDepartmentId).flatMap(organization::departmentHead)
                .flatMap(employees::findById).map(Employee::getUserId);
    }

    @Override
    public Optional<RoleLookup.Place> place(UUID userId) {
        return job(userId).map(j -> new RoleLookup.Place(j.getLocationId(), j.getLegalEntityId(), j.getDepartmentId()));
    }

    private Optional<EmployeeJob> job(UUID userId) {
        var today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        return employees.findByUserId(userId)
                .flatMap(e -> jobs.applying(List.of(e.getId()), today).stream().findFirst());
    }
}
