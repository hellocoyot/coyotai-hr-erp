package ai.coyot.hr.employee.application;

import ai.coyot.hr.employee.domain.Employee;
import ai.coyot.hr.employee.infrastructure.EmployeeJobRepository;
import ai.coyot.hr.employee.infrastructure.EmployeeRepository;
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
 * Tells the approval engine who a person reports to, from their job today ("Reports to" on the employee's job). A
 * department head is not recorded anywhere yet, so that step falls back to the Company admins, as the engine says.
 */
@Component
@Transactional(readOnly = true)
class EmployeeOrgChart implements OrgChart {

    private final EmployeeRepository employees;
    private final EmployeeJobRepository jobs;
    private final Clock clock;

    EmployeeOrgChart(EmployeeRepository employees, EmployeeJobRepository jobs, Clock clock) {
        this.employees = employees;
        this.jobs = jobs;
        this.clock = clock;
    }

    @Override
    public Optional<UUID> reportingManager(UUID userId) {
        var today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        return employees.findByUserId(userId)
                .flatMap(e -> jobs.applying(List.of(e.getId()), today).stream().findFirst())
                .map(j -> j.getReportingManagerId())
                .flatMap(employees::findById)
                .map(Employee::getUserId);
    }

    @Override
    public Optional<UUID> departmentHead(UUID userId) {
        return Optional.empty();
    }
}
