package ai.coyot.hr.tenancy.infrastructure;

import ai.coyot.hr.tenancy.application.TenantContext;
import jakarta.persistence.EntityManagerFactory;
import java.util.Objects;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionDefinition;

/** Tells the database, for this transaction only, which company and person it is serving. */
@Component("transactionManager")
class TenantTransactionManager extends JpaTransactionManager {

    TenantTransactionManager(EntityManagerFactory factory) {
        super(factory);
    }

    @Override
    protected void doBegin(Object transaction, TransactionDefinition definition) {
        super.doBegin(transaction, definition);
        var scope = TenantContext.current();
        new JdbcTemplate(Objects.requireNonNull(getDataSource())).queryForList(
                "select set_config('app.tenant_id', ?, true), set_config('app.user_id', ?, true),"
                        + " set_config('app.platform', ?, true)",
                Objects.toString(scope.tenantId(), ""), Objects.toString(scope.userId(), ""),
                scope.platform() ? "on" : "");
    }
}
