package ai.coyot.hr.employee.application;

import ai.coyot.hr.access.application.RoleService;
import ai.coyot.hr.audit.AuditLog;
import ai.coyot.hr.employee.domain.Employee;
import ai.coyot.hr.employee.domain.EmployeeJob;
import ai.coyot.hr.employee.infrastructure.EmployeeRepository;
import ai.coyot.hr.identity.application.UserDirectory;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * An employee's sign-in: invite, send the invitation again, link to an account that already exists (only after HR
 * confirms), remove access, and invite many people at once. Who may do what is the same as on Setup → Users and
 * access: inviting and removing need {@code members.manage}, roles need {@code roles.manage}; on top of that the
 * person must be inside the viewer's reach for employees.
 */
@Service
public class SignInAccess {

    /** At most this many people in one bulk invitation. */
    public static final int BULK_LIMIT = 200;

    @Schema(name = "SignInView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) SignInState state,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canManage,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canRoles,
            /** Where an invitation would go: the work email, else the personal email. Empty if neither exists. */
            String inviteEmail,
            /** The sign-in account of this person, once there is one. */
            String accountName,
            String accountEmail,
            /** The membership the roles belong to; empty unless the person can sign in. */
            UUID membershipId,
            /** Set when the invitation email already has an account that no employee uses (HR must confirm). */
            String existingAccountEmail,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<RoleService.Assignment> roles) {
    }

    /** SENT: invited. LINKED: tied to an account that already existed. RESTORED: access given back. CONFIRM_NEEDED: nothing done yet. */
    public enum Result { SENT, LINKED, RESTORED, CONFIRM_NEEDED }

    @Schema(name = "SignInOutcome")
    public record Outcome(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Result result,
            String accountEmail,
            /** Only given for an account that belongs to this company. */
            String accountName) {
    }

    public enum RowResult { SENT, SKIPPED, FAILED }

