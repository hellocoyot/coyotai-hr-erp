package com.company.hrerp.identity.authorization;

import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import com.company.hrerp.shared.audit.AuditService;
import com.company.hrerp.shared.exception.ApiException;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Role screens: list, create and edit roles and choose their permissions.
 * Rules enforced here (the database additionally requires access.manage on every write):
 * a caller may only add permissions they hold themselves, the built-in HR_ADMIN role is read-only,
 * and a change may never leave the company without an active user who can manage access.
 */
@Service
public class RoleService {
    static final String PROTECTED_ROLE = "HR_ADMIN";
    public record Input(@NotBlank @Pattern(regexp = "[A-Z0-9][A-Z0-9_-]{1,39}") String code,
            @NotBlank @Size(max = 100) String name, @Size(max = 500) String description,
            @Pattern(regexp = "ACTIVE|INACTIVE") String status, @PositiveOrZero Long version,
            @NotNull @Size(max = 500) List<@NotBlank @Size(max = 100) String> permissions) {}
    public record Role(UUID id, String code, String name, String description, String status, long version,
            boolean system, int holders, List<String> permissions) {}
    public record Permission(String code, String module) {}

    private final JdbcTemplate jdbc;
    private final TenantTransactions tenants;
    private final AccessService access;
    private final AuditService audit;
    public RoleService(JdbcTemplate jdbc, TenantTransactions tenants, AccessService access, AuditService audit) {
        this.jdbc = jdbc; this.tenants = tenants; this.access = access; this.audit = audit;
    }

    public List<Permission> catalog(UUID tenant) {
        return tenants.inTenant(tenant, actor -> {
            access.require(tenant, "access.view");
            return jdbc.query("SELECT code,module FROM permissions ORDER BY module,code",
                    (r, n) -> new Permission(r.getString(1), r.getString(2)));
        });
    }

    public List<Role> list(UUID tenant) {
        return tenants.inTenant(tenant, actor -> {
            access.require(tenant, "access.view");
            return load(tenant, null);
        });
    }

    public Role save(UUID tenant, UUID id, Input input) {
        return tenants.inTenant(tenant, actor -> {
            access.require(tenant, "access.manage");
            // One role change at a time per company keeps the last-administrator check race-free.
            jdbc.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?,0))", Object.class, "roles:" + tenant);
            Set<String> requested = new LinkedHashSet<>(input.permissions());
            Set<String> catalog = new HashSet<>(jdbc.queryForList("SELECT code FROM permissions", String.class));
            if (!catalog.containsAll(requested)) throw invalid("ROLE_UNKNOWN_PERMISSION", "Choose permissions from the list.");
            String status = input.status() == null ? "ACTIVE" : input.status();
            Set<String> existing = Set.of();
            UUID target;
            if (id == null) {
                if (PROTECTED_ROLE.equals(input.code())) throw invalid("ROLE_CODE_RESERVED", "This role code is reserved.");
                target = UUID.randomUUID();
            } else {
                target = id;
                List<Map<String, Object>> rows = jdbc.queryForList(
                        "SELECT code FROM roles WHERE tenant_id=? AND id=?", tenant, id);
                if (rows.isEmpty()) throw new ApiException(HttpStatus.NOT_FOUND, "ROLE_NOT_FOUND", "This role is not available.");
                String currentCode = (String) rows.get(0).get("code");
                if (PROTECTED_ROLE.equals(currentCode)) throw new ApiException(HttpStatus.CONFLICT, "ROLE_PROTECTED",
                        "The built-in HR administrator role cannot be changed.");
                if (!currentCode.equals(input.code())) throw invalid("ROLE_CODE_FIXED", "A role code cannot be changed.");
                existing = new HashSet<>(jdbc.queryForList(
                        "SELECT permission_code FROM role_permissions WHERE tenant_id=? AND role_id=?", String.class, tenant, id));
            }
            // Nobody can hand out a right they do not hold themselves.
            Set<String> added = new TreeSet<>(requested); added.removeAll(existing);
            Set<String> own = access.permissions(tenant);
            if (!own.containsAll(added)) throw new ApiException(HttpStatus.FORBIDDEN, "ROLE_PERMISSION_NOT_HELD",
                    "You can only grant permissions that you hold yourself.");
            String description = input.description() == null || input.description().isBlank() ? null : input.description().trim();
            if (id == null) {
                jdbc.update("INSERT INTO roles(id,tenant_id,code,name,description,status) VALUES(?,?,?,?,?,?)",
                        target, tenant, input.code(), input.name().trim(), description, status);
            } else {
                int changed = jdbc.update("UPDATE roles SET name=?,description=?,status=?,version=version+1,updated_at=now() "
                        + "WHERE tenant_id=? AND id=? AND version=?", input.name().trim(), description, status, tenant, id,
                        input.version() == null ? -1L : input.version());
                if (changed != 1) throw new ApiException(HttpStatus.CONFLICT, "STALE_RECORD", "Reload the role before saving.");
                for (String removed : existing) {
                    if (!requested.contains(removed)) jdbc.update(
                            "DELETE FROM role_permissions WHERE tenant_id=? AND role_id=? AND permission_code=?", tenant, id, removed);
                }
            }
            for (String permission : added) {
                jdbc.update("INSERT INTO role_permissions(tenant_id,role_id,permission_code) VALUES(?,?,?)", tenant, target, permission);
            }
            Integer managers = jdbc.queryForObject("SELECT active_access_manager_count(?)", Integer.class, tenant);
            if (managers == null || managers < 1) throw new ApiException(HttpStatus.CONFLICT, "ROLE_LOCKOUT",
                    "At least one active user must keep the right to manage access.");
            audit.record(actor, id == null ? "role.created" : "role.updated", target);
            return load(tenant, target).get(0);
        });
    }

    private List<Role> load(UUID tenant, UUID only) {
        Map<UUID, List<String>> permissions = new HashMap<>();
        jdbc.query("SELECT role_id,permission_code FROM role_permissions WHERE tenant_id=? ORDER BY permission_code",
                r -> { permissions.computeIfAbsent(r.getObject(1, UUID.class), k -> new ArrayList<>()).add(r.getString(2)); }, tenant);
        Map<UUID, Integer> holders = new HashMap<>();
        jdbc.query("SELECT role_id,holders FROM access_role_holder_counts(?)",
                r -> { holders.put(r.getObject(1, UUID.class), r.getInt(2)); }, tenant);
        return jdbc.query("SELECT id,code,name,description,status,version FROM roles WHERE tenant_id=?"
                + (only == null ? "" : " AND id=?") + " ORDER BY name,id", (r, n) -> {
            UUID roleId = r.getObject(1, UUID.class);
            return new Role(roleId, r.getString(2), r.getString(3), r.getString(4), r.getString(5), r.getLong(6),
                    PROTECTED_ROLE.equals(r.getString(2)), holders.getOrDefault(roleId, 0),
                    permissions.getOrDefault(roleId, List.of()));
        }, only == null ? new Object[] { tenant } : new Object[] { tenant, only });
    }

    private ApiException invalid(String code, String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, code, message);
    }
}
