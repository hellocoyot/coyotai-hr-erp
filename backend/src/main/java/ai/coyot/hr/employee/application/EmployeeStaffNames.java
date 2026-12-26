package ai.coyot.hr.employee.application;

import ai.coyot.hr.employee.domain.Employee;
import ai.coyot.hr.employee.domain.EmployeeJob;
import ai.coyot.hr.employee.infrastructure.EmployeeJobRepository;
import ai.coyot.hr.employee.infrastructure.EmployeeRepository;
import ai.coyot.hr.organization.application.StaffNames;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Gives the company structure the names of people, for the head of a department. */
@Component
@Transactional(readOnly = true)
class EmployeeStaffNames implements StaffNames {

    private final EmployeeRepository employees;
    private final EmployeeJobRepository jobs;
    private final Clock clock;

    EmployeeStaffNames(EmployeeRepository employees, EmployeeJobRepository jobs, Clock clock) {
        this.employees = employees;
        this.jobs = jobs;
        this.clock = clock;
    }

    @Override
    public Map<UUID, String> names(Collection<UUID> employeeIds) {
        return employeeIds.isEmpty() ? Map.of()
                : employees.findAllById(employeeIds).stream().collect(Collectors.toMap(Employee::getId, Employee::getName));
    }

    @Override
    public boolean works(UUID employeeId) {
        var today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        return employees.existsById(employeeId) && jobs.applying(List.of(employeeId), today).stream()
                .anyMatch(j -> j.getEmploymentStatus() != EmployeeJob.Status.EXITED);
    }
}
