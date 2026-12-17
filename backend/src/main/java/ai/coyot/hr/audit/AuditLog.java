package ai.coyot.hr.audit;

import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Reading the audit log, and writing the records that are not plain changes (such as looking at salary). */
@Service
public class AuditLog {

    @Schema(name = "AuditEntry")
    public record Entry(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant at,
            String actor,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String action,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String entityType,
            UUID entityId,
            String summary,
            Map<String, Map<String, Object>> changes,
            String ipAddress) {
    }

    @Schema(name = "AuditEntries")
    public record Entries(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Entry> items,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long total) {
    }

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<Map<String, Map<String, Object>>> CHANGES = new TypeReference<>() {
    };

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final Clock clock;

    AuditLog(JdbcTemplate jdbc, TransactionTemplate transaction, Clock clock) {
        this.jdbc = jdbc;
        this.transaction = transaction;
        this.clock = clock;
    }

    /** The current company's log, newest first. */
    public Entries list(String entityType, String actor, Instant from, Instant to, int page, int size) {
        TenantContext.require(Permission.AUDIT_VIEW);
        var where = new StringBuilder(" where true");
        var args = new ArrayList<Object>();
        if (entityType != null && !entityType.isBlank()) {
            where.append(" and entity_type = ?");
            args.add(entityType);
        }
        if (actor != null && !actor.isBlank()) {
            where.append(" and lower(actor_email) like ?");
            args.add("%" + actor.strip().toLowerCase().replace("%", "") + "%");
        }
        if (from != null) {
            where.append(" and at >= ?");
            args.add(java.sql.Timestamp.from(from));
        }
        if (to != null) {
            where.append(" and at < ?");
            args.add(java.sql.Timestamp.from(to));
        }
        return transaction.execute(tx -> {
            var total = jdbc.queryForObject("select count(*) from audit_events" + where, Long.class, args.toArray());
            var rows = new ArrayList<>(args);
            rows.add(size);
            rows.add((long) page * size);
            var items = jdbc.query("""
                    select id, at, actor_email, action, entity_type, entity_id, summary, changes::text as changes,
                           ip_address
                    from audit_events""" + where + " order by at desc, id desc limit ? offset ?",
                    (row, i) -> new Entry(row.getObject("id", UUID.class), row.getTimestamp("at").toInstant(),
                            row.getString("actor_email"), row.getString("action"), row.getString("entity_type"),
                            row.getObject("entity_id", UUID.class), row.getString("summary"),
                            row.getString("changes") == null ? null
                                    : JSON.readValue(row.getString("changes"), CHANGES),
                            row.getString("ip_address")),
                    rows.toArray());
            return new Entries(items, total == null ? 0 : total);
        });
    }

    /** The entity types that appear in this company's log, for the filter. */
    public List<String> entityTypes() {
        TenantContext.require(Permission.AUDIT_VIEW);
        return transaction.execute(tx -> jdbc.queryForList(
                "select distinct entity_type from audit_events order by 1", String.class));
    }

    /**
     * Notes that someone looked at something sensitive (a salary, an ID number). Call inside the transaction that
     * read it. {@code what} names the field, never its value.
     */
    public void recordAccess(String entityType, UUID entityId, String what) {
        var scope = TenantContext.current();
        if (scope.tenantId() == null) {
            throw new IllegalStateException("No active company");
        }
        jdbc.update("""
                insert into audit_events (id, tenant_id, at, actor_user_id, actor_email, action, entity_type, entity_id,
                                          summary)
                values (uuidv7(), ?, ?, ?, (select email from users where id = ?), 'ACCESS', ?, ?, ?)
                """, scope.tenantId(), java.sql.Timestamp.from(clock.instant()), scope.userId(), scope.userId(),
                entityType, entityId, "Viewed " + what);
    }

    /**
     * Records a change the engines make with plain SQL, so it still shows in the log. {@code action} is CREATE,
     * UPDATE or DELETE. Call inside the transaction that made the change.
     */
    public void record(String action, String entityType, UUID entityId, String summary) {
        var scope = TenantContext.current();
        if (scope.tenantId() == null) {
            throw new IllegalStateException("No active company");
        }
        jdbc.update("""
                insert into audit_events (id, tenant_id, at, actor_user_id, actor_email, action, entity_type, entity_id,
                                          summary)
                values (uuidv7(), ?, ?, ?, (select email from users where id = ?), ?, ?, ?, ?)
                """, scope.tenantId(), java.sql.Timestamp.from(clock.instant()), scope.userId(), scope.userId(),
                action, entityType, entityId, summary.length() > 300 ? summary.substring(0, 300) : summary);
    }
}
