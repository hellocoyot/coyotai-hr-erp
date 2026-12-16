package ai.coyot.hr.tenancy.infrastructure;

import ai.coyot.hr.tenancy.application.TenantContext;
import java.util.Map;
import java.util.UUID;
import org.hibernate.cfg.AvailableSettings;
import org.hibernate.context.spi.CurrentTenantIdentifierResolver;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.stereotype.Component;

/** The second lock: Hibernate adds the company to every query on a {@code @TenantId} entity. */
@Component
class HibernateTenantResolver implements CurrentTenantIdentifierResolver<UUID>, HibernatePropertiesCustomizer {

    private static final UUID NO_COMPANY = new UUID(0, 0);

    @Override
    public UUID resolveCurrentTenantIdentifier() {
        var tenantId = TenantContext.current().tenantId();
        return tenantId == null ? NO_COMPANY : tenantId;
    }

    @Override
    public boolean validateExistingCurrentSessions() {
        return true;
    }

    @Override
    public void customize(Map<String, Object> properties) {
        properties.put(AvailableSettings.MULTI_TENANT_IDENTIFIER_RESOLVER, this);
    }
}
