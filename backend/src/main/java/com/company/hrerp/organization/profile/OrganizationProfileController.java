package com.company.hrerp.organization.profile;

import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/organization/profile")
public class OrganizationProfileController {
    private final OrganizationProfileService service;
    public OrganizationProfileController(OrganizationProfileService service) { this.service = service; }
    @GetMapping public OrganizationProfileService.Profile profile(@PathVariable UUID tenantId) {
        return service.get(tenantId);
    }
}
