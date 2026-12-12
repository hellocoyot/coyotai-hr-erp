package com.company.hrerp.employee;

import jakarta.validation.Valid;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}")
public class EmployeeSelfServiceController {
    private final EmployeeSelfService service;
    public EmployeeSelfServiceController(EmployeeSelfService service){this.service=service;}
    @GetMapping("/me/employee-profile") public EmployeeSelfService.Profile profile(@PathVariable UUID tenantId){return service.profile(tenantId);}
    @PatchMapping("/me/employee-profile/contact") public EmployeeSelfService.Profile contact(@PathVariable UUID tenantId,@Valid @RequestBody EmployeeSelfService.ContactPatch body){return service.update(tenantId,body);}
    @GetMapping("/configuration/ess-field-policies") public Map<String,String> policies(@PathVariable UUID tenantId){return service.policies(tenantId);}
    @PutMapping("/configuration/ess-field-policies") public Map<String,String> policies(@PathVariable UUID tenantId,@Valid @RequestBody EmployeeSelfService.PolicyInput body){return service.policies(tenantId,body);}
}
