package ai.coyot.hr.access.application;

import ai.coyot.hr.access.domain.BuiltinRole;
import ai.coyot.hr.access.domain.Grant;
import ai.coyot.hr.access.domain.MembershipRole;
import ai.coyot.hr.access.domain.Role;
import ai.coyot.hr.access.domain.RolePermission;
import ai.coyot.hr.access.domain.ScopeType;
import ai.coyot.hr.access.infrastructure.MembershipRoleRepository;
import ai.coyot.hr.access.infrastructure.RolePermissionRepository;
import ai.coyot.hr.access.infrastructure.RoleRepository;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.MemberAdded;
import ai.coyot.hr.tenancy.application.MemberRemoval;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.PermissionLookup;
import ai.coyot.hr.tenancy.application.TenantContext;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Works out what people may do, and protects the administrators. */
@Service
public class Permissions implements PermissionLookup {

    private final MembershipRoleRepository assignments;
    private final RoleRepository roles;
    private final RolePermissionRepository rolePermissions;
    private final CompanyService companies;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    Permissions(MembershipRoleRepository assignments, RoleRepository roles, RolePermissionRepository rolePermissions,
            CompanyService companies, JdbcTemplate jdbc, Clock clock) {
        this.assignments = assignments;
        this.roles = roles;
        this.rolePermissions = rolePermissions;
        this.companies = companies;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Granted grantedTo(UUID userId) {
        var held = companies.membershipIdOf(userId).map(assignments::findByMembershipId).orElse(List.of());
        var custom = held.stream().map(MembershipRole::getRoleId).filter(id -> id != null).toList();
        var activeRoles = roles.findAllById(custom).stream().filter(Role::isActive).map(Role::getId).toList();
        var customPermissions = rolePermissions.findByRoleIdIn(activeRoles).stream()
                .collect(Collectors.groupingBy(RolePermission::getRoleId));
        var grants = held.stream().map(a -> new Grant(a.getBuiltin() != null
                ? a.getBuiltin().permissions()
                : customPermissions.getOrDefault(a.getRoleId(), List.of()).stream()
                        .flatMap(p -> Permission.of(p.getPermission()).stream())
                        .filter(p -> p != Permission.ROLES_MANAGE)
                        .collect(Collectors.toSet()),
                a.getScopeType(), a.getScopeIds())).toList();
        return new Granted(Grant.combine(grants),
                held.stream().anyMatch(a -> a.getBuiltin() == BuiltinRole.COMPANY_ADMIN), Grant.limits(grants));
    }

    @EventListener
    void makeAdmin(MemberAdded event) {
        if (event.companyAdmin()) {
            assignments.save(new MembershipRole(event.membershipId(), BuiltinRole.COMPANY_ADMIN, null,
                    ScopeType.COMPANY, List.of(), event.by(), clock.instant()));
        }
    }

    @EventListener
    void protectAdmins(MemberRemoval event) {
        if (isAdmin(event.membershipId())) {
            if (!TenantContext.current().companyAdmin()) {
                throw new AccessDeniedException("Only a company admin can remove an administrator");
            }
            requireAnotherAdmin(event.membershipId());
        }
        // Roles go with the person, so bringing them back never restores old access.
        assignments.deleteAll(assignments.findByMembershipId(event.membershipId()));
    }

    boolean isAdmin(UUID membershipId) {
        return assignments.findByMembershipId(membershipId).stream()
                .anyMatch(a -> a.getBuiltin() == BuiltinRole.COMPANY_ADMIN);
    }

    /** Call inside a transaction. The lock stops two admins removing each other at once. */
    void requireAnotherAdmin(UUID leaving) {
        jdbc.queryForList("select pg_advisory_xact_lock(hashtext(?))", "admins:" + TenantContext.current().tenantId());
        var others = assignments.findByBuiltin(BuiltinRole.COMPANY_ADMIN).stream()
                .map(MembershipRole::getMembershipId).filter(id -> !id.equals(leaving)).toList();
        if (companies.activeAmong(others).isEmpty()) {
            throw new AccessException("admin.last");
        }
    }
}
