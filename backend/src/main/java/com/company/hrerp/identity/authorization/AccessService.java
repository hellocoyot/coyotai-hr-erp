package com.company.hrerp.identity.authorization;

import com.company.hrerp.platform.tenant.TenantMembershipRepository.Membership;
import com.company.hrerp.shared.exception.ApiException;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class AccessService {
    private final JdbcTemplate jdbc;
    public AccessService(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public Set<String> permissions(UUID tenant) {
        return new LinkedHashSet<>(jdbc.queryForList(
                "SELECT code FROM permissions WHERE has_permission(?,code) ORDER BY code", String.class, tenant));
    }
    public void require(UUID tenant, String permission) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject("SELECT has_permission(?,?)", Boolean.class, tenant, permission))) {
            throw new ApiException(HttpStatus.FORBIDDEN, "PERMISSION_DENIED", "You do not have permission for this action.");
        }
    }
    public boolean has(UUID tenant, String permission) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT has_permission(?,?)", Boolean.class, tenant, permission));
    }
    public boolean allows(Membership member, UUID branch, UUID entity) {
        if (member.accessScope().equals("TENANT")) return true;
        if (member.accessScope().equals("OWN")) return false;
        String column = member.accessScope().equals("ASSIGNED_BRANCHES") ? "branch_id" : "legal_entity_id";
        UUID target = column.equals("branch_id") ? branch : entity;
        return target != null && Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM user_access_scopes s JOIN tenant_memberships m
              ON m.tenant_id=s.tenant_id AND m.id=s.membership_id
              WHERE s.tenant_id=? AND m.user_id=? AND s.%s=?)
            """.formatted(column), Boolean.class, member.tenantId(), member.userId(), target));
    }
    public void requireScope(Membership member, UUID branch, UUID entity) {
        if (!allows(member, branch, entity)) throw new ApiException(HttpStatus.NOT_FOUND,
                "RECORD_NOT_FOUND", "The requested record is unavailable in your authorized scope.");
    }
}
