package com.company.hrerp.platform.tenant;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class TenantMembershipRepository {
    public record Membership(UUID tenantId, String code, String name, String status,
                             String deploymentType, UUID userId, String accessScope) {}
    private final JdbcTemplate jdbc;
    public TenantMembershipRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public List<Membership> available() {
        return jdbc.query("""
            SELECT t.id, t.code, t.name, t.status, t.deployment_type, m.user_id, m.access_scope
            FROM tenants t JOIN tenant_memberships m ON m.tenant_id = t.id
            WHERE m.status = 'ACTIVE' ORDER BY t.name
            """, (rs, row) -> new Membership(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                rs.getString(4), rs.getString(5), rs.getObject(6, UUID.class), rs.getString(7)));
    }
}
