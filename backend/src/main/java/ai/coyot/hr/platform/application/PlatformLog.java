package ai.coyot.hr.platform.application;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.hibernate.id.uuid.UuidVersion7Strategy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** The record of everything done in the platform area. Add-only. */
@Service
public class PlatformLog {

    public record Entry(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant at,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String action,
            String actor,
            String company,
            String detail,
            String reason) {
    }

    public record Entries(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Entry> items,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long total) {
    }

    private final JdbcTemplate jdbc;
    private final Clock clock;

    PlatformLog(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Call inside a platform transaction, so the record and the action stand or fall together. */
    void record(UUID actor, String action, UUID company, String detail, String reason) {
        jdbc.update("insert into platform_events (id, at, actor_user_id, action, tenant_id, detail, reason)"
                        + " values (?, ?, ?, ?, ?, ?, ?)",
                UuidVersion7Strategy.INSTANCE.generateUuid(null), java.sql.Timestamp.from(clock.instant()), actor,
                action, company, detail, reason);
    }

    /** Call inside a platform transaction. */
    Entries recent(int page, int size) {
        var total = jdbc.queryForObject("select count(*) from platform_events", Long.class);
        var items = jdbc.query("""
                select e.at, e.action, u.email as actor, t.name as company, e.detail, e.reason
                from platform_events e
                left join users u on u.id = e.actor_user_id
                left join tenants t on t.id = e.tenant_id
                order by e.at desc, e.id desc
                limit ? offset ?
                """, (row, i) -> new Entry(row.getTimestamp("at").toInstant(), row.getString("action"),
                row.getString("actor"), row.getString("company"), row.getString("detail"), row.getString("reason")),
                size, (long) page * size);
        return new Entries(items, total == null ? 0 : total);
    }
}
