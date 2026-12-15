package com.company.hrerp.employee;

import com.company.hrerp.identity.authorization.AccessService;
import com.company.hrerp.identity.authorization.MemberRoleService;
import com.company.hrerp.identity.provisioning.LoginProvider;
import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import com.company.hrerp.shared.audit.AuditService;
import com.company.hrerp.shared.exception.ApiException;
import jakarta.validation.constraints.*;
import java.security.SecureRandom;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Gives a published employee a sign-in: creates the login in the sign-in system with a one-time temporary
 * password, places it in the company, gives it the chosen roles and links it to the employee.
 *
 * The three steps cannot share one transaction (the sign-in system is outside the database), so the order is:
 * validate everything, create the login, then write the database rows in ONE transaction. If that transaction
 * fails the login is removed again. The temporary password is returned once and is never stored or logged.
 */
@Service
public class EmployeeLoginService {
    private static final Logger log = LoggerFactory.getLogger(EmployeeLoginService.class);
    private static final String LETTERS_UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ", LETTERS_LOWER = "abcdefghijkmnopqrstuvwxyz", DIGITS = "23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    public record Input(@NotBlank @Email @Size(max = 254) String email,
            @NotNull @Size(min = 1, max = 20) List<@NotNull UUID> roleIds,
            @NotBlank @Pattern(regexp = "OWN|TENANT") String accessScope) {}
    public record Result(UUID membershipId, String displayName, String loginName, String temporaryPassword, String accessScope) {}
    private record Prepared(String displayName, String firstName, String lastName) {}

    private final TenantTransactions tenants;
    private final EmployeeRepository employees;
    private final AccessService access;
    private final MemberRoleService roles;
    private final LoginProvider provider;
    private final JdbcTemplate jdbc;
    private final AuditService audit;

    public EmployeeLoginService(TenantTransactions tenants, EmployeeRepository employees, AccessService access,
            MemberRoleService roles, LoginProvider provider, JdbcTemplate jdbc, AuditService audit) {
        this.tenants = tenants; this.employees = employees; this.access = access; this.roles = roles;
        this.provider = provider; this.jdbc = jdbc; this.audit = audit;
    }

    public Result provision(UUID tenant, UUID employee, Input input) {
        String username = input.email().trim().toLowerCase(Locale.ROOT);
        Prepared prepared = tenants.inScopedTenant(tenant, actor -> validate(tenant, actor, employee, input));
        if (!provider.enabled()) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "LOGIN_PROVIDER_NOT_CONFIGURED",
                "Creating logins is not set up on this server yet. Ask the system administrator.");

        String password = temporaryPassword();
        String subject;
        try {
            subject = provider.create(new LoginProvider.NewLogin(username, prepared.firstName(), prepared.lastName(), password));
        } catch (LoginProvider.LoginExistsException e) {
            throw new ApiException(HttpStatus.CONFLICT, "LOGIN_EXISTS",
                    "A login with this email already exists. Use another email, or link that existing user.");
        } catch (LoginProvider.ProviderException e) {
            log.error("Login provider refused creation: {}", e.getMessage());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "LOGIN_PROVIDER_ERROR",
                    "The sign-in system could not create the login. Nothing was changed. Try again later.");
        }
        try {
            return tenants.inScopedTenant(tenant, actor -> {
                // Everything is checked again: the company may have changed while the login was being created.
                validate(tenant, actor, employee, input);
                employees.lockTenant(tenant);
                if (hasActiveLink(tenant, employee)) throw new ApiException(HttpStatus.CONFLICT, "EMPLOYEE_HAS_LOGIN",
                        "This employee already has a linked login.");
                UUID membership = jdbc.queryForObject("SELECT provision_member_login(?,?,?,?)", UUID.class,
                        tenant, subject, prepared.displayName(), input.accessScope());
                for (UUID role : new LinkedHashSet<>(input.roleIds())) jdbc.update(
                        "INSERT INTO user_role_assignments(tenant_id,membership_id,role_id) VALUES(?,?,?)", tenant, membership, role);
                jdbc.update("INSERT INTO employee_user_links(id,tenant_id,employee_id,membership_id,status) VALUES(?,?,?,?,'ACTIVE')",
                        UUID.randomUUID(), tenant, employee, membership);
                audit.record(actor, "employee.login.created", employee);
                return new Result(membership, prepared.displayName(), username, password, input.accessScope());
            });
        } catch (RuntimeException failure) {
            undo(subject);
            if (failure instanceof DataIntegrityViolationException) throw new ApiException(HttpStatus.CONFLICT, "LOGIN_CONFLICT",
                    "This login could not be added to the company. Nothing was changed. Try again.");
            throw failure;
        }
    }

    private Prepared validate(UUID tenant, com.company.hrerp.platform.tenant.TenantMembershipRepository.Membership actor,
            UUID employee, Input input) {
        access.require(tenant, "employee.account.manage");
        access.require(tenant, "access.manage");
        var e = employees.find(actor, employee).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                "EMPLOYEE_NOT_FOUND", "Employee not found in your authorized scope."));
        if (e.recordStatus().equals("DRAFT")) throw new ApiException(HttpStatus.BAD_REQUEST, "DRAFT_ACCOUNT_LINK",
                "Publish the employee record before giving login access.");
        if (hasActiveLink(tenant, employee)) throw new ApiException(HttpStatus.CONFLICT, "EMPLOYEE_HAS_LOGIN",
                "This employee already has a linked login.");
        if (input.accessScope().equals("TENANT") && !actor.accessScope().equals("TENANT"))
            throw new ApiException(HttpStatus.FORBIDDEN, "SCOPE_NOT_HELD",
                    "You can only give whole-company access if you have it yourself.");
        roles.grantableRoles(tenant, input.roleIds());
        return new Prepared(e.displayName(), e.firstName(), e.lastName());
    }

    private boolean hasActiveLink(UUID tenant, UUID employee) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM employee_user_links WHERE tenant_id=? AND employee_id=? AND status='ACTIVE')",
                Boolean.class, tenant, employee));
    }

    /** Undoes the login after a database failure. A login left behind has no company or roles, so it can reach nothing. */
    private void undo(String subject) {
        try { provider.delete(subject); }
        catch (RuntimeException e) { log.error("Could not remove login {} after a failed provisioning: {}", subject, e.getMessage()); }
    }

    /** Four groups of four characters, always with an upper-case letter, a lower-case letter and a digit. */
    static String temporaryPassword() {
        String all = LETTERS_UPPER + LETTERS_LOWER + DIGITS;
        while (true) {
            var chars = new StringBuilder();
            for (int i = 0; i < 16; i++) chars.append(all.charAt(RANDOM.nextInt(all.length())));
            String s = chars.toString();
            if (s.chars().anyMatch(Character::isUpperCase) && s.chars().anyMatch(Character::isLowerCase) && s.chars().anyMatch(Character::isDigit))
                return s.substring(0, 4) + "-" + s.substring(4, 8) + "-" + s.substring(8, 12) + "-" + s.substring(12);
        }
    }
}
