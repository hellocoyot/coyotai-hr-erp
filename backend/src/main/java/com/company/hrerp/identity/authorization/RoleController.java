package com.company.hrerp.identity.authorization;

import jakarta.validation.Valid;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/access")
public class RoleController {
    private final RoleService roles;
    private final MemberRoleService members;
    public RoleController(RoleService roles, MemberRoleService members) { this.roles = roles; this.members = members; }
    @GetMapping("/members") public List<MemberRoleService.Member> members(@PathVariable UUID tenantId) {
        return members.list(tenantId);
    }
    @PutMapping("/members/{membershipId}/roles") public MemberRoleService.Member assign(@PathVariable UUID tenantId,
            @PathVariable UUID membershipId, @Valid @RequestBody MemberRoleService.Input body) {
        return members.assign(tenantId, membershipId, body);
    }
    @GetMapping("/permission-catalog") public List<RoleService.Permission> catalog(@PathVariable UUID tenantId) {
        return roles.catalog(tenantId);
    }
    @GetMapping("/roles") public List<RoleService.Role> list(@PathVariable UUID tenantId) { return roles.list(tenantId); }
    @PostMapping("/roles") @ResponseStatus(HttpStatus.CREATED) public RoleService.Role create(
            @PathVariable UUID tenantId, @Valid @RequestBody RoleService.Input body) { return roles.save(tenantId, null, body); }
    @PutMapping("/roles/{id}") public RoleService.Role update(@PathVariable UUID tenantId, @PathVariable UUID id,
            @Valid @RequestBody RoleService.Input body) { return roles.save(tenantId, id, body); }
}
