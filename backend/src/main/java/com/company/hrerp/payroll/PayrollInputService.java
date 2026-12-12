package com.company.hrerp.payroll;

import com.company.hrerp.employee.EmployeeRepository;
import com.company.hrerp.identity.authorization.AccessService;
import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import com.company.hrerp.platform.tenant.TenantMembershipRepository.Membership;
import com.company.hrerp.shared.api.ApiValues;
import com.company.hrerp.shared.audit.AuditService;
import com.company.hrerp.shared.exception.ApiException;
import com.company.hrerp.shared.workflow.*;
import com.company.hrerp.payroll.PayrollRunDtos.InputCreate;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import static com.company.hrerp.payroll.PayrollConfigurationService.valid;

@Service
public class PayrollInputService implements WorkflowDomain {
    private final TenantTransactions tenants;private final AccessService access;private final JdbcTemplate jdbc;private final EmployeeRepository employees;
    private final PayrollConfigurationService config;private final WorkflowService workflows;private final AuditService audit;
    public PayrollInputService(TenantTransactions tenants,AccessService access,JdbcTemplate jdbc,EmployeeRepository employees,PayrollConfigurationService config,WorkflowService workflows,AuditService audit){this.tenants=tenants;this.access=access;this.jdbc=jdbc;this.employees=employees;this.config=config;this.workflows=workflows;this.audit=audit;}
    private static final String INPUTS="SELECT i.*,e.display_name,c.code component_code,cv.name component_name,p.name period_name,w.id workflow_id,w.route_version_id FROM payroll_inputs i JOIN employees e ON e.tenant_id=i.tenant_id AND e.id=i.employee_id JOIN payroll_definition_versions cv ON cv.tenant_id=i.tenant_id AND cv.id=i.component_version_id JOIN payroll_definitions c ON c.tenant_id=cv.tenant_id AND c.id=cv.definition_id JOIN payroll_periods p ON p.tenant_id=i.tenant_id AND p.id=i.period_id LEFT JOIN workflow_instances w ON w.tenant_id=i.tenant_id AND w.resource_id=i.id AND w.domain='PAYROLL_INPUT' ";
    private Map<String,Object> input(UUID tenant,UUID id){var rows=jdbc.queryForList(INPUTS+"WHERE i.tenant_id=? AND i.id=?",tenant,id);if(rows.isEmpty())throw new ApiException(HttpStatus.NOT_FOUND,"PAYROLL_INPUT_NOT_FOUND","Payroll input unavailable in your scope.");return ApiValues.dates(rows.getFirst());}
    public List<Map<String,Object>> list(UUID tenant){return tenants.inScopedTenant(tenant,a->{access.require(tenant,"payroll.input.manage");access.require(tenant,"employee.profile.view");return ApiValues.rows(jdbc.queryForList(INPUTS+"WHERE i.tenant_id=? ORDER BY i.created_at DESC,i.id LIMIT 200",tenant));});}
    public Map<String,Object> create(UUID tenant,InputCreate in){return tenants.inScopedTenant(tenant,a->{access.require(tenant,"payroll.input.manage");access.require(tenant,"payroll.salary.view");access.require(tenant,"employee.profile.view");employees.lockTenant(tenant);
        var old=jdbc.queryForList("SELECT id FROM payroll_inputs WHERE tenant_id=? AND request_key=?",tenant,in.requestKey());if(!old.isEmpty()){var prior=input(tenant,(UUID)old.getFirst().get("id"));valid(prior.get("employee_id").equals(in.employeeId())&&prior.get("period_id").equals(in.periodId())&&prior.get("component_version_id").equals(in.componentVersionId())&&((BigDecimal)prior.get("amount")).compareTo(in.amount())==0&&prior.get("reason").equals(in.reason())&&prior.get("route_version_id").equals(in.approvalRouteVersionId()),"Request key belongs to a different payroll input.");return prior;}
        var employee=employees.find(a,in.employeeId()).orElseThrow(()->new ApiException(HttpStatus.NOT_FOUND,"EMPLOYEE_NOT_FOUND","Employee unavailable."));var period=config.period(tenant,in.periodId());access.requireScope(a,employee.branchId(),period.legalEntityId());var component=config.version(tenant,in.componentVersionId(),"COMPONENT");valid(component.configuration().component().method().equals("MANUAL")&&!component.effectiveFrom().isAfter(period.toDate()),"Select an effective manual-input component.");
        valid(jdbc.queryForObject("SELECT count(*) FROM payroll_runs WHERE tenant_id=? AND period_id=? AND status='FINALIZED'",Integer.class,tenant,period.id())==0,"Finalized payroll cannot accept new inputs.");
        var salaries=config.assignmentsForPeriod(tenant,employee.id(),period.groupId(),period.fromDate(),period.toDate());valid(!salaries.isEmpty(),"An approved salary in this payroll group is required.");
        valid(salaries.stream().anyMatch(s->config.version(tenant,s.structureVersionId(),"STRUCTURE").configuration().structure().items().stream().anyMatch(item->item.componentVersionId().equals(in.componentVersionId()))),"The manual component version must belong to the employee's salary structure.");
        UUID branch=salaries.getFirst().branchId();access.requireScope(a,branch,period.legalEntityId());UUID id=UUID.randomUUID();jdbc.update("INSERT INTO payroll_inputs(id,tenant_id,period_id,employee_id,component_version_id,legal_entity_id,branch_id,amount,reason,request_key,status,created_by) VALUES(?,?,?,?,?,?,?,?,?,?,'PENDING',?)",id,tenant,period.id(),employee.id(),component.versionId(),period.legalEntityId(),branch,in.amount(),in.reason(),in.requestKey(),a.userId());workflows.open(a,in.approvalRouteVersionId(),"PAYROLL_INPUT",id,employee.id(),branch,period.legalEntityId(),"Payroll input · "+component.name(),period.toDate());audit.record(a,"payroll.input.submitted",id);return input(tenant,id);
    });}
    @Override public boolean supports(String domain){return domain.equals("PAYROLL_INPUT");}
    @Override public void authorizeDecision(Membership actor,String domain,UUID resource){access.require(actor.tenantId(),"payroll.input.approve");}
    private void view(Membership actor){if(!access.has(actor.tenantId(),"payroll.input.approve"))access.require(actor.tenantId(),"payroll.input.manage");}
    @Override public Object context(Membership actor,String domain,UUID resource){view(actor);return Map.of("payrollInput",input(actor.tenantId(),resource));}
    @Override public void decided(Membership actor,String domain,UUID resource,boolean approved){access.require(actor.tenantId(),"payroll.input.approve");var row=input(actor.tenantId(),resource);valid(row.get("status").equals("PENDING"),"Input is no longer pending.");jdbc.update("UPDATE payroll_inputs SET status=? WHERE tenant_id=? AND id=?",approved?"APPROVED":"REJECTED",actor.tenantId(),resource);audit.record(actor,approved?"payroll.input.approved":"payroll.input.rejected",resource);}
}

