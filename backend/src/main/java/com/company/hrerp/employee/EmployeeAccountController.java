package com.company.hrerp.employee;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/employees/{employeeId}/account-links")
public class EmployeeAccountController {
    public record Input(@NotNull UUID membershipId) {}
    private final EmployeeAccountService service;
    public EmployeeAccountController(EmployeeAccountService service){this.service=service;}
    @GetMapping public List<EmployeeAccountService.Link> list(@PathVariable UUID tenantId,@PathVariable UUID employeeId){return service.list(tenantId,employeeId);}
    @PostMapping public EmployeeAccountService.Link link(@PathVariable UUID tenantId,@PathVariable UUID employeeId,@Valid @RequestBody Input body){return service.link(tenantId,employeeId,body.membershipId());}
    @PostMapping("/{linkId}/revoke") public void revoke(@PathVariable UUID tenantId,@PathVariable UUID employeeId,@PathVariable UUID linkId){service.unlink(tenantId,employeeId,linkId);}
}
