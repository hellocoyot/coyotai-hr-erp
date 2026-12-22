package ai.coyot.hr.employee.application;

import ai.coyot.hr.audit.AuditLog;
import ai.coyot.hr.employee.domain.Employee;
import ai.coyot.hr.employee.domain.EmployeeJob;
import ai.coyot.hr.employee.infrastructure.EmployeeJobRepository;
import ai.coyot.hr.employee.infrastructure.EmployeeRepository;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.Reach;
import ai.coyot.hr.tenancy.application.TenantContext;
import jakarta.persistence.criteria.Predicate;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Who may see and change which employee: the one rule the employee screens all share. A role limited to a branch,
 * legal entity or department only reaches people whose <em>current job</em> is there; a person without a job yet is
 * reached by company-wide roles only.
 */
@Component
class EmployeeAccess {

    /** {@code own}: this is the signed-in person's own record. {@code reveal}: may read ID, bank and pay values. */
    record Rights(boolean own, boolean view, boolean reveal, boolean edit, boolean history, boolean records) {
    }

    private final EmployeeRepository employees;
    private final EmployeeJobRepository jobs;
    private final Clock clock;
    private final AuditLog audit;

    EmployeeAccess(EmployeeRepository employees, EmployeeJobRepository jobs, Clock clock, AuditLog audit) {
        this.employees = employees;
        this.jobs = jobs;
        this.clock = clock;
        this.audit = audit;
    }

    LocalDate today() {
        return LocalDate.now(clock);
    }

    Rights rights(Employee employee) {
        var scope = TenantContext.current();
        if (scope.tenantId() == null) {
            throw new AccessDeniedException("No active company");
        }
        var own = employee != null && employee.getUserId() != null && employee.getUserId().equals(scope.userId());
        var job = employee == null ? Optional.<EmployeeJob>empty() : currentJob(employee.getId());
        return new Rights(own,
                own || reaches(Permission.EMPLOYEE_VIEW, employee, job),
                own || reaches(Permission.EMPLOYEE_VIEW_SENSITIVE, employee, job),
                !ownBlocked(own) && reaches(Permission.EMPLOYEE_EDIT, employee, job),
                own || reaches(Permission.EMPLOYEE_HISTORY_VIEW, employee, job),
                !ownBlocked(own) && reaches(Permission.EMPLOYEE_RECORDS_MANAGE, employee, job));
    }

    /**
     * The own-record rule: on their own record everyone except a Company admin acts as an ordinary employee, so an HR
     * permission (change details, job, pay, ID numbers, bank, records, documents, punches, shifts) does not apply to it.
     */
    private static boolean ownBlocked(boolean own) {
        return own && !TenantContext.current().companyAdmin();
    }

    /** Whether the own-record rule stops the signed-in person from using an HR permission on this employee. */
    boolean ownBlocked(Employee employee) {
        return ownBlocked(isOwn(employee));
    }

    /**
     * Refuses with the own-record message when the signed-in person holds {@code permission} over this employee only
     * because it is their own record. A Company admin passes (the change is then marked with {@link #noteOwnChange}).
     */
    void requireNotOwn(Permission permission, Employee employee) {
        if (isOwn(employee) && !TenantContext.current().companyAdmin() && reaches(permission, employee)) {
            throw new OwnRecordException();
        }
    }

    /** A Company admin changing their own record is allowed, but the audit log says so in plain words. */
    void noteOwnChange(Employee employee) {
        if (isOwn(employee) && TenantContext.current().companyAdmin()) {
            audit.record("UPDATE", "Employee", employee.getId(),
                    "Changed own record (as Company admin): " + employee.getName());
        }
    }

    /** Whether the signed-in person holds {@code permission} over this employee (their own record counts only for views). */
    boolean reaches(Permission permission, Employee employee) {
        return reaches(permission, employee, currentJob(employee.getId()));
    }

