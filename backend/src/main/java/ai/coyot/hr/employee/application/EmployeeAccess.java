package ai.coyot.hr.employee.application;

import ai.coyot.hr.employee.domain.Employee;
import ai.coyot.hr.employee.infrastructure.EmployeeRepository;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Who may see and change which employee: the one rule the employee screens all share. */
@Component
class EmployeeAccess {

    /** {@code own}: this is the signed-in person's own record. {@code reveal}: may read ID and bank numbers. */
    record Rights(boolean own, boolean view, boolean reveal, boolean edit) {
    }

    private final EmployeeRepository employees;

    EmployeeAccess(EmployeeRepository employees) {
        this.employees = employees;
    }

    Rights rights(Employee employee) {
        var scope = TenantContext.current();
        if (scope.tenantId() == null) {
            throw new AccessDeniedException("No active company");
        }
        var own = employee != null && employee.getUserId() != null && employee.getUserId().equals(scope.userId());
        var permissions = scope.permissions();
        return new Rights(own,
                own || permissions.contains(Permission.EMPLOYEE_VIEW),
                own || permissions.contains(Permission.EMPLOYEE_VIEW_SENSITIVE),
                permissions.contains(Permission.EMPLOYEE_EDIT));
    }

    /** Another company's employee is simply not found; a person who may not see this one is refused. */
    Employee viewable(UUID id) {
        var employee = employees.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!rights(employee).view()) {
            throw new AccessDeniedException("Missing permission " + Permission.EMPLOYEE_VIEW.code());
        }
        return employee;
    }

    Employee editable(UUID id) {
        TenantContext.require(Permission.EMPLOYEE_EDIT);
        return employees.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
