package com.company.hrerp.shared.audit;

import com.company.hrerp.platform.tenant.TenantMembershipRepository.Membership;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class AuditService {
    private final JdbcTemplate jdbc;
    public AuditService(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    public void record(Membership actor, String action, UUID target) {
        record(actor, action, target, null);
    }
    /** {@code details} says what changed (names of fields or settings), never passwords, tokens or personal values. */
    public void record(Membership actor, String action, UUID target, String details) {
        String correlation = MDC.get("correlationId");
        jdbc.update("INSERT INTO audit_logs(id,tenant_id,actor_id,action,target_id,correlation_id,details) VALUES(?,?,?,?,?,?,?)",
                UUID.randomUUID(), actor.tenantId(), actor.userId(), action, target,
                correlation == null ? UUID.randomUUID() : UUID.fromString(correlation),
                details == null || details.length() <= 1000 ? details : details.substring(0, 1000));
    }
}
