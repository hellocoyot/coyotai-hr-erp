package com.company.hrerp.identity.authorization;

import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/access")
public class AccessController {
    private final TenantTransactions tenants;
    private final AccessService access;
    public AccessController(TenantTransactions tenants, AccessService access) { this.tenants=tenants; this.access=access; }
    @GetMapping("/permissions") public Set<String> permissions(@PathVariable UUID tenantId) {
        return tenants.inScopedTenant(tenantId, member -> access.permissions(tenantId));
    }
}
