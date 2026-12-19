package ai.coyot.hr.access.application;

import ai.coyot.hr.access.domain.BuiltinRole;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Who holds which role in the current company. For other modules that need to find people by role. */
@Service
public class RoleLookup {

    /** What a person holds: ready-made roles by code, and the company's own roles by id. */
    public record Held(Set<String> builtins, Set<UUID> roleIds) {
        public boolean companyAdmin() {
            return builtins.contains(BuiltinRole.COMPANY_ADMIN.name());
        }
    }

    @Schema(name = "RoleChoice")
    public record Choice(String builtin, UUID roleId, @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name) {
    }

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;

    RoleLookup(JdbcTemplate jdbc, TransactionTemplate transaction) {
        this.jdbc = jdbc;
        this.transaction = transaction;
    }

    /** Active members who are Company admins. */
    public List<UUID> companyAdmins() {
        return holders(BuiltinRole.COMPANY_ADMIN.name(), null);
    }

    /** Active members who hold the ready-made role {@code builtin}, or the company's own role {@code roleId}. */
    public List<UUID> holders(String builtin, UUID roleId) {
        return transaction.execute(tx -> jdbc.queryForList("""
                select distinct m.user_id from membership_roles mr
                join memberships m on m.id = mr.membership_id
                where m.status = 'ACTIVE' and mr.builtin is not distinct from ? and mr.role_id is not distinct from ?
                """, UUID.class, builtin, roleId));
    }

    /** Active members who hold the ready-made role {@code builtin} over the whole company (not limited to a part). */
    public List<UUID> companyWideHolders(String builtin) {
        return transaction.execute(tx -> jdbc.queryForList("""
                select distinct m.user_id from membership_roles mr
                join memberships m on m.id = mr.membership_id
                where m.status = 'ACTIVE' and mr.builtin = ? and mr.scope_type = 'COMPANY'
                """, UUID.class, builtin));
    }

    /** What these people hold between them. */
    public Held heldBy(Collection<UUID> userIds) {
        if (userIds.isEmpty()) {
            return new Held(Set.of(), Set.of());
        }
        return transaction.execute(tx -> {
            var builtins = new HashSet<String>();
            var roles = new HashSet<UUID>();
            var marks = String.join(",", userIds.stream().map(id -> "?").toList());
            jdbc.query("""
                    select mr.builtin, mr.role_id from membership_roles mr
                    join memberships m on m.id = mr.membership_id
                    where m.status = 'ACTIVE' and m.user_id in (""" + marks + ")", row -> {
                if (row.getString(1) != null) {
                    builtins.add(row.getString(1));
                }
                if (row.getObject(2) != null) {
                    roles.add(row.getObject(2, UUID.class));
                }
            }, userIds.toArray());
            return new Held(builtins, roles);
        });
    }

    /** The ready-made roles and the company's active own roles, for choosing one. */
    public List<Choice> choices() {
        return transaction.execute(tx -> {
            var out = new java.util.ArrayList<Choice>();
            for (var builtin : BuiltinRole.values()) {
                out.add(new Choice(builtin.name(), null, builtin.name()));
            }
            out.addAll(jdbc.query("select id, name from roles where active order by lower(name)",
                    (row, i) -> new Choice(null, row.getObject("id", UUID.class), row.getString("name"))));
            return out;
        });
    }
}
