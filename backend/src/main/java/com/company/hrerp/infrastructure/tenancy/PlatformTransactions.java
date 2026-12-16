package com.company.hrerp.infrastructure.tenancy;

import com.company.hrerp.infrastructure.security.CurrentIdentity;
import com.company.hrerp.shared.exception.ApiException;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs platform-administration work: no company is selected, because a platform administrator is not a member of
 * any company. Whether the caller is one is decided by the database (platform_admins, through platform_actor()),
 * never by the sign-in token. Every platform function in the database checks it again, so a mistake here cannot
 * open anything. A dedicated deployment serves one company and has no platform administration.
 */
@Component
public class PlatformTransactions {
    private final CurrentIdentity identity;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final boolean dedicated;

    public PlatformTransactions(CurrentIdentity identity, JdbcTemplate jdbc, PlatformTransactionManager manager,
            @Value("${erp.deployment.mode}") String mode) {
        this.identity = identity; this.jdbc = jdbc;
        transactions = new TransactionTemplate(manager);
        transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        dedicated = "DEDICATED".equals(mode);
    }

    /** True only for an active platform administrator on a shared deployment. Never throws for ordinary users. */
    public boolean isPlatformAdmin() {
        if (dedicated) return false;
        var caller = identity.required();
        return Boolean.TRUE.equals(transactions.execute(status -> {
            bind(caller);
            return jdbc.queryForObject("SELECT platform_is_admin()", Boolean.class);
        }));
    }

    /** Runs the action in a new transaction as a verified platform administrator, or refuses with 403. */
    public <T> T run(Supplier<T> action) {
        if (dedicated) throw new ApiException(HttpStatus.FORBIDDEN, "PLATFORM_UNAVAILABLE",
                "Platform administration is not available on a dedicated deployment.");
        var caller = identity.required();
        return transactions.execute(status -> {
            bind(caller);
            if (!Boolean.TRUE.equals(jdbc.queryForObject("SELECT platform_is_admin()", Boolean.class)))
                throw new ApiException(HttpStatus.FORBIDDEN, "PLATFORM_ACCESS_DENIED", "Platform administration is not permitted for this account.");
            return action.get();
        });
    }

    private void bind(CurrentIdentity.Identity caller) {
        set("app.tenant_id", "");
        set("app.issuer", caller.issuer());
        set("app.subject", caller.subject());
    }
    private void set(String key, String value) { jdbc.queryForObject("select set_config(?, ?, true)", String.class, key, value); }
}
