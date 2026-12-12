package com.company.hrerp.employee;

import com.company.hrerp.employee.EmployeeDtos.Employee;
import com.company.hrerp.identity.authorization.AccessService;
import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/me/dashboard")
public class EmployeeDashboardController {
    private final EmployeeSelfService service;
    public EmployeeDashboardController(EmployeeSelfService service){this.service=service;}
    @GetMapping public EmployeeSelfService.Dashboard dashboard(@PathVariable UUID tenantId){return service.dashboard(tenantId);}
}
