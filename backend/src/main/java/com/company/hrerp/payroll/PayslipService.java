package com.company.hrerp.payroll;

import com.company.hrerp.employee.*;
import com.company.hrerp.identity.authorization.AccessService;
import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import com.company.hrerp.shared.api.ApiValues;
import com.company.hrerp.shared.audit.AuditService;
import com.company.hrerp.shared.document.*;
import com.company.hrerp.shared.exception.ApiException;
import com.company.hrerp.shared.notification.NotificationService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import static com.company.hrerp.payroll.PayrollConfigurationService.valid;

@Service
public class PayslipService {
    private final TenantTransactions tenants;private final AccessService access;private final EmployeeRepository employees;private final EmployeeSelfService ess;
    private final JdbcTemplate jdbc;private final PayrollRunService runs;private final GeneratedDocumentStore documents;private final AuditService audit;private final NotificationService notices;
    public PayslipService(TenantTransactions tenants,AccessService access,EmployeeRepository employees,EmployeeSelfService ess,JdbcTemplate jdbc,PayrollRunService runs,GeneratedDocumentStore documents,AuditService audit,NotificationService notices){this.tenants=tenants;this.access=access;this.employees=employees;this.ess=ess;this.jdbc=jdbc;this.runs=runs;this.documents=documents;this.audit=audit;this.notices=notices;}
    @SuppressWarnings("unchecked") public static UUID branch(PayrollRunDtos.Detail detail,UUID employee){var dates=(List<Map<String,Object>>)detail.snapshot().sources().get("employmentDates");var row=dates.stream().filter(r->r.get("employee_id").toString().equals(employee.toString())).findFirst().orElseThrow();return UUID.fromString(row.get("branch_id").toString());}
    private static final String META="SELECT id,run_id,employee_id,period_name,currency,net_amount,released_at FROM payroll_payslips ";
    public List<Map<String,Object>> list(UUID tenant,boolean own){return tenants.inScopedTenant(tenant,a->{UUID employee=null;if(own){access.require(tenant,"ess.payroll.payslip.view");employee=ess.own(a).id();}else access.require(tenant,"payroll.payslip.view");return ApiValues.rows(own?jdbc.queryForList(META+"WHERE tenant_id=? AND employee_id=? AND released_at IS NOT NULL ORDER BY period_name DESC,id LIMIT 200",tenant,employee):jdbc.queryForList(META+"WHERE tenant_id=? ORDER BY period_name DESC,id LIMIT 200",tenant));});}
    public List<Map<String,Object>> generate(UUID tenant,UUID runId){return tenants.inScopedTenant(tenant,a->{access.require(tenant,"payroll.payslip.generate");employees.lockTenant(tenant);var detail=runs.finalizedInTransaction(tenant,runId);access.requireScope(a,null,detail.run().legalEntityId());
        for(var employee:detail.snapshot().employees()){
            if(jdbc.queryForObject("SELECT count(*) FROM payroll_payslips WHERE tenant_id=? AND run_id=? AND employee_id=?",Integer.class,tenant,runId,employee.employeeId())>0)continue;
            Map<String,BigDecimal> amounts=new LinkedHashMap<>();Map<String,String> labels=new LinkedHashMap<>();for(var line:employee.calculation().lines()){if(!Set.of("EARNING","DEDUCTION").contains(line.type()))continue;String key=line.type()+":"+line.code();amounts.merge(key,line.amount(),BigDecimal::add);labels.put(key,line.name()+" ("+line.type().toLowerCase(Locale.ROOT)+")");}
            var rows=amounts.entrySet().stream().map(e->new FinancialPdf.Row(labels.get(e.getKey()),e.getValue().setScale(2).toPlainString())).toList();
            var snapshot=detail.snapshot();String currency=snapshot.group().configuration().group().currency();String organization=snapshot.group().name();Object entity=snapshot.sources().get("legalEntity");if(entity instanceof Map<?,?> map&&map.get("name")!=null)organization=map.get("name").toString();
            var totals=List.of(new FinancialPdf.Row("Gross earnings",employee.calculation().gross().setScale(2).toPlainString()),new FinancialPdf.Row("Employee deductions",employee.calculation().deductions().setScale(2).toPlainString()),new FinancialPdf.Row("Net pay",employee.calculation().net().setScale(2).toPlainString()));
            var statement=new FinancialPdf.Statement("Salary payslip",organization,employee.name(),employee.employeeCode(),snapshot.period().fromDate()+" to "+snapshot.period().toDate(),currency,List.of("Eligible days: "+employee.eligibleDays().toPlainString()+" | Payable days: "+employee.payableDays().toPlainString(),"Unpaid days: "+employee.unpaidDays().toPlainString()),rows,totals,Instant.now());
            byte[] bytes;try{bytes=FinancialPdf.render(statement);}catch(IllegalArgumentException ex){throw new ApiException(HttpStatus.CONFLICT,"PAYSLIP_TEMPLATE_REQUIRED",ex.getMessage());}
            UUID branch=branch(detail,employee.employeeId());UUID document=documents.save(a,employee.employeeId(),detail.run().legalEntityId(),branch,"payslip-"+snapshot.period().fromDate()+"-"+employee.employeeCode()+".pdf",bytes);
            UUID id=UUID.randomUUID();jdbc.update("INSERT INTO payroll_payslips(id,tenant_id,run_id,run_version_id,employee_id,legal_entity_id,branch_id,document_id,period_name,currency,net_amount) VALUES(?,?,?,?,?,?,?,?,?,?,?)",id,tenant,runId,detail.revisionId(),employee.employeeId(),detail.run().legalEntityId(),branch,document,detail.run().periodName(),currency,employee.calculation().net());audit.record(a,"payroll.payslip.generated",id);
        }
        return ApiValues.rows(jdbc.queryForList(META+"WHERE tenant_id=? AND run_id=? ORDER BY employee_id",tenant,runId));
    });}
    public void release(UUID tenant,UUID id,String reason){tenants.inScopedTenant(tenant,a->{access.require(tenant,"payroll.payslip.generate");employees.lockTenant(tenant);var rows=jdbc.queryForList("SELECT employee_id,branch_id,legal_entity_id,released_at FROM payroll_payslips WHERE tenant_id=? AND id=?",tenant,id);if(rows.isEmpty())throw new ApiException(HttpStatus.NOT_FOUND,"PAYSLIP_NOT_FOUND","Payslip unavailable.");var row=rows.getFirst();access.requireScope(a,(UUID)row.get("branch_id"),(UUID)row.get("legal_entity_id"));if(row.get("released_at")!=null)return null;
        jdbc.update("UPDATE payroll_payslips SET released_at=now(),release_reason=?,released_by=? WHERE tenant_id=? AND id=?",reason,a.userId(),tenant,id);
        var recipients=jdbc.queryForList("SELECT membership_id FROM employee_user_links WHERE tenant_id=? AND employee_id=? AND status='ACTIVE'",UUID.class,tenant,row.get("employee_id"));for(UUID recipient:recipients)notices.create(tenant,recipient,"payroll.payslip.released","Payslip available","Your released payslip is ready to view.","/self-service/payslips","payslip:"+id+":released:"+recipient);audit.record(a,"payroll.payslip.released",id);return null;
    });}
    public GeneratedDocumentStore.Download download(UUID tenant,UUID id,boolean own){return tenants.inScopedTenant(tenant,a->{UUID employee=null;if(own){access.require(tenant,"ess.payroll.payslip.view");employee=ess.own(a).id();}else{access.require(tenant,"payroll.payslip.view");access.require(tenant,"payroll.payslip.download");}var rows=jdbc.queryForList("SELECT document_id,employee_id,released_at FROM payroll_payslips WHERE tenant_id=? AND id=?",tenant,id);if(rows.isEmpty()||(own&&(!rows.getFirst().get("employee_id").equals(employee)||rows.getFirst().get("released_at")==null)))throw new ApiException(HttpStatus.NOT_FOUND,"PAYSLIP_NOT_FOUND","Payslip unavailable in your authorized scope.");audit.record(a,"payroll.payslip.downloaded",id);return documents.download(tenant,(UUID)rows.getFirst().get("document_id"));});}
}
