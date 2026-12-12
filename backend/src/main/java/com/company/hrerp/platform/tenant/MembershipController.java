package com.company.hrerp.platform.tenant;

import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/me")
public class MembershipController {
    public record TenantOption(UUID id, String code, String name, String status, String deploymentType, String scope) {}
    private final TenantTransactions tenants;
    public MembershipController(TenantTransactions tenants) { this.tenants = tenants; }
    @GetMapping("/tenants")
    public List<TenantOption> memberships() {
        return tenants.memberships().stream().map(m -> new TenantOption(m.tenantId(), m.code(), m.name(),
                m.status(), m.deploymentType(), m.accessScope())).toList();
    }
}
