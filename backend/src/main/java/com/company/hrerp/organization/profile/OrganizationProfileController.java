package com.company.hrerp.organization.profile;

import jakarta.validation.Valid;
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
    @PutMapping public OrganizationProfileService.Profile update(@PathVariable UUID tenantId,
            @Valid @RequestBody OrganizationProfileService.Input input) {
        return service.update(tenantId, input);
    }
    @PutMapping("/logo") public OrganizationProfileService.Profile logo(@PathVariable UUID tenantId,
            @Valid @RequestBody OrganizationProfileService.Logo input) {
        return service.logo(tenantId, input);
    }
    @DeleteMapping("/logo") public OrganizationProfileService.Profile removeLogo(@PathVariable UUID tenantId,
            @RequestParam long version) {
        return service.removeLogo(tenantId, version);
    }
}
