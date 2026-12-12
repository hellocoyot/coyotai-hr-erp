package com.company.hrerp.identity.user;

import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/identity/memberships")
public class MembershipDirectoryController {
    private final TenantTransactions tenants;private final MembershipDirectory directory;
    public MembershipDirectoryController(TenantTransactions tenants,MembershipDirectory directory){this.tenants=tenants;this.directory=directory;}
    @GetMapping public List<MembershipDirectory.Entry> list(@PathVariable UUID tenantId){return tenants.inScopedTenant(tenantId,directory::entries);}
}
