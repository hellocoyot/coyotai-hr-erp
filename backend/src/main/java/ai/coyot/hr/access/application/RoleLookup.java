package ai.coyot.hr.access.application;

import ai.coyot.hr.access.domain.BuiltinRole;
import ai.coyot.hr.access.domain.ScopeType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Who holds which role in the current company. For other modules that need to find people by role. */
@Service
public class RoleLookup {

    /** Where someone works: what a limited role is compared with. */
    public record Place(UUID branch, UUID legalEntity, UUID department) {
    }

    /** One role a person holds and how far it reaches: a ready-made role by code or a company's own role by id. */
    public record HeldRole(String builtin, UUID roleId, ScopeType scope, Set<UUID> scopeIds) {

        /** Whether the role reaches someone who works at {@code place}; empty: only a whole-company role does. */
        boolean covers(Optional<Place> place) {
            return scope == ScopeType.COMPANY || place.map(p -> scopeIds.contains(switch (scope) {
                case BRANCHES -> p.branch();
                case LEGAL_ENTITIES -> p.legalEntity();
                default -> p.department();
            })).orElse(false);
        }

        private boolean is(String builtin, UUID roleId) {
            return builtin != null ? builtin.equals(this.builtin) : roleId != null && roleId.equals(this.roleId);
        }
    }

    /** The roles a person holds. */
    public record Held(List<HeldRole> roles) {
        public boolean companyAdmin() {
            return roles.stream().anyMatch(r -> BuiltinRole.COMPANY_ADMIN.name().equals(r.builtin()));
        }

        /** Whether one of the roles is this one and reaches someone at {@code place} (asked for only when needed). */
        public boolean holds(String builtin, UUID roleId, Supplier<Optional<Place>> place) {
            var mine = roles.stream().filter(r -> r.is(builtin, roleId)).toList();
            return mine.stream().anyMatch(r -> r.scope() == ScopeType.COMPANY)
                    || (!mine.isEmpty() && mine.stream().anyMatch(r -> r.covers(place.get())));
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

    /** Of the {@link #holders}, those whose role reaches someone who works at {@code place}. */
    public List<UUID> holdersFor(String builtin, UUID roleId, Optional<Place> place) {
        return transaction.execute(tx -> jdbc.query("""
                select m.user_id, mr.scope_type, mr.scope_ids from membership_roles mr
                join memberships m on m.id = mr.membership_id
                where m.status = 'ACTIVE' and mr.builtin is not distinct from ? and mr.role_id is not distinct from ?
                """, (row, i) -> Map.entry(row.getObject(1, UUID.class),
                        new HeldRole(builtin, roleId, ScopeType.valueOf(row.getString(2)), ids(row.getString(3)))),
                builtin, roleId)).stream().filter(e -> e.getValue().covers(place)).map(Map.Entry::getKey).distinct().toList();
    }

    private static Set<UUID> ids(String text) {
        return text.isBlank() ? Set.of()
                : Arrays.stream(text.split(",")).map(String::strip).map(UUID::fromString).collect(Collectors.toSet());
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
            return new Held(List.of());
        }
        return transaction.execute(tx -> {
            var marks = String.join(",", userIds.stream().map(id -> "?").toList());
            return new Held(jdbc.query("""
                    select mr.builtin, mr.role_id, mr.scope_type, mr.scope_ids from membership_roles mr
                    join memberships m on m.id = mr.membership_id
                    where m.status = 'ACTIVE' and m.user_id in (""" + marks + ")", (row, i) -> new HeldRole(row.getString(1), row.getObject(2, UUID.class),
                            ScopeType.valueOf(row.getString(3)), ids(row.getString(4))), userIds.toArray()));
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
