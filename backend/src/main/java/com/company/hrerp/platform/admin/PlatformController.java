package com.company.hrerp.platform.admin;

import jakarta.validation.Valid;
import java.util.*;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Platform administration. Every route except /me needs a platform administrator; that is decided by the
 * database, not by the token. A platform administrator is not a company member and sees no company records.
 */
@RestController
@RequestMapping("/api/v1/platform")
public class PlatformController {
    private final PlatformTenantService service;
    public PlatformController(PlatformTenantService service) { this.service = service; }

    /** Lets the screen decide whether to show the Platform menu. Answers false (never 403) for everybody else. */
    @GetMapping("/me") public Map<String, Boolean> me() { return Map.of("platformAdmin", service.isPlatformAdmin()); }

    @GetMapping("/tenants") public List<PlatformTenantService.Tenant> list() { return service.list(); }

    @GetMapping("/tenants/{id}") public PlatformTenantService.Detail get(@PathVariable UUID id) { return service.get(id); }

    /** The response carries the first administrator's one-time temporary password, so it must never be cached. */
    @PostMapping("/tenants") public ResponseEntity<PlatformTenantService.Created> create(@Valid @RequestBody PlatformTenantService.CreateInput body) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .header("Pragma", "no-cache").body(service.create(body));
    }

    @PutMapping("/tenants/{id}") public PlatformTenantService.Detail update(@PathVariable UUID id,
            @Valid @RequestBody PlatformTenantService.UpdateInput body) { return service.update(id, body); }
}
