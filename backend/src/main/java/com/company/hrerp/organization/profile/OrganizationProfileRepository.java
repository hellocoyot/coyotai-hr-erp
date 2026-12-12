package com.company.hrerp.organization.profile;

import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrganizationProfileRepository extends JpaRepository<OrganizationProfile, UUID> {
    Optional<OrganizationProfile> findByTenantId(UUID tenantId);
}
