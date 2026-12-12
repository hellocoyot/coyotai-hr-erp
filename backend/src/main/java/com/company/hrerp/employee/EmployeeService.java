package com.company.hrerp.employee;

import com.company.hrerp.employee.EmployeeDtos.*;
import com.company.hrerp.identity.authorization.AccessService;
import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import com.company.hrerp.platform.tenant.TenantMembershipRepository.Membership;
import com.company.hrerp.shared.audit.AuditService;
import com.company.hrerp.shared.exception.ApiException;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

@Service
public class EmployeeService {
    private final TenantTransactions tenants;
    private final AccessService access;
    private final EmployeeRepository employees;
    private final JdbcTemplate jdbc;
    private final AuditService audit;
    private final JsonMapper json;
    public EmployeeService(TenantTransactions tenants,AccessService access,EmployeeRepository employees,
            JdbcTemplate jdbc,AuditService audit,JsonMapper json){
        this.tenants=tenants;this.access=access;this.employees=employees;this.jdbc=jdbc;this.audit=audit;this.json=json;
    }
    public Page<Employee> list(UUID tenant,Filter filter){return tenants.inScopedTenant(tenant,m->{
        access.require(tenant,"employee.profile.view");Page<Employee> page=employees.page(m,filter);
        boolean employmentVisible=access.has(tenant,"employee.employment.view");
        return new Page<>(page.items().stream().map(e->visible(e,employmentVisible)).toList(),page.total(),page.page(),page.size());});}
    public Summary summary(UUID tenant){return tenants.inScopedTenant(tenant,m->{
        access.require(tenant,"employee.profile.view");return employees.summary(m);});}
    public Employee get(UUID tenant,UUID id){return tenants.inScopedTenant(tenant,m->{
        access.require(tenant,"employee.profile.view");return response(m,id);});}
    public Employee employmentView(UUID tenant,UUID id){return tenants.inScopedTenant(tenant,m->{
        access.require(tenant,"employee.employment.view");return required(m,id);});}
    public Employee create(UUID tenant,Registration body){return tenants.inScopedTenant(tenant,m->{
        access.require(tenant,"employee.profile.create");access.require(tenant,"employee.profile.view");
        employees.lockTenant(tenant);
        var prior=jdbc.queryForList("SELECT id FROM employees WHERE tenant_id=? AND registration_key=?",UUID.class,tenant,body.requestKey());
        if(!prior.isEmpty()) return response(m,prior.getFirst());
        if(body.draft() && !m.accessScope().equals("TENANT")) throw invalid("Draft registration currently requires tenant-wide scope.");
        if(!body.draft()) {
            access.require(tenant,"employee.employment.update");
            if(body.employment()==null)throw invalid("Employment details are required before creating an employee.");
            validateEmployment(m,null,body.employment());
        }
        UUID id=UUID.randomUUID();
        String code=nextCode(tenant,body.manualCode());
        Basic b=body.basic();
        jdbc.update("""
            INSERT INTO employees(id,tenant_id,registration_key,employee_code,first_name,middle_name,last_name,display_name,
              work_email,work_phone,record_status) VALUES(?,?,?,?,?,?,?,?,?,?,?)
            """,id,tenant,body.requestKey(),code,b.firstName().trim(),b.middleName(),b.lastName().trim(),displayName(b),
                blank(b.workEmail()),blank(b.workPhone()),body.draft()?"DRAFT":"ACTIVE");
        if(body.personal()!=null || (body.addresses()!=null&&!body.addresses().isEmpty()) || (body.contacts()!=null&&!body.contacts().isEmpty())) {
            access.require(tenant,"employee.personal.update");
            savePersonal(tenant,id,body.personal(),body.addresses(),body.contacts());
        }
        if(!body.draft()) {
            writeEmployment(m,id,body.employment(),body.employment().joiningDate());
            history(m,id,"JOINED",null,required(m,id),body.employment().joiningDate(),"Initial registration");
        } else if(body.draftEmployment()!=null) {
            Set<String> fields=Set.of("legalEntityId","branchId","departmentId","designationId","jobGradeId","workLocationId","employmentTypeId","employeeCategoryId","reportingManagerId","joiningDate","status","probationStatus","probationEndDate","confirmationDate");
            if(!fields.containsAll(body.draftEmployment().keySet()))throw invalid("Unsupported draft fields.");
            jdbc.update("INSERT INTO employee_registration_drafts(tenant_id,employee_id,employment_fields) VALUES(?,?,?::jsonb)",tenant,id,json.writeValueAsString(body.draftEmployment()));
        }
        audit.record(m,body.draft()?"employee.draft.created":"employee.created",id);
        return response(m,id);
    });}
    public Employee basic(UUID tenant,UUID id,BasicChange body){return tenants.inScopedTenant(tenant,m->{
        access.require(tenant,"employee.profile.update");employees.lockTenant(tenant);required(m,id);bump(tenant,id,body.version());
        Basic b=body.basic();jdbc.update("""
            UPDATE employees SET first_name=?,middle_name=?,last_name=?,display_name=?,work_email=?,work_phone=?
            WHERE tenant_id=? AND id=?
            """,b.firstName().trim(),b.middleName(),b.lastName().trim(),displayName(b),blank(b.workEmail()),blank(b.workPhone()),tenant,id);
        audit.record(m,"employee.profile.updated",id);return response(m,id);
    });}
    public PersonalView personal(UUID tenant,UUID id){return tenants.inScopedTenant(tenant,m->{
        access.require(tenant,"employee.personal.view");Employee e=required(m,id);
        return readPersonal(m,id,e.version());
    });}
    PersonalView readPersonal(Membership m,UUID id,long version){
        UUID tenant=m.tenantId();
        var values=jdbc.query("SELECT * FROM employee_personal_details WHERE tenant_id=? AND employee_id=?",(r,n)->
            new Personal(r.getObject("date_of_birth",LocalDate.class),r.getString("gender"),r.getString("personal_email"),
                r.getString("mobile_number"),r.getString("alternate_mobile"),r.getString("blood_group"),r.getString("marital_status"),
                r.getString("nationality"),r.getString("qualification"),(Integer)r.getObject("previous_experience_months"),r.getString("previous_employer")),tenant,id);
        var addresses=jdbc.query("SELECT * FROM employee_addresses WHERE tenant_id=? AND employee_id=? ORDER BY address_type",(r,n)->
            new Address(r.getString("address_type"),r.getString("line1"),r.getString("line2"),r.getString("city"),r.getString("state"),r.getString("postal_code"),r.getString("country")),tenant,id);
        var contacts=jdbc.query("SELECT * FROM employee_emergency_contacts WHERE tenant_id=? AND employee_id=? ORDER BY is_primary DESC,id",(r,n)->
            new Contact(r.getString("contact_name"),r.getString("relationship"),r.getString("mobile_number"),r.getString("alternate_number"),r.getBoolean("is_primary")),tenant,id);
        audit.record(m,"employee.personal.viewed",id);
        return new PersonalView(values.isEmpty()?null:values.getFirst(),addresses,contacts,version);
    }
    public Employee personal(UUID tenant,UUID id,PersonalChange body){return tenants.inScopedTenant(tenant,m->{
        access.require(tenant,"employee.personal.update");employees.lockTenant(tenant);required(m,id);bump(tenant,id,body.version());
        savePersonal(tenant,id,body.personal(),body.addresses(),body.contacts());audit.record(m,"employee.personal.updated",id);return response(m,id);
    });}
    public Employee publish(UUID tenant,UUID id,Publish body){return tenants.inScopedTenant(tenant,m->{
        access.require(tenant,"employee.profile.update");access.require(tenant,"employee.employment.update");
        employees.lockTenant(tenant);Employee e=required(m,id);
        if(!e.recordStatus().equals("DRAFT"))throw invalid("Only drafts can be published.");
        validateEmployment(m,id,body.employment());bump(tenant,id,body.version());
        jdbc.update("UPDATE employees SET record_status='ACTIVE' WHERE tenant_id=? AND id=?",tenant,id);
        writeEmployment(m,id,body.employment(),body.employment().joiningDate());
        history(m,id,"JOINED",null,required(m,id),body.employment().joiningDate(),"Published registration draft");
        jdbc.update("DELETE FROM employee_registration_drafts WHERE tenant_id=? AND employee_id=?",tenant,id);
        audit.record(m,"employee.draft.published",id);return response(m,id);
    });}
    @SuppressWarnings("unchecked")
    public Map<String,String> draftEmployment(UUID tenant,UUID id){return tenants.inScopedTenant(tenant,m->{
        access.require(tenant,"employee.profile.view");Employee e=required(m,id);
        if(!e.recordStatus().equals("DRAFT"))throw invalid("This employee is not a draft.");
        var values=jdbc.queryForList("SELECT employment_fields::text FROM employee_registration_drafts WHERE tenant_id=? AND employee_id=?",String.class,tenant,id);
        return values.isEmpty()?Map.of():(Map<String,String>)json.readValue(values.getFirst(),Map.class);
    });}
    public Employee employment(UUID tenant,UUID id,EmploymentChange body){return tenants.inScopedTenant(tenant,m->{
        access.require(tenant,"employee.employment.update");employees.lockTenant(tenant);Employee before=required(m,id);
        if(before.recordStatus().equals("DRAFT"))throw invalid("Publish the draft before changing employment.");
        if(!body.effectiveDate().isAfter(before.effectiveFrom()) || body.effectiveDate().isAfter(LocalDate.now(ZoneOffset.UTC)))
            throw invalid("The effective date must follow the current assignment and cannot be in the future.");
        if(!before.joiningDate().equals(body.employment().joiningDate()))throw invalid("Joining date corrections require a separate audited correction operation.");
        validateTransition(before.employmentStatus(),body.employment().status());
        if("CONFIRMED".equals(before.probationStatus()) && !"CONFIRMED".equals(body.employment().probationStatus()))
            throw invalid("A finalized confirmation requires an audited correction operation before reversal.");
        validateEmployment(m,id,body.employment());bump(tenant,id,body.version());
        jdbc.update("UPDATE employee_assignments SET effective_to=? WHERE tenant_id=? AND employee_id=? AND effective_to IS NULL",body.effectiveDate().minusDays(1),tenant,id);
        jdbc.update("UPDATE employee_employments SET effective_to=? WHERE tenant_id=? AND employee_id=? AND effective_to IS NULL",body.effectiveDate().minusDays(1),tenant,id);
        writeEmployment(m,id,body.employment(),body.effectiveDate());
        history(m,id,"EMPLOYMENT_CHANGED",before,required(m,id),body.effectiveDate(),body.reason());
        audit.record(m,"employee.employment.updated",id);return response(m,id);
    });}
    public Employee recordStatus(UUID tenant,UUID id,RecordStatus body){return tenants.inScopedTenant(tenant,m->{
        access.require(tenant,"employee.profile.deactivate");access.require(tenant,"employee.employment.update");
        employees.lockTenant(tenant);Employee before=required(m,id);
        if(before.recordStatus().equals("DRAFT"))throw invalid("Drafts cannot be activated through record status changes.");
        if(body.status().equals("INACTIVE") && hasReports(tenant,id))throw invalid("Reassign active direct reports before deactivating this employee.");
        bump(tenant,id,body.version());jdbc.update("UPDATE employees SET record_status=? WHERE tenant_id=? AND id=?",body.status(),tenant,id);
        history(m,id,"RECORD_STATUS_CHANGED",Map.of("recordStatus",before.recordStatus()),Map.of("recordStatus",body.status()),LocalDate.now(ZoneOffset.UTC),body.reason());
        audit.record(m,"employee.record-status.updated",id);return response(m,id);
    });}
    public List<History> history(UUID tenant,UUID id){return tenants.inScopedTenant(tenant,m->{
        access.require(tenant,"employee.history.view");required(m,id);
        return jdbc.query("SELECT * FROM employee_history WHERE tenant_id=? AND employee_id=? ORDER BY created_at DESC,id DESC LIMIT 500",(r,n)->
            new History(r.getObject("id",UUID.class),r.getString("event_type"),r.getString("previous_value"),r.getString("new_value"),
                r.getObject("effective_date",LocalDate.class),r.getString("reason"),r.getObject("changed_by",UUID.class),r.getTimestamp("created_at").toInstant()),tenant,id);
    });}
    public CodeSettings codeSettings(UUID tenant){return tenants.inScopedTenant(tenant,m->{
        access.require(tenant,"employee.profile.create");return settings(tenant);});}
    public CodeSettings codeSettings(UUID tenant,CodeSettings body){return tenants.inTenant(tenant,m->{
        access.require(tenant,"configuration.manage");employees.lockTenant(tenant);
        jdbc.update("INSERT INTO employee_code_settings(tenant_id,prefix,padding,manual_allowed) VALUES(?,?,?,?) ON CONFLICT(tenant_id) DO UPDATE SET prefix=excluded.prefix,padding=excluded.padding,manual_allowed=excluded.manual_allowed",tenant,body.prefix(),body.padding(),body.manualAllowed());
        audit.record(m,"employee.code-settings.updated",tenant);return body;
    });}
    public Page<Employee> report(UUID tenant,Filter filter){return tenants.inScopedTenant(tenant,m->{
        access.require(tenant,"employee.report.view");access.require(tenant,"employee.profile.view");Page<Employee> page=employees.page(m,filter);
        boolean employmentVisible=access.has(tenant,"employee.employment.view");
        return new Page<>(page.items().stream().map(e->visible(e,employmentVisible)).toList(),page.total(),page.page(),page.size());});}
    public String export(UUID tenant,Filter filter){return tenants.inScopedTenant(tenant,m->{
        access.require(tenant,"employee.export.execute");access.require(tenant,"employee.report.view");access.require(tenant,"employee.profile.view");
        StringBuilder csv=new StringBuilder("Employee code,Name,Legal entity,Branch,Department,Designation,Employment type,Joining date,Status\r\n");
        int page=0;long written=0;Page<Employee> batch;
        do {
            batch=employees.page(m,new Filter(filter.search(),filter.legalEntityId(),filter.branchId(),filter.departmentId(),filter.designationId(),filter.employmentTypeId(),filter.status(),filter.recordStatus(),filter.joinedFrom(),filter.joinedTo(),page++,100,filter.sort(),filter.direction()));
            if(batch.total()>10000)throw invalid("Narrow the filters to export at most 10,000 records.");
            for(Employee e:batch.items()){
                csv.append(String.join(",",Arrays.asList(e.employeeCode(),e.displayName(),e.legalEntity(),e.branch(),e.department(),e.designation(),e.employmentType(),e.joiningDate()==null?"":e.joiningDate().toString(),e.employmentStatus()).stream().map(this::csv).toList())).append("\r\n");written++;
            }
        }while(written<batch.total()&&!batch.items().isEmpty());
        audit.record(m,"employee.report.exported",tenant);return csv.toString();
    });}
    private Employee required(Membership actor,UUID id){return employees.find(actor,id).orElseThrow(()->new ApiException(HttpStatus.NOT_FOUND,"EMPLOYEE_NOT_FOUND","Employee not found in your authorized scope."));}
    private Employee response(Membership actor,UUID id){return visible(required(actor,id),access.has(actor.tenantId(),"employee.employment.view"));}
    private Employee visible(Employee e,boolean employmentVisible){
        if(employmentVisible)return e;
        return new Employee(e.id(),e.employeeCode(),e.firstName(),e.middleName(),e.lastName(),e.displayName(),e.workEmail(),e.workPhone(),
            e.recordStatus(),e.version(),e.legalEntityId(),e.legalEntity(),e.branchId(),e.branch(),e.departmentId(),e.department(),
            e.designationId(),e.designation(),e.workLocationId(),e.workLocation(),null,e.employmentTypeId(),e.employmentType(),null,null,
            e.reportingManagerId(),e.reportingManager(),e.joiningDate(),e.employmentStatus(),null,null,null,null);
    }
    void bump(UUID tenant,UUID id,long version){
        if(jdbc.update("UPDATE employees SET version=version+1,updated_at=now() WHERE tenant_id=? AND id=? AND version=?",tenant,id,version)!=1)
            throw new ApiException(HttpStatus.CONFLICT,"STALE_RECORD","This employee changed. Reload before saving.");
    }
    private CodeSettings settings(UUID tenant){
        var list=jdbc.query("SELECT * FROM employee_code_settings WHERE tenant_id=?",(r,n)->new CodeSettings(r.getString("prefix"),r.getInt("padding"),r.getBoolean("manual_allowed")),tenant);
        return list.isEmpty()?new CodeSettings("EMP",5,false):list.getFirst();
    }
    private String nextCode(UUID tenant,String manual){
        CodeSettings setting=settings(tenant);
        if(manual!=null){if(!setting.manualAllowed())throw invalid("Manual employee codes are disabled for this tenant.");return manual;}
        jdbc.update("INSERT INTO employee_code_counters(tenant_id) VALUES(?) ON CONFLICT DO NOTHING",tenant);
        for(int attempt=0;attempt<100;attempt++){
            Long number=jdbc.queryForObject("UPDATE employee_code_counters SET next_value=next_value+1 WHERE tenant_id=? RETURNING next_value-1",Long.class,tenant);
            String code=setting.prefix()+String.format(Locale.ROOT,"%0"+setting.padding()+"d",number);
            if(code.length()>40)throw invalid("Employee code configuration exceeds the allowed length.");
            if(!Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM employees WHERE tenant_id=? AND employee_code=?)",Boolean.class,tenant,code)))return code;
        }
        throw invalid("Generated codes collide with existing codes. Update the employee code configuration.");
    }
    private void validateEmployment(Membership actor,UUID employee,Employment e){
        UUID tenant=actor.tenantId();
        active(tenant,"legal_entities",e.legalEntityId());active(tenant,"branches",e.branchId());active(tenant,"departments",e.departmentId());
        active(tenant,"designations",e.designationId());active(tenant,"work_locations",e.workLocationId());active(tenant,"employment_types",e.employmentTypeId());
        if(e.jobGradeId()!=null)active(tenant,"job_grades",e.jobGradeId());
        if(e.employeeCategoryId()!=null)active(tenant,"employee_categories",e.employeeCategoryId());
        access.requireScope(actor,e.branchId(),e.legalEntityId());
        if(!Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM branches WHERE tenant_id=? AND id=? AND legal_entity_id=?)",Boolean.class,tenant,e.branchId(),e.legalEntityId())))throw invalid("The branch belongs to a different legal entity.");
        if(!Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM work_locations WHERE tenant_id=? AND id=? AND branch_id=?)",Boolean.class,tenant,e.workLocationId(),e.branchId())))throw invalid("The work location belongs to a different branch.");
        if(Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM department_scopes WHERE tenant_id=? AND department_id=?) AND NOT EXISTS(SELECT 1 FROM department_scopes WHERE tenant_id=? AND department_id=? AND branch_id=?)",Boolean.class,tenant,e.departmentId(),tenant,e.departmentId(),e.branchId())))throw invalid("The department is not available for this branch.");
        if(e.probationEndDate()!=null && e.probationEndDate().isBefore(e.joiningDate()))throw invalid("Probation cannot end before joining.");
        if(e.probationStatus().equals("CONFIRMED") && e.confirmationDate()==null)throw invalid("Enter the confirmation date.");
        if(e.confirmationDate()!=null && (e.confirmationDate().isBefore(e.joiningDate()) || e.confirmationDate().isAfter(LocalDate.now(ZoneOffset.UTC))))throw invalid("Enter a valid confirmation date.");
        if(e.status().equals("ACTIVE") && e.joiningDate().isAfter(LocalDate.now(ZoneOffset.UTC)))throw invalid("Future joiners must have PRE_JOINING status.");
        if(employee!=null && Set.of("EXITED","CANCELLED").contains(e.status()) && hasReports(tenant,employee))throw invalid("Reassign active direct reports before ending this employment.");
        if(e.reportingManagerId()!=null){
            if(e.reportingManagerId().equals(employee))throw invalid("An employee cannot report to themselves.");
            Employee manager=required(actor,e.reportingManagerId());
            if(!manager.recordStatus().equals("ACTIVE") || !"ACTIVE".equals(manager.employmentStatus()) || !e.legalEntityId().equals(manager.legalEntityId()))throw invalid("Choose an active reporting manager in the same legal entity and authorized scope.");
            if(employee!=null && Boolean.TRUE.equals(jdbc.queryForObject("""
                WITH RECURSIVE managers AS (
                  SELECT employee_id,reporting_manager_id FROM employee_assignments WHERE tenant_id=? AND employee_id=? AND effective_to IS NULL
                  UNION SELECT a.employee_id,a.reporting_manager_id FROM employee_assignments a JOIN managers m ON a.employee_id=m.reporting_manager_id WHERE a.tenant_id=? AND a.effective_to IS NULL
                ) SELECT EXISTS(SELECT 1 FROM managers WHERE employee_id=? OR reporting_manager_id=?)
                """,Boolean.class,tenant,e.reportingManagerId(),tenant,employee,employee)))throw invalid("The reporting manager would create a circular hierarchy.");
        }
    }
    private boolean hasReports(UUID tenant,UUID id){return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM employee_assignments a JOIN employees e ON e.tenant_id=a.tenant_id AND e.id=a.employee_id WHERE a.tenant_id=? AND a.reporting_manager_id=? AND a.effective_to IS NULL AND e.record_status='ACTIVE')",Boolean.class,tenant,id));}
    private void active(UUID tenant,String table,UUID id){
        if(!Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM "+table+" WHERE tenant_id=? AND id=? AND status='ACTIVE')",Boolean.class,tenant,id)))throw invalid("Select active organization masters belonging to this tenant.");
    }
    private void writeEmployment(Membership actor,UUID employee,Employment e,LocalDate effective){
        UUID id=UUID.randomUUID(),tenant=actor.tenantId();
        jdbc.update("""
            INSERT INTO employee_employments(id,tenant_id,employee_id,legal_entity_id,date_of_joining,employment_type_id,employee_category_id,employment_status,probation_status,probation_end_date,confirmation_date,effective_from)
            VALUES(?,?,?,?,?,?,?,?,?,?,?,?)
            """,id,tenant,employee,e.legalEntityId(),e.joiningDate(),e.employmentTypeId(),e.employeeCategoryId(),e.status(),e.probationStatus(),e.probationEndDate(),e.confirmationDate(),effective);
        jdbc.update("""
            INSERT INTO employee_assignments(id,tenant_id,employee_id,employment_id,branch_id,department_id,designation_id,job_grade_id,work_location_id,reporting_manager_id,effective_from)
            VALUES(?,?,?,?,?,?,?,?,?,?,?)
            """,UUID.randomUUID(),tenant,employee,id,e.branchId(),e.departmentId(),e.designationId(),e.jobGradeId(),e.workLocationId(),e.reportingManagerId(),effective);
    }
    void savePersonal(UUID tenant,UUID id,Personal p,List<Address> addresses,List<Contact> contacts){
        if(p!=null)jdbc.update("""
            INSERT INTO employee_personal_details(tenant_id,employee_id,date_of_birth,gender,personal_email,mobile_number,alternate_mobile,blood_group,marital_status,nationality,qualification,previous_experience_months,previous_employer)
            VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT(tenant_id,employee_id) DO UPDATE SET
            date_of_birth=excluded.date_of_birth,gender=excluded.gender,personal_email=excluded.personal_email,mobile_number=excluded.mobile_number,
            alternate_mobile=excluded.alternate_mobile,blood_group=excluded.blood_group,marital_status=excluded.marital_status,nationality=excluded.nationality,
            qualification=excluded.qualification,previous_experience_months=excluded.previous_experience_months,previous_employer=excluded.previous_employer,updated_at=now()
            """,tenant,id,p.dateOfBirth(),p.gender(),p.personalEmail(),p.mobileNumber(),p.alternateMobile(),p.bloodGroup(),p.maritalStatus(),p.nationality(),p.qualification(),p.previousExperienceMonths(),p.previousEmployer());
        if(addresses!=null){
            if(addresses.stream().map(Address::type).distinct().count()!=addresses.size())throw invalid("Provide at most one address of each type.");
            jdbc.update("DELETE FROM employee_addresses WHERE tenant_id=? AND employee_id=?",tenant,id);
            for(Address a:addresses)jdbc.update("INSERT INTO employee_addresses(id,tenant_id,employee_id,address_type,line1,line2,city,state,postal_code,country) VALUES(?,?,?,?,?,?,?,?,?,?)",UUID.randomUUID(),tenant,id,a.type(),a.line1(),a.line2(),a.city(),a.state(),a.postalCode(),a.country());
        }
        if(contacts!=null){
            if(contacts.stream().filter(Contact::primary).count()>1)throw invalid("Choose at most one primary emergency contact.");
            jdbc.update("DELETE FROM employee_emergency_contacts WHERE tenant_id=? AND employee_id=?",tenant,id);
            for(Contact c:contacts)jdbc.update("INSERT INTO employee_emergency_contacts(id,tenant_id,employee_id,contact_name,relationship,mobile_number,alternate_number,is_primary) VALUES(?,?,?,?,?,?,?,?)",UUID.randomUUID(),tenant,id,c.name(),c.relationship(),c.mobile(),c.alternate(),c.primary());
        }
    }
    private void history(Membership actor,UUID id,String event,Object before,Object after,LocalDate effective,String reason){
        jdbc.update("INSERT INTO employee_history(id,tenant_id,employee_id,event_type,previous_value,new_value,effective_date,reason,changed_by) VALUES(?,?,?,?,?::jsonb,?::jsonb,?,?,?)",UUID.randomUUID(),actor.tenantId(),id,event,before==null?null:json.writeValueAsString(before),json.writeValueAsString(after),effective,reason,actor.userId());
    }
    private void validateTransition(String from,String to){
        if(from.equals(to))return;
        boolean allowed=switch(from){case "PRE_JOINING"->Set.of("ACTIVE","CANCELLED").contains(to);case "ACTIVE"->Set.of("NOTICE_PERIOD","EXITED").contains(to);case "NOTICE_PERIOD"->Set.of("ACTIVE","EXITED").contains(to);default->false;};
        if(!allowed)throw invalid("This employment status transition is not allowed.");
    }
    private String displayName(Basic b){return b.displayName()!=null&&!b.displayName().isBlank()?b.displayName().trim():String.join(" ",List.of(b.firstName().trim(),b.middleName()==null?"":b.middleName().trim(),b.lastName().trim())).replaceAll(" +"," ");}
    private String blank(String value){return value==null||value.isBlank()?null:value.trim();}
    private String csv(String value){return com.company.hrerp.shared.export.Csv.cell(value);}
    private ApiException invalid(String message){return new ApiException(HttpStatus.BAD_REQUEST,"EMPLOYEE_VALIDATION_FAILED",message);}
}
