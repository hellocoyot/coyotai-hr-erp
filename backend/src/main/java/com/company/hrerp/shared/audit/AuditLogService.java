package com.company.hrerp.shared.audit;

import com.company.hrerp.identity.authorization.AccessService;
import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import com.company.hrerp.shared.configuration.SettingsService;
import com.company.hrerp.shared.exception.ApiException;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Read-only view of a company's audit log, newest first. */
@Service
public class AuditLogService {
    public record Entry(UUID id, Instant occurredAt, UUID actorId, String actor, String action, UUID targetId,
            UUID correlationId, String details) {}
    public record Actor(UUID id, String name) {}
    public record Page(List<Entry> items, long total, int page, int size, List<String> actions, List<Actor> actors,
            String dateFormat, String timeZone) {}
    private static final int SIZE = 50;

    private final TenantTransactions tenants;
    private final JdbcTemplate jdbc;
    private final AccessService access;
    private final SettingsService settings;
    public AuditLogService(TenantTransactions tenants, JdbcTemplate jdbc, AccessService access, SettingsService settings) {
        this.tenants = tenants; this.jdbc = jdbc; this.access = access; this.settings = settings;
    }

    public Page search(UUID tenant, LocalDate from, LocalDate to, String action, UUID actorId, int page) {
        if (page < 0 || page > 100000 || from != null && to != null && to.isBefore(from))
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Check the dates and page number.");
        return tenants.inTenant(tenant, member -> {
            access.require(tenant, "audit.view");
            // "From" and "to" are whole days in the company's own time zone.
            var zones = jdbc.queryForList("SELECT time_zone FROM organization_profiles WHERE tenant_id=?", String.class, tenant);
            ZoneId zone = zones.isEmpty() ? ZoneOffset.UTC : ZoneId.of(zones.getFirst());
            var where = new StringBuilder(" WHERE l.tenant_id=?");
            List<Object> values = new ArrayList<>(List.of(tenant));
            if (from != null) { where.append(" AND l.occurred_at>=?"); values.add(Timestamp.from(from.atStartOfDay(zone).toInstant())); }
            if (to != null) { where.append(" AND l.occurred_at<?"); values.add(Timestamp.from(to.plusDays(1).atStartOfDay(zone).toInstant())); }
            if (action != null && !action.isBlank()) { where.append(" AND l.action=?"); values.add(action); }
            if (actorId != null) { where.append(" AND l.actor_id=?"); values.add(actorId); }
            long total = jdbc.queryForObject("SELECT count(*) FROM audit_logs l" + where, Long.class, values.toArray());
            List<Object> paged = new ArrayList<>();
            paged.add(tenant); paged.addAll(values); paged.add(SIZE); paged.add((long) page * SIZE);
            List<Entry> items = jdbc.query("""
                SELECT l.id,l.occurred_at,l.actor_id,n.display_name,l.action,l.target_id,l.correlation_id,l.details
                FROM audit_logs l LEFT JOIN audit_actor_names(?) n ON n.user_id=l.actor_id"""
                    + where + " ORDER BY l.occurred_at DESC,l.id LIMIT ? OFFSET ?",
                    (r, n) -> new Entry(r.getObject(1, UUID.class), r.getTimestamp(2).toInstant(), r.getObject(3, UUID.class),
                            r.getString(4), r.getString(5), r.getObject(6, UUID.class), r.getObject(7, UUID.class), r.getString(8)),
                    paged.toArray());
            List<String> actions = jdbc.queryForList("SELECT DISTINCT action FROM audit_logs WHERE tenant_id=? ORDER BY action", String.class, tenant);
            List<Actor> actors = jdbc.query("""
                SELECT n.user_id,n.display_name FROM audit_actor_names(?) n
                WHERE EXISTS(SELECT 1 FROM audit_logs l WHERE l.tenant_id=? AND l.actor_id=n.user_id) ORDER BY n.display_name""",
                    (r, n) -> new Actor(r.getObject(1, UUID.class), r.getString(2)), tenant, tenant);
            return new Page(items, total, page, SIZE, actions, actors, settings.value(tenant, SettingsService.DATE_FORMAT), zone.getId());
        });
    }
}
