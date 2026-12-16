package com.company.hrerp.identity.authorization;

import jakarta.validation.Valid;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/access")
public class RoleController {
    private final RoleService roles;
    public RoleController(RoleService roles) { this.roles = roles; }
    @GetMapping("/permission-catalog") public List<RoleService.Permission> catalog(@PathVariable UUID tenantId) {
        return roles.catalog(tenantId);
    }
    @GetMapping("/roles") public List<RoleService.Role> list(@PathVariable UUID tenantId) { return roles.list(tenantId); }
    @PostMapping("/roles") @ResponseStatus(HttpStatus.CREATED) public RoleService.Role create(
            @PathVariable UUID tenantId, @Valid @RequestBody RoleService.Input body) { return roles.save(tenantId, null, body); }
    @PutMapping("/roles/{id}") public RoleService.Role update(@PathVariable UUID tenantId, @PathVariable UUID id,
            @Valid @RequestBody RoleService.Input body) { return roles.save(tenantId, id, body); }
}