    @Schema(name = "BulkInviteRow")
    public record Row(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID employeeId,
            String employeeNumber,
            String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) RowResult result,
            /** Why it was skipped or failed, as a code the screen translates. */
            String reason) {
    }

    @Schema(name = "BulkInviteResult")
    public record BulkResult(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int sent,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int skipped,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int failed,
            /** True when more people matched the filters than the limit; only the first ones were handled. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean moreMatched,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Row> rows) {
    }

    private final EmployeeRepository employees;
    private final EmployeeAccess access;
    private final EmployeeService employeeService;
    private final SignInFilter filter;
    private final CompanyService companies;
    private final UserDirectory users;
    private final RoleService roles;
    private final AuditLog audit;
    private final TransactionTemplate transaction;
    private final Clock clock;

    SignInAccess(EmployeeRepository employees, EmployeeAccess access, EmployeeService employeeService,
            SignInFilter filter, CompanyService companies, UserDirectory users, RoleService roles, AuditLog audit,
            TransactionTemplate transaction, Clock clock) {
        this.employees = employees;
        this.access = access;
        this.employeeService = employeeService;
        this.filter = filter;
        this.companies = companies;
        this.users = users;
        this.roles = roles;
        this.audit = audit;
        this.transaction = transaction;
        this.clock = clock;
    }

    /** What the Access tab shows. For people who may invite or give roles, and who reach this employee. */
    public View get(UUID id) {
        var scope = TenantContext.current();
        if (scope.tenantId() == null) {
            throw new AccessDeniedException("No active company");
        }
        var canManage = scope.permissions().contains(Permission.MEMBERS_MANAGE);
        var canRoles = scope.permissions().contains(Permission.ROLES_MANAGE);
        if (!canManage && !canRoles) {
            throw new AccessDeniedException("Missing permission " + Permission.MEMBERS_MANAGE.code());
        }
        var employee = transaction.execute(tx -> access.viewable(id));
        var state = stateOf(employee);
        var inviteEmail = inviteEmail(employee);
        String accountName = null;
        String accountEmail = null;
        UUID membershipId = null;
        String existing = null;
        var held = List.<RoleService.Assignment>of();
        if (employee.getUserId() != null) {
            var account = users.byId(List.of(employee.getUserId())).get(employee.getUserId());
            if (account != null) {
                accountName = account.fullName();
                accountEmail = account.email();
            }
            membershipId = companies.activeMembershipIdOf(employee.getUserId()).orElse(null);
            if (membershipId != null) {
                held = roles.rolesOf(membershipId);
            }
        } else if (inviteEmail != null && canManage) {
            existing = users.findId(inviteEmail).map(userId -> users.byId(List.of(userId)).get(userId).email())
                    .orElse(null);
        }
        return new View(state, canManage, canRoles, inviteEmail, accountName, accountEmail, membershipId, existing,
                held);
    }

    /**
     * Invites this person to sign in (or gives access back, or links an existing account). If the invitation email
     * already belongs to an account, nothing is done until {@code confirmLink} is true.
     */
    public Outcome invite(UUID id, boolean confirmLink) {
        TenantContext.require(Permission.MEMBERS_MANAGE);
        var employee = transaction.execute(tx -> access.viewable(id));
        return invite(employee, confirmLink);
    }

    /** Sends the invitation again to someone who has not set a password yet. */
    public void resend(UUID id) {
        TenantContext.require(Permission.MEMBERS_MANAGE);
        var employee = transaction.execute(tx -> access.viewable(id));
        if (stateOf(employee) != SignInState.INVITED) {
            throw new EmployeeException("access.not-invited");
        }
        users.resendInvitation(employee.getUserId());
        record(employee.getId(), "Sign-in invitation sent again");
    }

    /** Takes sign-in access away. The employee record and its link to the account are kept. */
    public void remove(UUID id) {
        TenantContext.require(Permission.MEMBERS_MANAGE);
        var employee = transaction.execute(tx -> access.viewable(id));
        var state = stateOf(employee);
        if (state != SignInState.ACTIVE && state != SignInState.INVITED) {
            throw new EmployeeException("access.none");
        }
        var membership = companies.activeMembershipIdOf(employee.getUserId()).orElseThrow();
        companies.deactivate(membership);
        record(employee.getId(), "Sign-in access removed");
    }

    /**
     * Invites many people. Either {@code ids} (the ticked people) or the list filters choose them; at most
     * {@link #BULK_LIMIT}. People who already have an account, an invitation or no email are skipped, never linked.
     */
    public BulkResult bulkInvite(List<UUID> ids, String search, UUID department, UUID branch,
            EmployeeJob.Status status, SignInState signIn) {
        TenantContext.require(Permission.MEMBERS_MANAGE);
        TenantContext.require(Permission.EMPLOYEE_VIEW);
        var rows = new ArrayList<Row>();
        List<Employee> people;
        var more = false;
        if (ids != null && !ids.isEmpty()) {
            var wanted = ids.stream().distinct().toList();
            if (wanted.size() > BULK_LIMIT) {
                throw new EmployeeException("access.too-many");
            }
            Specification<Employee> spec = access.reachable(Permission.EMPLOYEE_VIEW)
                    .and((root, query, cb) -> root.get("id").in(wanted));
            var found = new HashMap<UUID, Employee>();
            transaction.execute(tx -> employees.findAll(spec)).forEach(e -> found.put(e.getId(), e));
            people = new ArrayList<>();
            for (var id : wanted) {
                var person = found.get(id);
                if (person == null) {
                    rows.add(new Row(id, null, null, RowResult.SKIPPED, "not-found"));
                } else {
                    people.add(person);
                }
            }
        } else {
            var found = employeeService.reachable(Permission.EMPLOYEE_VIEW, search, department, branch, status,
                    signIn, BULK_LIMIT + 1);
            more = found.size() > BULK_LIMIT;
            people = found.size() > BULK_LIMIT ? found.subList(0, BULK_LIMIT) : found;
        }
        var states = filter.states(people);
        for (var person : people) {
            rows.add(bulkOne(person, states.get(person.getId())));
        }
        return new BulkResult((int) rows.stream().filter(r -> r.result() == RowResult.SENT).count(),
                (int) rows.stream().filter(r -> r.result() == RowResult.SKIPPED).count(),
                (int) rows.stream().filter(r -> r.result() == RowResult.FAILED).count(), more, rows);
    }

    private Row bulkOne(Employee person, SignInState state) {
        String skipped = switch (state) {
            case ACTIVE -> "already-signed-in";
            case INVITED -> "already-invited";
            case REMOVED -> "access-removed";
            case NONE -> null;
        };
        if (skipped == null) {
            var email = inviteEmail(person);
            if (email == null) {
                skipped = "no-email";
            } else if (users.findId(email).isPresent()) {
                skipped = "email-has-account";
            }
        }
        if (skipped != null) {
            return new Row(person.getId(), person.getEmployeeNumber(), person.getName(), RowResult.SKIPPED, skipped);
        }
        try {
            invite(person, false);
            return new Row(person.getId(), person.getEmployeeNumber(), person.getName(), RowResult.SENT, null);
        } catch (EmployeeException e) {
            return new Row(person.getId(), person.getEmployeeNumber(), person.getName(), RowResult.FAILED, e.code());
        } catch (RuntimeException e) {
            return new Row(person.getId(), person.getEmployeeNumber(), person.getName(), RowResult.FAILED, "failed");
        }
    }

    private Outcome invite(Employee employee, boolean confirmLink) {
        switch (stateOf(employee)) {
            case INVITED, ACTIVE -> throw new EmployeeException("access.already");
            case REMOVED -> {
                return restore(employee);
            }
            case NONE -> {
                // Carries on below.
            }
        }
        var email = inviteEmail(employee);
        if (email == null) {
            throw new EmployeeException("employee.invite-needs-email");
        }
        var existing = users.findId(email);
        if (existing.isPresent()) {
            var owner = existing.get();
            // Only an account of this company may be named to the person asking.
            var name = companies.activeMembershipIdOf(owner).isPresent() ? users.byId(List.of(owner)).get(owner).fullName() : null;
            if (!confirmLink) {
                return new Outcome(Result.CONFIRM_NEEDED, email, name);
            }
            if (transaction.execute(tx -> employees.findByUserId(owner)).isPresent()) {
                throw new EmployeeException("employee.user-linked");
            }
        }
        var invited = companies.inviteMember(email, employee.getName());
        link(employee.getId(), invited.userId());
        if (existing.isPresent() && users.statuses(List.of(invited.userId())).get(invited.userId())
                == ai.coyot.hr.identity.domain.UserStatus.INVITED) {
            // The account was invited elsewhere and never accepted: it needs a fresh link.
            users.resendInvitation(invited.userId());
        }
        record(employee.getId(), existing.isPresent() ? "Linked to the existing sign-in " + email
                : "Sign-in invitation sent to " + email);
        return new Outcome(existing.isPresent() ? Result.LINKED : Result.SENT, email, null);
    }

    /** Access removed earlier: the same account (and employee record) is given access again, as a plain employee. */
    private Outcome restore(Employee employee) {
        var account = users.byId(List.of(employee.getUserId())).get(employee.getUserId());
        companies.inviteMember(account.email(), account.fullName());
        if (users.statuses(List.of(employee.getUserId())).get(employee.getUserId())
                == ai.coyot.hr.identity.domain.UserStatus.INVITED) {
            users.resendInvitation(employee.getUserId());
        }
        record(employee.getId(), "Sign-in access given back to " + account.email());
        return new Outcome(Result.RESTORED, account.email(), account.fullName());
    }

    private void link(UUID employeeId, UUID userId) {
        try {
            transaction.executeWithoutResult(tx -> {
                var employee = employees.findById(employeeId).orElseThrow();
                employee.setUserId(userId);
                employee.touch(TenantContext.current().userId(), clock.instant());
                employees.saveAndFlush(employee);
            });
        } catch (DataIntegrityViolationException e) {
            throw new EmployeeException("employee.user-linked");
        }
    }

    private SignInState stateOf(Employee employee) {
        if (employee.getUserId() == null) {
            return SignInState.NONE;
        }
        return filter.states(List.of(employee)).get(employee.getId());
    }

    private static String inviteEmail(Employee employee) {
        var work = EmployeeService.blankToNull(employee.getWorkEmail());
        return work != null ? work : EmployeeService.blankToNull(employee.getPersonalEmail());
    }

    private void record(UUID employeeId, String summary) {
        transaction.executeWithoutResult(tx -> audit.record("UPDATE", "Employee", employeeId, summary));
    }
}
