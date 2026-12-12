package com.company.hrerp.organization.profile;

import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import com.company.hrerp.shared.exception.ApiException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class OrganizationProfileService {
    public record Profile(UUID id, UUID tenantId, String name, String country, String currency, String timeZone, long version) {}
    private final TenantTransactions tenants;
    private final OrganizationProfileRepository profiles;
    public OrganizationProfileService(TenantTransactions tenants, OrganizationProfileRepository profiles) {
        this.tenants = tenants; this.profiles = profiles;
    }
    public Profile get(UUID tenantId) {
        return tenants.inTenant(tenantId, member -> dto(profiles.findByTenantId(tenantId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "PROFILE_NOT_FOUND", "Organization profile is not configured."))));
    }
    private Profile dto(OrganizationProfile p) {
        return new Profile(p.id(), p.tenantId(), p.name(), p.country(), p.currency(), p.timeZone(), p.version());
    }
}
