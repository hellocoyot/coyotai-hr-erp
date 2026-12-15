package com.company.hrerp.identity.authorization;

import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import com.company.hrerp.shared.audit.AuditService;
import com.company.hrerp.shared.exception.ApiException;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * "Users and roles" screen: list the people of a company with their roles, and replace the roles of one person.
 * Rules: only access.manage holders change roles; a caller may only add or remove a role whose permissions
 * they all hold themselves; only active roles can be given to active people; and a change may never leave the
 * company without an active user who can manage access.
 */
@Service
public class MemberRoleService {
    public record Member(UUID id, String name, String status, String accessScope, List<RoleRef> roles) {}
    public record RoleRef(UUID id, String code, String name, String status) {}
    public record Input(@NotNull @Size(max = 50) List<@NotNull UUID> roleIds) {}

    private final JdbcTemplate jdbc;
    private final TenantTransactions tenants;
    private final AccessService access;
    private final AuditService audit;
    public MemberRoleService(JdbcTemplate jdbc, TenantTransactions tenants, AccessService access, AuditService audit) {
        this.jdbc = jdbc; this.tenants = tenants; this.access = access; this.audit = audit;
    }

    public List<Member> list(UUID tenant) {
        return tenants.inTenant(tenant, actor -> {
            access.require(tenant, "access.view");
            return load(tenant, null);
        });
    }

    public Member assign(UUID tenant, UUID membership, Input input) {
        return tenants.inTenant(tenant, actor -> {
            access.require(tenant, "access.manage");
            // Same lock as role edits, so the last-administrator check cannot race with either.
            jdbc.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?,0))", Object.class, "roles:" + tenant);
            Member member = load(tenant, membership).stream().findFirst().orElseThrow(() ->
                    new ApiException(HttpStatus.NOT_FOUND, "MEMBER_NOT_FOUND", "This person is not available."));
            Set<UUID> requested = new LinkedHashSet<>(input.roleIds());
            Set<UUID> current = new HashSet<>();
            member.roles().forEach(r -> current.add(r.id()));
            Map<UUID, RoleRef> known = new HashMap<>();
            jdbc.query("SELECT id,code,name,status FROM roles WHERE tenant_id=?",
                    r -> { known.put(r.getObject(1, UUID.class), new RoleRef(r.getObject(1, UUID.class),
                            r.getString(2), r.getString(3), r.getString(4))); }, tenant);
            if (!known.keySet().containsAll(requested))
                throw new ApiException(HttpStatus.BAD_REQUEST, "ROLE_NOT_FOUND", "Choose roles from the list.");
            Set<UUID> added = new LinkedHashSet<>(requested); added.removeAll(current);
            Set<UUID> removed = new LinkedHashSet<>(current); removed.removeAll(requested);
            if (added.isEmpty() && removed.isEmpty()) return member;
            if (!added.isEmpty() && !"ACTIVE".equals(member.status()))
                throw new ApiException(HttpStatus.CONFLICT, "MEMBER_INACTIVE", "Roles can only be given to active people.");
            for (UUID id : added) {
                if (!"ACTIVE".equals(known.get(id).status()))
                    throw new ApiException(HttpStatus.CONFLICT, "ROLE_INACTIVE", "Only active roles can be given to people.");
            }
            // Nobody can hand out or take away a role that carries rights they do not hold themselves.
            Set<String> own = access.permissions(tenant);
            Set<UUID> touched = new HashSet<>(added); touched.addAll(removed);
            for (UUID id : touched) {
                List<String> rights = jdbc.queryForList(
                        "SELECT permission_code FROM role_permissions WHERE tenant_id=? AND role_id=?", String.class, tenant, id);
                if (!own.containsAll(rights)) throw new ApiException(HttpStatus.FORBIDDEN, "ROLE_PERMISSION_NOT_HELD",
                        "You can only give or remove roles whose permissions you hold yourself.");
            }
            for (UUID id : removed) jdbc.update(
                    "DELETE FROM user_role_assignments WHERE tenant_id=? AND membership_id=? AND role_id=?", tenant, membership, id);
            for (UUID id : added) jdbc.update(
                    "INSERT INTO user_role_assignments(tenant_id,membership_id,role_id) VALUES(?,?,?)", tenant, membership, id);
            Integer managers = jdbc.queryForObject("SELECT active_access_manager_count(?)", Integer.class, tenant);
            if (managers == null || managers < 1) throw new ApiException(HttpStatus.CONFLICT, "ROLE_LOCKOUT",
                    "At least one active user must keep the right to manage access.");
            audit.record(actor, "member.roles.updated", membership);
            return load(tenant, membership).get(0);
        });
    }

    /**
     * Checks roles about to be given to a brand-new person (used when a login is created from the employee page):
     * at least one role, all in this company, all active, and every permission in them held by the caller.
     * Must be called inside a tenant transaction.
     */
    public List<RoleRef> grantableRoles(UUID tenant, Collection<UUID> roleIds) {
        Set<UUID> requested = new LinkedHashSet<>(roleIds);
        if (requested.isEmpty()) throw new ApiException(HttpStatus.BAD_REQUEST, "ROLE_REQUIRED", "Choose at least one role.");
        Map<UUID, RoleRef> known = new HashMap<>();
        jdbc.query("SELECT id,code,name,status FROM roles WHERE tenant_id=?",
                r -> { known.put(r.getObject(1, UUID.class), new RoleRef(r.getObject(1, UUID.class),
                        r.getString(2), r.getString(3), r.getString(4))); }, tenant);
        if (!known.keySet().containsAll(requested))
            throw new ApiException(HttpStatus.BAD_REQUEST, "ROLE_NOT_FOUND", "Choose roles from the list.");
        Set<String> own = access.permissions(tenant);
        List<RoleRef> chosen = new ArrayList<>();
        for (UUID id : requested) {
            RoleRef role = known.get(id);
            if (!"ACTIVE".equals(role.status()))
                throw new ApiException(HttpStatus.CONFLICT, "ROLE_INACTIVE", "Only active roles can be given to people.");
            List<String> rights = jdbc.queryForList(
                    "SELECT permission_code FROM role_permissions WHERE tenant_id=? AND role_id=?", String.class, tenant, id);
            if (!own.containsAll(rights)) throw new ApiException(HttpStatus.FORBIDDEN, "ROLE_PERMISSION_NOT_HELD",
                    "You can only give roles whose permissions you hold yourself.");
            chosen.add(role);
        }
        return chosen;
    }

    private List<Member> load(UUID tenant, UUID only) {
        Map<UUID, List<RoleRef>> roles = new HashMap<>();
        jdbc.query("SELECT a.membership_id,r.id,r.code,r.name,r.status FROM user_role_assignments a "
                + "JOIN roles r ON r.tenant_id=a.tenant_id AND r.id=a.role_id WHERE a.tenant_id=? ORDER BY r.name,r.id",
                r -> { roles.computeIfAbsent(r.getObject(1, UUID.class), k -> new ArrayList<>()).add(new RoleRef(
                        r.getObject(2, UUID.class), r.getString(3), r.getString(4), r.getString(5))); }, tenant);
        return jdbc.query("SELECT membership_id,display_name,status,access_scope FROM access_member_directory(?)", (r, n) -> {
            UUID id = r.getObject(1, UUID.class);
            return new Member(id, r.getString(2), r.getString(3), r.getString(4), roles.getOrDefault(id, List.of()));
        }, tenant).stream().filter(m -> only == null || m.id().equals(only)).toList();
    }
}
