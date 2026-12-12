package com.company.hrerp.payroll;

import com.company.hrerp.employee.*;
import com.company.hrerp.identity.authorization.AccessService;
import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import com.company.hrerp.platform.tenant.TenantMembershipRepository.Membership;
import com.company.hrerp.shared.api.ApiValues;
import com.company.hrerp.shared.audit.AuditService;
import com.company.hrerp.shared.exception.ApiException;
import com.company.hrerp.shared.workflow.*;
import com.company.hrerp.payroll.PayrollRunDtos.*;
import java.math.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.*;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;
import static com.company.hrerp.payroll.PayrollConfigurationService.valid;

@Service
public class PayrollRunService implements WorkflowDomain {
    private final TenantTransactions tenants;private final AccessService access;private final JdbcTemplate jdbc;private final JsonMapper json;
    private final EmployeeRepository employees;private final PayrollConfigurationService config;private final WorkflowService workflows;private final AuditService audit;
    public PayrollRunService(TenantTransactions tenants,AccessService access,JdbcTemplate jdbc,JsonMapper json,EmployeeRepository employees,PayrollConfigurationService config,WorkflowService workflows,AuditService audit){this.tenants=tenants;this.access=access;this.jdbc=jdbc;this.json=json;this.employees=employees;this.config=config;this.workflows=workflows;this.audit=audit;}
    private final RowMapper<Run> runMapper=(r,n)->new Run(r.getObject("id",UUID.class),r.getObject("period_id",UUID.class),r.getObject("legal_entity_id",UUID.class),r.getString("period_name"),r.getString("status"),r.getInt("current_revision"),r.getLong("version"),r.getTimestamp("finalized_at")==null?null:r.getTimestamp("finalized_at").toInstant());
    private static final String RUNS="SELECT r.*,p.name period_name FROM payroll_runs r JOIN payroll_periods p ON p.tenant_id=r.tenant_id AND p.id=r.period_id ";
    private Run run(UUID tenant,UUID id){var rows=jdbc.query(RUNS+"WHERE r.tenant_id=? AND r.id=?",runMapper,tenant,id);if(rows.isEmpty())throw new ApiException(HttpStatus.NOT_FOUND,"PAYROLL_NOT_FOUND","Payroll run unavailable in your authorized scope.");return rows.getFirst();}
    public List<Run> list(UUID tenant){return tenants.inScopedTenant(tenant,a->{access.require(tenant,"payroll.run.review");return jdbc.query(RUNS+"WHERE r.tenant_id=? ORDER BY r.created_at DESC,r.id LIMIT 200",runMapper,tenant);});}
    public Detail detail(UUID tenant,UUID id){return tenants.inScopedTenant(tenant,a->{access.require(tenant,"payroll.run.review");return detailInTransaction(tenant,run(tenant,id));});}
    private Detail detailInTransaction(UUID tenant,Run r){
        if(r.currentRevision()==0)return new Detail(r,null,null,null);
        return jdbc.queryForObject("SELECT v.id,v.snapshot,w.id workflow_id FROM payroll_run_versions v LEFT JOIN workflow_instances w ON w.tenant_id=v.tenant_id AND w.resource_id=v.id AND w.domain='PAYROLL_RUN' WHERE v.tenant_id=? AND v.run_id=? AND v.revision=?",(rs,n)->new Detail(r,rs.getObject("id",UUID.class),json.readValue(rs.getString("snapshot"),Snapshot.class),rs.getObject("workflow_id",UUID.class)),tenant,r.id(),r.currentRevision());
    }
    public Detail finalizedInTransaction(UUID tenant,UUID id){Run r=run(tenant,id);valid(r.status().equals("FINALIZED"),"A finalized payroll run is required.");return detailInTransaction(tenant,r);}
    public Run create(UUID tenant,Create in){return tenants.inScopedTenant(tenant,a->{access.require(tenant,"payroll.run.create");access.require(tenant,"payroll.run.review");employees.lockTenant(tenant);var prior=jdbc.query(RUNS+"WHERE r.tenant_id=? AND r.request_key=?",runMapper,tenant,in.requestKey());if(!prior.isEmpty()){valid(prior.getFirst().periodId().equals(in.periodId()),"Request key already identifies a different payroll period.");return prior.getFirst();}var p=config.period(tenant,in.periodId());access.requireScope(a,null,p.legalEntityId());valid(jdbc.queryForObject("SELECT count(*) FROM payroll_runs WHERE tenant_id=? AND period_id=?",Integer.class,tenant,p.id())==0,"A payroll run already exists for this period.");UUID id=UUID.randomUUID();jdbc.update("INSERT INTO payroll_runs(id,tenant_id,period_id,legal_entity_id,request_key,status,created_by) VALUES(?,?,?,?,?,'DRAFT',?)",id,tenant,p.id(),p.legalEntityId(),in.requestKey(),a.userId());audit.record(a,"payroll.run.created",id);return run(tenant,id);});}
    private List<Map<String,Object>> rows(String sql,Object... args){return ApiValues.rows(jdbc.queryForList(sql,args));}
    private UUID uuid(Map<String,Object> r,String key){Object v=r.get(key);return v==null?null:UUID.fromString(v.toString());}
    private LocalDate date(Map<String,Object> r,String key){return LocalDate.parse(r.get(key).toString());}
    private BigDecimal decimal(Object value){return value==null?BigDecimal.ZERO:new BigDecimal(value.toString());}
    private Map<String,Object> sources(UUID tenant,PayrollDtos.Period p){
        var eligible=rows("""
          SELECT e.id employee_id,e.display_name,e.employee_code,e.version employee_version,day::date work_date,
            em.id employment_id,em.legal_entity_id,em.employee_category_id,ea.id assignment_id,ea.branch_id,ea.department_id,ea.designation_id
          FROM generate_series(?::date,?::date,'1 day'::interval) day
          JOIN employee_employments em ON em.tenant_id=? AND em.legal_entity_id=? AND em.effective_from<=day::date AND (em.effective_to IS NULL OR em.effective_to>=day::date)
            AND em.date_of_joining<=day::date AND em.employment_status IN('ACTIVE','NOTICE_PERIOD')
          JOIN employees e ON e.tenant_id=em.tenant_id AND e.id=em.employee_id AND e.record_status<>'DRAFT'
          LEFT JOIN employee_assignments ea ON ea.tenant_id=em.tenant_id AND ea.employment_id=em.id AND ea.effective_from<=day::date AND (ea.effective_to IS NULL OR ea.effective_to>=day::date)
          ORDER BY e.id,day,em.id,ea.id LIMIT 5001
          """,p.fromDate(),p.toDate(),tenant,p.legalEntityId());
        valid(eligible.size()<=5000,"Payroll processing is limited to 5,000 eligible employee dates per run in this release. Split payroll groups or use a later volume-enabled release.");
        var salaries=rows("SELECT id,employee_id,group_id,group_version_id,structure_version_id,branch_id,from_date,to_date,component_values::text,status FROM employee_salary_assignments WHERE tenant_id=? AND legal_entity_id=? AND status IN('PENDING','APPROVED') AND from_date<=? AND to_date>=? ORDER BY employee_id,from_date,id",tenant,p.legalEntityId(),p.toDate(),p.fromDate());
        var attendance=rows("""
          SELECT s.id schedule_id,s.employee_id,s.work_date,s.branch_id,s.department_id,s.day_type,s.employment_id,s.employee_assignment_id,
            ap.id attendance_period_id,ap.version attendance_period_version,ap.status period_status,sp.record_id,r.attendance_status,r.calculation::text calculation
          FROM employee_shift_occurrences s
          LEFT JOIN attendance_periods ap ON ap.tenant_id=s.tenant_id AND ap.legal_entity_id=s.legal_entity_id AND s.work_date BETWEEN ap.from_date AND ap.to_date
          LEFT JOIN attendance_period_snapshots sp ON sp.tenant_id=ap.tenant_id AND sp.period_id=ap.id AND sp.period_version=ap.version AND sp.schedule_id=s.id
          LEFT JOIN attendance_daily_records r ON r.tenant_id=sp.tenant_id AND r.id=sp.record_id
          WHERE s.tenant_id=? AND s.legal_entity_id=? AND s.work_date BETWEEN ? AND ? AND s.status='ACTIVE' ORDER BY s.employee_id,s.work_date,s.id,ap.id
          """,tenant,p.legalEntityId(),p.fromDate(),p.toDate());
        var leave=rows("SELECT r.id,r.employee_id,r.status,r.version,d.schedule_id,d.work_date,d.units,t.paid FROM leave_requests r JOIN leave_request_days d ON d.tenant_id=r.tenant_id AND d.request_id=r.id JOIN leave_types t ON t.tenant_id=r.tenant_id AND t.id=r.leave_type_id WHERE r.tenant_id=? AND r.legal_entity_id=? AND d.work_date BETWEEN ? AND ? AND r.status IN('APPROVED','PENDING_APPROVAL') ORDER BY r.employee_id,d.work_date,r.id",tenant,p.legalEntityId(),p.fromDate(),p.toDate());
        var overtime=rows("SELECT a.id,a.schedule_id,a.record_id,a.approved_minutes,a.compensation,s.employee_id,s.work_date FROM overtime_approved_records a JOIN employee_shift_occurrences s ON s.tenant_id=a.tenant_id AND s.id=a.schedule_id WHERE a.tenant_id=? AND s.legal_entity_id=? AND s.work_date BETWEEN ? AND ? ORDER BY s.employee_id,s.work_date,a.id",tenant,p.legalEntityId(),p.fromDate(),p.toDate());
        var inputs=rows("SELECT id,employee_id,component_version_id,amount,status FROM payroll_inputs WHERE tenant_id=? AND period_id=? ORDER BY employee_id,id",tenant,p.id());
        Map<String,Object> source=new LinkedHashMap<>();var entity=rows("SELECT id,name,country FROM legal_entities WHERE tenant_id=? AND id=?",tenant,p.legalEntityId());valid(entity.size()==1,"Payroll legal entity is unavailable.");source.put("legalEntity",entity.getFirst());source.put("employmentDates",eligible);source.put("salaryAssignments",salaries);source.put("attendance",attendance);source.put("leave",leave);source.put("overtime",overtime);source.put("inputs",inputs);return source;
    }
    @SuppressWarnings("unchecked") private List<Map<String,Object>> part(Map<String,Object> source,String key){return (List<Map<String,Object>>)source.get(key);}
    private void exception(List<ExceptionItem> ex,UUID employee,LocalDate day,String code,String message){ex.add(new ExceptionItem("BLOCKER",employee,day,code,message));}
    private boolean covers(Map<String,Object> r,LocalDate day){return !date(r,"from_date").isAfter(day)&&!date(r,"to_date").isBefore(day);}
    private Snapshot calculate(UUID tenant,PayrollDtos.Period p,PayrollDtos.Definition group,Map<String,Object> source){
        List<ExceptionItem> exceptions=new ArrayList<>();List<EmployeeResult> output=new ArrayList<>();Map<UUID,List<Map<String,Object>>> dates=new LinkedHashMap<>();for(var row:part(source,"employmentDates"))dates.computeIfAbsent(uuid(row,"employee_id"),k->new ArrayList<>()).add(row);
        if(group.configuration().group().statutoryStatus().equals("UNVERIFIED"))exception(exceptions,null,null,"STATUTORY_UNVERIFIED","Statutory applicability and calculations have not been verified for this payroll group.");
        BigDecimal totalGross=BigDecimal.ZERO,totalDeductions=BigDecimal.ZERO,totalNet=BigDecimal.ZERO,totalCost=BigDecimal.ZERO;
        for(var employeeDates:dates.entrySet()){
            UUID employee=employeeDates.getKey();List<Map<String,Object>> employeeSalaries=part(source,"salaryAssignments").stream().filter(r->employee.equals(uuid(r,"employee_id"))).toList();
            // Employees assigned solely to other groups belong to those groups' runs.
            if(!employeeSalaries.isEmpty()&&employeeSalaries.stream().noneMatch(s->p.groupId().equals(uuid(s,"group_id"))))continue;
            BigDecimal eligible=BigDecimal.ZERO,payable=BigDecimal.ZERO,unpaid=BigDecimal.ZERO;Map<UUID,BigDecimal> salaryDays=new LinkedHashMap<>();Set<LocalDate> seen=new HashSet<>();
            List<Map<String,Object>> attendance=part(source,"attendance").stream().filter(r->employee.equals(uuid(r,"employee_id"))).toList();
            BigDecimal divisor=group.configuration().group().divisor().equals("CALENDAR_DAYS")?BigDecimal.valueOf(p.fromDate().lengthOfMonth()):BigDecimal.valueOf(attendance.stream().filter(r->Set.of("WORKING","HALF_HOLIDAY").contains(r.get("day_type"))).count());
            if(divisor.signum()==0){exception(exceptions,employee,null,"NO_DIVISOR","No scheduled working days are available for the configured divisor.");continue;}
            for(var employment:employeeDates.getValue()){
                LocalDate day=date(employment,"work_date");if(!seen.add(day)){exception(exceptions,employee,day,"EMPLOYMENT_CONFLICT","Multiple dated employment or organization records overlap.");continue;}
                if(uuid(employment,"assignment_id")==null){exception(exceptions,employee,day,"ASSIGNMENT_MISSING","Dated organization assignment is missing.");continue;}
                var salary=employeeSalaries.stream().filter(s->covers(s,day)&&s.get("status").equals("APPROVED")).toList();
                if(salary.size()!=1){exception(exceptions,employee,day,"SALARY_MISSING_OR_CONFLICTING","Exactly one approved salary assignment is required for every eligible date.");continue;}
                Map<String,Object> s=salary.getFirst();if(!p.groupId().equals(uuid(s,"group_id")))continue;
                if(!uuid(s,"branch_id").equals(uuid(employment,"branch_id"))){exception(exceptions,employee,day,"SALARY_TRANSFER_CONFLICT","Salary assignment must be split at the dated branch transfer.");continue;}
                var records=attendance.stream().filter(r->date(r,"work_date").equals(day)).toList();if(records.size()!=1){exception(exceptions,employee,day,"ATTENDANCE_MISSING_OR_CONFLICTING","Exactly one resolved schedule and finalized record is required.");continue;}
                var record=records.getFirst();if(!"FINALIZED".equals(record.get("period_status"))||record.get("record_id")==null){exception(exceptions,employee,day,"ATTENDANCE_NOT_FINALIZED","Finalize attendance before calculating payroll.");continue;}
                if(!Objects.equals(uuid(employment,"employment_id"),uuid(record,"employment_id"))||!Objects.equals(uuid(employment,"assignment_id"),uuid(record,"employee_assignment_id"))){exception(exceptions,employee,day,"ATTENDANCE_EMPLOYMENT_CHANGED","Employment changed after attendance was finalized. Correct the source through attendance controls.");continue;}
                var leaves=part(source,"leave").stream().filter(l->employee.equals(uuid(l,"employee_id"))&&date(l,"work_date").equals(day)).toList();
                if(leaves.stream().anyMatch(l->l.get("status").equals("PENDING_APPROVAL"))){exception(exceptions,employee,day,"LEAVE_PENDING","Resolve pending leave before payroll.");continue;}
                var approved=leaves.stream().filter(l->l.get("status").equals("APPROVED")).toList();
                BigDecimal leaveUnits=approved.stream().map(l->decimal(l.get("units"))).reduce(BigDecimal.ZERO,BigDecimal::add),unpaidUnits=approved.stream().filter(l->Boolean.FALSE.equals(l.get("paid"))).map(l->decimal(l.get("units"))).reduce(BigDecimal.ZERO,BigDecimal::add);
                var calc=json.readValue(record.get("calculation").toString(),com.company.hrerp.time.TimeDtos.Calculation.class);
                var currentLeave=approved.stream().filter(l->decimal(l.get("units")).signum()>0).map(l->uuid(l,"id")).collect(java.util.stream.Collectors.toSet());var frozenLeave=calc.leave().stream().map(com.company.hrerp.time.TimeDtos.LeaveLink::requestId).collect(java.util.stream.Collectors.toSet());
                if(!currentLeave.equals(frozenLeave)){exception(exceptions,employee,day,"LEAVE_CHANGED","Approved leave differs from the finalized attendance calculation.");continue;}
                if(calc.exceptions().stream().anyMatch(e->Set.of("MISSING_IN","MISSING_OUT","UNKNOWN_DIRECTION","INVALID_INTERVAL","LEAVE_WORK_CONFLICT","EMPLOYMENT_CONFLICT","ASSIGNMENT_CONFLICT").contains(e))){exception(exceptions,employee,day,"UNRESOLVED_ATTENDANCE","Finalized attendance contains an unresolved work or punch conflict.");continue;}
                try{BigDecimal loss=PayrollAttendance.unpaid(record.get("attendance_status").toString(),leaveUnits,unpaidUnits);boolean working=Set.of("WORKING","HALF_HOLIDAY").contains(record.get("day_type"));if(group.configuration().group().divisor().equals("SCHEDULED_WORK_DAYS")&&!working)continue;BigDecimal paid=BigDecimal.ONE.subtract(loss);eligible=eligible.add(BigDecimal.ONE);payable=payable.add(paid);unpaid=unpaid.add(loss);salaryDays.merge(uuid(s,"id"),paid,BigDecimal::add);}catch(IllegalArgumentException ex){exception(exceptions,employee,day,"UNRESOLVED_ATTENDANCE",ex.getMessage());}
            }
            var inputs=part(source,"inputs").stream().filter(i->employee.equals(uuid(i,"employee_id"))).toList();if(inputs.stream().anyMatch(i->i.get("status").equals("PENDING")))exception(exceptions,employee,null,"INPUT_PENDING","Resolve pending payroll inputs before calculation.");
            if(part(source,"overtime").stream().anyMatch(o->employee.equals(uuid(o,"employee_id"))&&o.get("compensation").equals("OVERTIME")))exception(exceptions,employee,null,"OVERTIME_PRICING_REQUIRED","Approved overtime requires a verified configured monetary pricing adapter; this release does not price it automatically.");
            Set<UUID> appliedInputs=new HashSet<>();List<SalaryCalculator.Line> combined=new ArrayList<>();BigDecimal gross=BigDecimal.ZERO,deductions=BigDecimal.ZERO,employer=BigDecimal.ZERO;int segment=0;
            for(var paidDays:salaryDays.entrySet()){
                Map<String,Object> salary=employeeSalaries.stream().filter(s->paidDays.getKey().equals(uuid(s,"id"))).findFirst().orElseThrow();PayrollDtos.Definition structure=config.version(tenant,uuid(salary,"structure_version_id"),"STRUCTURE");
                Map<String,BigDecimal> overrides=new LinkedHashMap<>();json.readTree(salary.get("component_values").toString()).properties().forEach(v->overrides.put(v.getKey(),new BigDecimal(v.getValue().asText())));
                var entries=config.entries(tenant,structure.configuration().structure());if(salaryDays.size()>1&&entries.stream().anyMatch(e->e.rule().method().equals("FIXED")&&!e.rule().prorate())){exception(exceptions,employee,null,"SALARY_SEGMENT_RULE_REQUIRED","Non-prorated fixed components across salary changes require an explicit segment-allocation rule.");continue;}Map<String,BigDecimal> manual=new LinkedHashMap<>();for(var input:inputs){if(!input.get("status").equals("APPROVED")||appliedInputs.contains(uuid(input,"id")))continue;var match=entries.stream().filter(e->e.componentVersionId().equals(uuid(input,"component_version_id"))&&e.rule().method().equals("MANUAL")).findFirst();if(match.isPresent()){manual.merge(match.get().code(),decimal(input.get("amount")),BigDecimal::add);appliedInputs.add(uuid(input,"id"));}}
                try{var result=SalaryCalculator.calculate(entries,overrides,manual,paidDays.getValue().divide(divisor,12,RoundingMode.HALF_EVEN),RoundingMode.valueOf(group.configuration().group().rounding()));combined.addAll(result.lines());gross=gross.add(result.gross());deductions=deductions.add(result.deductions());employer=employer.add(result.employerContributions());}catch(IllegalArgumentException ex){exception(exceptions,employee,null,"CALCULATION_INVALID",ex.getMessage());}segment++;
            }
            if(inputs.stream().anyMatch(i->i.get("status").equals("APPROVED")&&!appliedInputs.contains(uuid(i,"id"))))exception(exceptions,employee,null,"INPUT_COMPONENT_MISSING","An approved input has no matching component version in the salary segments.");BigDecimal net=gross.subtract(deductions);if(net.signum()<0)exception(exceptions,employee,null,"NEGATIVE_NET_PAY","Employee deductions exceed earnings.");
            var first=employeeDates.getValue().getFirst();output.add(new EmployeeResult(employee,first.get("display_name").toString(),first.get("employee_code").toString(),eligible,payable,unpaid,List.copyOf(salaryDays.keySet()),new SalaryCalculator.Result(combined,gross,deductions,net,employer,gross.add(employer))));totalGross=totalGross.add(gross);totalDeductions=totalDeductions.add(deductions);totalNet=totalNet.add(net);totalCost=totalCost.add(gross).add(employer);
        }
        Set<UUID> outputEmployees=output.stream().map(EmployeeResult::employeeId).collect(java.util.stream.Collectors.toSet());if(part(source,"inputs").stream().anyMatch(i->i.get("status").equals("APPROVED")&&!outputEmployees.contains(uuid(i,"employee_id"))))exception(exceptions,null,null,"INPUT_EMPLOYEE_MISSING","An approved input belongs to an employee not resolved in this payroll run.");if(output.isEmpty())exception(exceptions,null,null,"NO_EMPLOYEES","No eligible employees were resolved for this payroll group.");
        return new Snapshot("monthly-1",p,group,List.copyOf(output),List.copyOf(exceptions),source,totalGross,totalDeductions,totalNet,totalCost);
    }
    private String hash(Object value){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.writeValueAsString(value).getBytes(StandardCharsets.UTF_8)));}catch(NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}}
    public Detail calculate(UUID tenant,UUID id,Command in){return tenants.inScopedTenant(tenant,a->{access.require(tenant,"payroll.run.calculate");access.require(tenant,"payroll.run.review");access.require(tenant,"employee.profile.view");employees.lockTenant(tenant);Run r=run(tenant,id);valid(r.version()==in.version()&&!Set.of("PENDING","FINALIZED").contains(r.status()),"Payroll changed, is pending approval or is finalized.");var p=config.period(tenant,r.periodId());var group=config.version(tenant,p.groupVersionId(),"GROUP");Map<String,Object> source=sources(tenant,p);Snapshot snapshot=calculate(tenant,p,group,source);String hash=hash(source);
        if(r.currentRevision()>0){String prior=jdbc.queryForObject("SELECT source_hash FROM payroll_run_versions WHERE tenant_id=? AND run_id=? AND revision=?",String.class,tenant,id,r.currentRevision());if(hash.equals(prior)&&!r.status().equals("REJECTED"))return detailInTransaction(tenant,r);}
        UUID revision=UUID.randomUUID();jdbc.update("INSERT INTO payroll_run_versions(id,tenant_id,run_id,revision,source_hash,snapshot,created_by) VALUES(?,?,?,?,?,?::jsonb,?)",revision,tenant,id,r.currentRevision()+1,hash,json.writeValueAsString(snapshot),a.userId());jdbc.update("UPDATE payroll_runs SET status='CALCULATED',current_revision=current_revision+1,version=version+1 WHERE tenant_id=? AND id=?",tenant,id);audit.record(a,"payroll.run.calculated",id);return detailInTransaction(tenant,run(tenant,id));
    });}
    private void unchanged(UUID tenant,Detail detail){String expected=jdbc.queryForObject("SELECT source_hash FROM payroll_run_versions WHERE tenant_id=? AND id=?",String.class,tenant,detail.revisionId());valid(expected.equals(hash(sources(tenant,detail.snapshot().period()))),"Payroll source data changed. Recalculate and obtain a new approval before finalizing.");}
    public Detail submit(UUID tenant,UUID id,Command in){return tenants.inScopedTenant(tenant,a->{access.require(tenant,"payroll.run.create");access.require(tenant,"payroll.run.calculate");access.require(tenant,"payroll.run.review");employees.lockTenant(tenant);Run r=run(tenant,id);valid(r.version()==in.version()&&r.status().equals("CALCULATED"),"Only the current calculated payroll can be submitted.");Detail d=detailInTransaction(tenant,r);valid(d.snapshot().exceptions().stream().noneMatch(e->e.severity().equals("BLOCKER")),"Resolve all payroll blockers before submission.");unchanged(tenant,d);workflows.open(a,d.snapshot().group().configuration().group().runApprovalRouteVersionId(),"PAYROLL_RUN",d.revisionId(),null,null,r.legalEntityId(),"Payroll · "+r.periodName(),d.snapshot().period().toDate());jdbc.update("UPDATE payroll_runs SET status='PENDING',version=version+1 WHERE tenant_id=? AND id=?",tenant,id);audit.record(a,"payroll.run.submitted",id);return detailInTransaction(tenant,run(tenant,id));});}
    public Detail finalizeRun(UUID tenant,UUID id,Command in){return tenants.inScopedTenant(tenant,a->{access.require(tenant,"payroll.run.finalize");access.require(tenant,"payroll.run.calculate");access.require(tenant,"payroll.run.review");employees.lockTenant(tenant);Run r=run(tenant,id);valid(r.version()==in.version()&&r.status().equals("APPROVED"),"Only the current independently approved run may be finalized.");Detail d=detailInTransaction(tenant,r);valid(d.snapshot().exceptions().isEmpty(),"Resolve all payroll exceptions.");unchanged(tenant,d);jdbc.update("UPDATE payroll_inputs SET consumed_run_id=? WHERE tenant_id=? AND period_id=? AND status='APPROVED' AND consumed_run_id IS NULL",id,tenant,r.periodId());jdbc.update("UPDATE payroll_runs SET status='FINALIZED',version=version+1,finalized_at=now() WHERE tenant_id=? AND id=?",tenant,id);audit.record(a,"payroll.run.finalized",id);return detailInTransaction(tenant,run(tenant,id));});}
    @Override public boolean supports(String domain){return domain.equals("PAYROLL_RUN");}
    @Override public void authorizeDecision(Membership actor,String domain,UUID resource){access.require(actor.tenantId(),"payroll.run.approve");access.require(actor.tenantId(),"payroll.run.review");}
    @Override public Object context(Membership a,String domain,UUID resource){access.require(a.tenantId(),"payroll.run.review");UUID id=jdbc.queryForObject("SELECT run_id FROM payroll_run_versions WHERE tenant_id=? AND id=?",UUID.class,a.tenantId(),resource);Detail d=detailInTransaction(a.tenantId(),run(a.tenantId(),id));valid(resource.equals(d.revisionId()),"This approval refers to an older calculation.");return Map.of("payroll",d);}
    @Override public void decided(Membership a,String domain,UUID resource,boolean approved){access.require(a.tenantId(),"payroll.run.approve");access.require(a.tenantId(),"payroll.run.review");UUID id=jdbc.queryForObject("SELECT run_id FROM payroll_run_versions WHERE tenant_id=? AND id=?",UUID.class,a.tenantId(),resource);Run r=run(a.tenantId(),id);Detail d=detailInTransaction(a.tenantId(),r);valid(resource.equals(d.revisionId())&&r.status().equals("PENDING"),"This payroll revision is no longer awaiting approval.");jdbc.update("UPDATE payroll_runs SET status=?,version=version+1 WHERE tenant_id=? AND id=?",approved?"APPROVED":"REJECTED",a.tenantId(),id);audit.record(a,approved?"payroll.run.approved":"payroll.run.rejected",id);}
}


