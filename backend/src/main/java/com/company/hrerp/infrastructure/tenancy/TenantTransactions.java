package com.company.hrerp.infrastructure.tenancy;

import com.company.hrerp.infrastructure.security.CurrentIdentity;
import com.company.hrerp.platform.tenant.TenantMembershipRepository;
import com.company.hrerp.platform.tenant.TenantMembershipRepository.Membership;
import com.company.hrerp.shared.exception.ApiException;
import java.util.*;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class TenantTransactions {
    private final CurrentIdentity identity;
    private final TenantMembershipRepository memberships;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final UUID dedicatedTenant;

    public TenantTransactions(CurrentIdentity identity, TenantMembershipRepository memberships,
            JdbcTemplate jdbc, PlatformTransactionManager manager,
            @Value("${erp.deployment.mode}") String mode, @Value("${erp.deployment.tenant-id}") String tenantId) {
        this.identity = identity; this.memberships = memberships; this.jdbc = jdbc;
        transactions = new TransactionTemplate(manager);
        // Jobs and nested service calls cannot inherit another tenant's persistence context.
        transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        if (!Set.of("SHARED", "DEDICATED").contains(mode)) throw new IllegalArgumentException("Invalid deployment mode");
        dedicatedTenant = mode.equals("DEDICATED") ? UUID.fromString(tenantId) : null;
    }

    public List<Membership> memberships() {
        var caller = identity.required();
        return transactions.execute(status -> {
            bindIdentity(caller);
            return memberships.available().stream()
                    .filter(m -> dedicatedTenant == null || dedicatedTenant.equals(m.tenantId())).toList();
        });
    }

    public <T> T inTenant(UUID tenantId, Function<Membership, T> action) {
        return execute(tenantId, false, action);
    }

    public <T> T inScopedTenant(UUID tenantId, Function<Membership, T> action) {
        return execute(tenantId, true, action);
    }

    private <T> T execute(UUID tenantId, boolean allowOrganizationalScope, Function<Membership,T> action) {
        var caller = identity.required();
        return transactions.execute(status -> {
            bindIdentity(caller);
            Membership member = memberships.available().stream()
                .filter(m -> m.tenantId().equals(tenantId))
                .filter(m -> dedicatedTenant == null || dedicatedTenant.equals(m.tenantId()))
                .findFirst().orElseThrow(() -> denied("TENANT_ACCESS_DENIED"));
            if (!Set.of("ACTIVE", "TRIAL").contains(member.status())) throw denied("TENANT_INACTIVE");
            // Branch/entity resolution arrives with Stage 3. Fail closed until it is implemented.
            if (!member.accessScope().equals("TENANT") && !allowOrganizationalScope) throw denied("SCOPE_NOT_SUPPORTED");
            setLocal("app.tenant_id", tenantId.toString());
            return action.apply(member);
        });
    }

    private void bindIdentity(CurrentIdentity.Identity caller) {
        setLocal("app.tenant_id", "");
        setLocal("app.issuer", caller.issuer());
        setLocal("app.subject", caller.subject());
    }
    private void setLocal(String key, String value) {
        jdbc.queryForObject("select set_config(?, ?, true)", String.class, key, value);
    }
    private ApiException denied(String code) {
        return new ApiException(HttpStatus.FORBIDDEN, code, "Your membership does not permit access to this organization.");
    }
}
