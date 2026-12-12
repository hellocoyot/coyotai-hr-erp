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
        String correlation = MDC.get("correlationId");
        jdbc.update("INSERT INTO audit_logs(id,tenant_id,actor_id,action,target_id,correlation_id) VALUES(?,?,?,?,?,?)",
                UUID.randomUUID(), actor.tenantId(), actor.userId(), action, target,
                correlation == null ? UUID.randomUUID() : UUID.fromString(correlation));
    }
}
