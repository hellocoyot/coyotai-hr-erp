package com.company.hrerp.payroll;

import com.company.hrerp.employee.EmployeeSelfService;
import com.company.hrerp.identity.authorization.AccessService;
import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.json.JsonMapper;

@Service
public class PayrollSelfService {
    public record Line(String code,String name,String type,BigDecimal amount) {}
    public record Summary(String structureName,String currency,List<Line> components,BigDecimal monthlyEarnings,BigDecimal monthlyDeductions) {}
    public record Salary(UUID assignmentId,LocalDate fromDate,LocalDate toDate,Summary summary) {}
    public static Summary summary(String name,String currency,SalaryCalculator.Result calculation){return new Summary(name,currency,calculation.lines().stream().filter(l->Set.of("EARNING","DEDUCTION").contains(l.type())).map(l->new Line(l.code(),l.name(),l.type(),l.amount())).toList(),calculation.gross(),calculation.deductions());}
    private final TenantTransactions tenants;private final AccessService access;private final EmployeeSelfService ess;private final JdbcTemplate jdbc;private final JsonMapper json;
    public PayrollSelfService(TenantTransactions tenants,AccessService access,EmployeeSelfService ess,JdbcTemplate jdbc,JsonMapper json){this.tenants=tenants;this.access=access;this.ess=ess;this.jdbc=jdbc;this.json=json;}
    public List<Salary> salary(UUID tenant){return tenants.inScopedTenant(tenant,a->{access.require(tenant,"ess.payroll.salary.view");UUID employee=ess.own(a).id();return jdbc.query("SELECT id,from_date,to_date,own_summary FROM employee_salary_assignments WHERE tenant_id=? AND employee_id=? AND status='APPROVED' ORDER BY from_date DESC,id LIMIT 200",(r,n)->new Salary(r.getObject("id",UUID.class),r.getObject("from_date",LocalDate.class),r.getObject("to_date",LocalDate.class),json.readValue(r.getString("own_summary"),Summary.class)),tenant,employee);});}
}

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/me/salary")
class PayrollSelfServiceController {
    private final PayrollSelfService service;
    PayrollSelfServiceController(PayrollSelfService service){this.service=service;}
    @GetMapping public List<PayrollSelfService.Salary> salary(@PathVariable UUID tenantId){return service.salary(tenantId);}
}