    /** Whether the signed-in person is this employee. */
    boolean isOwn(Employee employee) {
        var scope = TenantContext.current();
        return employee.getUserId() != null && employee.getUserId().equals(scope.userId());
    }

    Optional<EmployeeJob> currentJob(UUID employeeId) {
        return jobs.applying(List.of(employeeId), today()).stream().findFirst();
    }

    private boolean reaches(Permission permission, Employee employee, Optional<EmployeeJob> job) {
        var scope = TenantContext.current();
        if (!scope.permissions().contains(permission)) {
            return false;
        }
        var limit = scope.limit(permission);
        if (limit.isEmpty() || employee == null) {
            return limit.isEmpty();
        }
        return job.map(j -> limit.get().covers(j.getLocationId(), j.getLegalEntityId(), j.getDepartmentId()))
                .orElse(false);
    }

    /** The people the signed-in person's {@code permission} reaches, for lists. */
    Specification<Employee> reachable(Permission permission) {
        var limit = TenantContext.current().limit(permission);
        var day = today();
        return (root, query, cb) -> {
            if (limit.isEmpty()) {
                return cb.conjunction();
            }
            return cb.exists(currentJobIn(root.get("id"), query, cb, day, limit.get()));
        };
    }

    private static jakarta.persistence.criteria.Subquery<Integer> currentJobIn(
            jakarta.persistence.criteria.Expression<UUID> employeeId, jakarta.persistence.criteria.CriteriaQuery<?> query,
            jakarta.persistence.criteria.CriteriaBuilder cb, LocalDate day, Reach reach) {
        var sub = query.subquery(Integer.class);
        var job = sub.from(EmployeeJob.class);
        var any = new ArrayList<Predicate>();
        if (!reach.branches().isEmpty()) {
            any.add(job.get("locationId").in(reach.branches()));
        }
        if (!reach.legalEntities().isEmpty()) {
            any.add(job.get("legalEntityId").in(reach.legalEntities()));
        }
        if (!reach.departments().isEmpty()) {
            any.add(job.get("departmentId").in(reach.departments()));
        }
        sub.select(cb.literal(1)).where(cb.equal(job.get("employeeId"), employeeId),
                cb.lessThanOrEqualTo(job.<LocalDate>get("validFrom"), day),
                cb.or(cb.isNull(job.get("validTo")), cb.greaterThanOrEqualTo(job.<LocalDate>get("validTo"), day)),
                any.isEmpty() ? cb.disjunction() : cb.or(any.toArray(Predicate[]::new)));
        return sub;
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
        var employee = employees.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        requireNotOwn(Permission.EMPLOYEE_EDIT, employee);
        noteOwnChange(employee);
        if (!rights(employee).edit()) {
            throw new AccessDeniedException("Missing permission " + Permission.EMPLOYEE_EDIT.code());
        }
        return employee;
    }

    /** The history is for people with the history permission who reach this person, and for the person themself. */
    Employee historyViewable(UUID id) {
        var employee = employees.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!rights(employee).history()) {
            throw new AccessDeniedException("Missing permission " + Permission.EMPLOYEE_HISTORY_VIEW.code());
        }
        return employee;
    }

    Employee recordsManageable(UUID id) {
        var employee = employees.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        requireNotOwn(Permission.EMPLOYEE_RECORDS_MANAGE, employee);
        noteOwnChange(employee);
        if (!rights(employee).records()) {
            throw new AccessDeniedException("Missing permission " + Permission.EMPLOYEE_RECORDS_MANAGE.code());
        }
        return employee;
    }

    /** "Name (number)" for these people. */
    java.util.Map<UUID, String> names(java.util.Collection<UUID> ids) {
        var out = new java.util.HashMap<UUID, String>();
        employees.findAllById(ids).forEach(e -> out.put(e.getId(), e.getName() + " (" + e.getEmployeeNumber() + ")"));
        return out;
    }
}
