package ai.coyot.hr.access.application;

import ai.coyot.hr.access.domain.BuiltinRole;
import ai.coyot.hr.access.domain.MembershipRole;
import ai.coyot.hr.access.domain.Role;
import ai.coyot.hr.access.domain.RolePermission;
import ai.coyot.hr.access.domain.ScopeType;
import ai.coyot.hr.access.infrastructure.MembershipRoleRepository;
import ai.coyot.hr.access.infrastructure.RolePermissionRepository;
import ai.coyot.hr.access.infrastructure.RoleRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** A company's own roles, and who holds which role. Company admins only. */
@Service
public class RoleService {

    @Schema(name = "RoleView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean active,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> permissions) {
    }

    public record Assignment(
            BuiltinRole builtin,
            UUID roleId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ScopeType scopeType,
            List<UUID> scopeIds) {
    }

    public record Person(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String email,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String fullName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String status,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Assignment> roles) {
    }

    public record People(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Person> items,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long total) {
    }

    private final RoleRepository roles;
    private final RolePermissionRepository rolePermissions;
    private final MembershipRoleRepository assignments;
    private final CompanyService companies;
    private final OrganizationLookup organization;
    private final Permissions permissions;
    private final TransactionTemplate transaction;
    private final Clock clock;

    RoleService(RoleRepository roles, RolePermissionRepository rolePermissions, MembershipRoleRepository assignments,
            CompanyService companies, OrganizationLookup organization, Permissions permissions,
            TransactionTemplate transaction, Clock clock) {
        this.roles = roles;
        this.rolePermissions = rolePermissions;
        this.assignments = assignments;
        this.companies = companies;
        this.organization = organization;
        this.permissions = permissions;
        this.transaction = transaction;
        this.clock = clock;
    }

    public List<View> roles() {
        TenantContext.require(Permission.MEMBERS_VIEW);
        return transaction.execute(tx -> {
            var found = roles.findAll(Sort.by(Sort.Order.asc("name").ignoreCase()));
            var granted = rolePermissions.findByRoleIdIn(found.stream().map(Role::getId).toList()).stream()
                    .collect(Collectors.groupingBy(RolePermission::getRoleId,
                            Collectors.mapping(RolePermission::getPermission, Collectors.toList())));
            return found.stream().map(r -> new View(r.getId(), r.getVersion(), r.isActive(), r.getName(),
                    granted.getOrDefault(r.getId(), List.of()).stream().sorted().toList())).toList();
        });
    }

    public UUID save(UUID id, Long version, String name, List<String> wanted) {
        var scope = TenantContext.require(Permission.ROLES_MANAGE);
        for (var code : wanted) {
            if (Permission.of(code).filter(p -> p != Permission.ROLES_MANAGE).isEmpty()) {
                throw new AccessException("permission.invalid");
            }
        }
        try {
            return transaction.execute(tx -> {
                var role = id == null ? new Role() : find(id);
                if (id != null && !role.getVersion().equals(version)) {
                    throw new AccessException("record.changed");
                }
                role.change(name, scope.userId(), clock.instant());
                var saved = roles.saveAndFlush(role);
                rolePermissions.deleteAll(rolePermissions.findByRoleId(saved.getId()));
                rolePermissions.flush();
                wanted.stream().distinct()
                        .forEach(code -> rolePermissions.save(new RolePermission(saved.getId(), code)));
                return saved.getId();
            });
        } catch (DataIntegrityViolationException e) {
            throw new AccessException("name.taken");
        }
    }

    public void setActive(UUID id, boolean active) {
        var scope = TenantContext.require(Permission.ROLES_MANAGE);
        transaction.executeWithoutResult(tx -> find(id).setActive(active, scope.userId(), clock.instant()));
    }

    public People people(int page, int size) {
        var members = companies.members(page, size);
        return transaction.execute(tx -> {
            var held = assignments
                    .findByMembershipIdIn(members.items().stream().map(CompanyService.Member::id).toList()).stream()
                    .collect(Collectors.groupingBy(MembershipRole::getMembershipId));
            return new People(members.items().stream().map(m -> new Person(m.id(), m.email(), m.fullName(),
                    m.status(), held.getOrDefault(m.id(), List.of()).stream()
                            .map(a -> new Assignment(a.getBuiltin(), a.getRoleId(), a.getScopeType(), a.getScopeIds()))
                            .toList()))
                    .toList(), members.total());
        });
    }

    /** The roles one member holds. For a caller that has already checked the person may manage this member. */
    public List<Assignment> rolesOf(UUID membershipId) {
        var scope = TenantContext.current();
        if (!scope.permissions().contains(Permission.MEMBERS_MANAGE) && !scope.permissions().contains(Permission.ROLES_MANAGE)) {
            throw new org.springframework.security.access.AccessDeniedException("Missing permission " + Permission.ROLES_MANAGE.code());
        }
        return transaction.execute(tx -> assignments.findByMembershipId(membershipId).stream()
                .map(a -> new Assignment(a.getBuiltin(), a.getRoleId(), a.getScopeType(), a.getScopeIds())).toList());
    }

    /** Replaces all the roles of one member. */
    public void assign(UUID membershipId, List<Assignment> wanted) {
        var scope = TenantContext.require(Permission.ROLES_MANAGE);
        transaction.executeWithoutResult(tx -> {
            if (!companies.isMember(membershipId)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            var keepsAdmin = wanted.stream().anyMatch(a -> a.builtin() == BuiltinRole.COMPANY_ADMIN);
            if (permissions.isAdmin(membershipId) && !keepsAdmin) {
                permissions.requireAnotherAdmin(membershipId);
            }
            var rows = wanted.stream().map(a -> row(membershipId, a, scope.userId())).toList();
            if (rows.stream().map(r -> r.getBuiltin() + ":" + r.getRoleId()).distinct().count() != rows.size()) {
                throw new AccessException("assignment.invalid");
            }
            assignments.deleteAll(assignments.findByMembershipId(membershipId));
            assignments.flush();
            assignments.saveAll(rows);
        });
    }

    private MembershipRole row(UUID membershipId, Assignment a, UUID by) {
        var ids = a.scopeIds() == null ? List.<UUID>of() : a.scopeIds().stream().distinct().toList();
        boolean valid = (a.builtin() == null) != (a.roleId() == null)
                && (a.scopeType() == ScopeType.COMPANY) == ids.isEmpty()
                && (a.builtin() != BuiltinRole.COMPANY_ADMIN || a.scopeType() == ScopeType.COMPANY)
                // Another company's role or branch is simply not found.
                && (a.roleId() == null || roles.findById(a.roleId()).isPresent())
                && switch (a.scopeType()) {
                    case COMPANY -> true;
                    case BRANCHES -> organization.hasAllBranches(ids);
                    case LEGAL_ENTITIES -> organization.hasAllLegalEntities(ids);
                    case DEPARTMENTS -> organization.hasAllDepartments(ids);
                };
        if (!valid) {
            throw new AccessException("assignment.invalid");
        }
        return new MembershipRole(membershipId, a.builtin(), a.roleId(), a.scopeType(), ids, by, clock.instant());
    }

    private Role find(UUID id) {
        return roles.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
