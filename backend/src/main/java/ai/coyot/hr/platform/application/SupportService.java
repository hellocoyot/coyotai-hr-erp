package ai.coyot.hr.platform.application;

import ai.coyot.hr.tenancy.application.SupportAccess;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.id.uuid.UuidVersion7Strategy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * "View as": a platform admin looks inside a company, read-only, with a reason and a time limit.
 * Switched off by default ({@code app.platform.view-as-enabled}): nobody can start it, and sessions
 * left open from before are ignored.
 */
@Service
public class SupportService implements SupportAccess {

    static final Duration FIRST = Duration.ofHours(1);
    static final Duration LONGEST = Duration.ofHours(4);
    static final int MIN_REASON = 10;

    public record Session(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID companyId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String companyName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String reason,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant startedAt,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant expiresAt) {
    }

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final PlatformLog log;
    private final Clock clock;
    private final boolean enabled;

    SupportService(JdbcTemplate jdbc, TransactionTemplate transaction, PlatformLog log, Clock clock,
            @Value("${app.platform.view-as-enabled:false}") boolean enabled) {
        this.enabled = enabled;
        this.jdbc = jdbc;
        this.transaction = transaction;
        this.log = log;
        this.clock = clock;
    }

    /** Asked on every request of a platform admin, from the company interceptor. */
    @Override
    public Optional<ViewAs> activeFor(UUID userId) {
        if (!enabled) {
            return Optional.empty();
        }
        return TenantContext.runAs(TenantContext.Scope.forPlatform(userId), () -> transaction.execute(tx ->
                open(userId).map(s -> new ViewAs(s.companyId(), s.companyName(), s.reason(), s.expiresAt()))));
    }

    public Optional<Session> current(UUID admin) {
        if (!enabled) {
            return Optional.empty();
        }
        return TenantContext.runAs(TenantContext.Scope.forPlatform(admin), () -> transaction.execute(tx -> open(admin)));
    }

    public Session start(UUID admin, UUID companyId, String reason) {
        if (!enabled) {
            throw new PlatformException("support.off");
        }
        if (reason == null || reason.strip().length() < MIN_REASON) {
            throw new PlatformException("reason.short");
        }
        return TenantContext.runAs(TenantContext.Scope.forPlatform(admin), () -> transaction.execute(tx -> {
            var name = jdbc.query("select name from tenants where id = ?", (row, i) -> row.getString(1), companyId)
                    .stream().findFirst().orElseThrow(() -> new PlatformException("company.missing"));
            endOpen(admin);
            var now = clock.instant();
            jdbc.update("insert into support_sessions (id, tenant_id, actor_user_id, reason, started_at, expires_at)"
                            + " values (?, ?, ?, ?, ?, ?)", UuidVersion7Strategy.INSTANCE.generateUuid(null),
                    companyId, admin, reason.strip(), Timestamp.from(now), Timestamp.from(now.plus(FIRST)));
            log.record(admin, "support.started", companyId, null, reason.strip());
            return open(admin).orElseThrow();
        }));
    }

    /** Adds an hour, never beyond four hours from the start. */
    public Session extend(UUID admin) {
        if (!enabled) {
            throw new PlatformException("support.off");
        }
        return TenantContext.runAs(TenantContext.Scope.forPlatform(admin), () -> transaction.execute(tx -> {
            var session = open(admin).orElseThrow(() -> new PlatformException("support.none"));
            var latest = session.startedAt().plus(LONGEST);
            var wanted = session.expiresAt().plus(FIRST);
            var next = wanted.isAfter(latest) ? latest : wanted;
            if (!next.isAfter(session.expiresAt())) {
                throw new PlatformException("support.longest");
            }
            jdbc.update("update support_sessions set expires_at = ? where actor_user_id = ? and ended_at is null",
                    Timestamp.from(next), admin);
            log.record(admin, "support.extended", session.companyId(), null, null);
            return open(admin).orElseThrow();
        }));
    }

    public void stop(UUID admin) {
        TenantContext.runAs(TenantContext.Scope.forPlatform(admin), () -> transaction.execute(tx -> {
            open(admin).ifPresent(session -> log.record(admin, "support.stopped", session.companyId(), null, null));
            endOpen(admin);
            return null;
        }));
    }

    private Optional<Session> open(UUID admin) {
        return jdbc.query("""
                select s.tenant_id, t.name, s.reason, s.started_at, s.expires_at
                from support_sessions s join tenants t on t.id = s.tenant_id
                where s.actor_user_id = ? and s.ended_at is null and s.expires_at > ?
                order by s.started_at desc limit 1""",
                (row, i) -> new Session(row.getObject(1, UUID.class), row.getString(2), row.getString(3),
                        row.getTimestamp(4).toInstant(), row.getTimestamp(5).toInstant()),
                admin, Timestamp.from(clock.instant())).stream().findFirst();
    }

    private void endOpen(UUID admin) {
        jdbc.update("update support_sessions set ended_at = ? where actor_user_id = ? and ended_at is null",
                Timestamp.from(clock.instant()), admin);
    }
}
