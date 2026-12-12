package com.company.hrerp.onboarding;

import com.company.hrerp.onboarding.OnboardingDtos.*;
import com.company.hrerp.employee.*;
import com.company.hrerp.employee.EmployeeDtos.Employee;
import com.company.hrerp.employee.EmployeeDtos.Page;
import com.company.hrerp.identity.authorization.AccessService;
import com.company.hrerp.identity.user.MembershipDirectory;
import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import com.company.hrerp.platform.tenant.TenantMembershipRepository.Membership;
import com.company.hrerp.shared.audit.AuditService;
import com.company.hrerp.shared.notification.NotificationService;
import com.company.hrerp.shared.exception.ApiException;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.*;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.stereotype.Service;

@Service
public class OnboardingService {
    private final TenantTransactions tenants;private final AccessService access;private final EmployeeRepository employees;
    private final EmployeeSelfService ess;private final MembershipDirectory directory;private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;private final AuditService audit;private final NotificationService notifications;
    public OnboardingService(TenantTransactions tenants,AccessService access,EmployeeRepository employees,EmployeeSelfService ess,
        MembershipDirectory directory,JdbcTemplate jdbc,AuditService audit,NotificationService notifications){
        this.tenants=tenants;this.access=access;this.employees=employees;this.ess=ess;this.directory=directory;this.jdbc=jdbc;this.named=new NamedParameterJdbcTemplate(jdbc);this.audit=audit;this.notifications=notifications;
    }
    public List<Template> templates(UUID tenant){return tenants.inScopedTenant(tenant,actor->{
        if(!access.has(tenant,"onboarding.template.manage"))access.require(tenant,"onboarding.view");
        return jdbc.queryForList("SELECT id FROM onboarding_templates WHERE tenant_id=? ORDER BY name LIMIT 500",UUID.class,tenant).stream().map(id->template(tenant,id,null)).toList();
    });}
    public Template publish(UUID tenant,UUID templateId,TemplateInput body){return tenants.inTenant(tenant,actor->{
        access.require(tenant,"onboarding.template.manage");employees.lockTenant(tenant);validateTemplate(actor,body);
        UUID id=templateId==null?UUID.randomUUID():templateId;int version;
        if(templateId==null){if(body.expectedVersion()!=0)throw invalid("A new template must start at version zero.");version=1;
            jdbc.update("INSERT INTO onboarding_templates(id,tenant_id,code,name,latest_version) VALUES(?,?,?,?,1)",id,tenant,body.code(),body.name().trim());
        }else{
            var current=jdbc.queryForList("SELECT code,latest_version FROM onboarding_templates WHERE tenant_id=? AND id=?",tenant,id);
            if(current.isEmpty())throw missing("Template not found.");
            if(!body.code().equals(current.getFirst().get("code")))throw invalid("Template codes cannot change between versions.");
            if(((Number)current.getFirst().get("latest_version")).intValue()!=body.expectedVersion())throw stale();
            version=body.expectedVersion()+1;
            jdbc.update("UPDATE onboarding_templates SET name=?,latest_version=? WHERE tenant_id=? AND id=?",body.name().trim(),version,tenant,id);
        }
        UUID versionId=UUID.randomUUID();
        jdbc.update("""
            INSERT INTO onboarding_template_versions(id,tenant_id,template_id,version_number,name,description,legal_entity_id,branch_id,department_id,employee_category_id,employment_type_id)
            VALUES(?,?,?,?,?,?,?,?,?,?,?)
            """,versionId,tenant,id,version,body.name().trim(),body.description(),body.legalEntityId(),body.branchId(),body.departmentId(),body.employeeCategoryId(),body.employmentTypeId());
        int order=0;for(TaskInput task:body.tasks())jdbc.update("""
            INSERT INTO onboarding_template_tasks(id,tenant_id,version_id,title,description,category,owner_type,specific_membership_id,mandatory,verification_required,acknowledgement_required,due_anchor,due_offset_days,display_order)
            VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)
            """,UUID.randomUUID(),tenant,versionId,task.title().trim(),task.description(),task.category(),task.ownerType(),task.specificMembershipId(),task.mandatory(),task.verificationRequired(),task.acknowledgementRequired(),task.dueAnchor(),task.dueOffsetDays(),order++);
        audit.record(actor,"onboarding.template.published",id);return template(tenant,id,versionId);
    });}
    public Template status(UUID tenant,UUID id,TemplateStatus body){return tenants.inTenant(tenant,actor->{
        access.require(tenant,"onboarding.template.manage");employees.lockTenant(tenant);Template current=template(tenant,id,null);
        if(current.version()!=body.expectedVersion())throw stale();
        jdbc.update("UPDATE onboarding_templates SET status=? WHERE tenant_id=? AND id=?",body.status(),tenant,id);
        audit.record(actor,"onboarding.template.status.updated",id);return template(tenant,id,null);
    });}
    public Detail start(UUID tenant,Start body){return tenants.inScopedTenant(tenant,actor->{
        access.require(tenant,"onboarding.create");access.require(tenant,"onboarding.view");access.require(tenant,"employee.profile.view");employees.lockTenant(tenant);
        Employee employee=employee(actor,body.employeeId());
        if(!employee.recordStatus().equals("ACTIVE")||Set.of("EXITED","CANCELLED").contains(employee.employmentStatus()))throw invalid("Onboarding requires an active employee record with eligible employment.");
        var existing=jdbc.queryForList("SELECT id,employee_id,template_version_id FROM onboarding_instances WHERE tenant_id=? AND request_key=?",tenant,body.requestKey());
        if(!existing.isEmpty()){
            var row=existing.getFirst();if(!row.get("employee_id").equals(body.employeeId())||!row.get("template_version_id").equals(body.templateVersionId()))throw invalid("The request key was already used for another onboarding assignment.");
            return detailInTransaction(actor,(UUID)row.get("id"),false);
        }
        if(body.expectedCompletionDate().isBefore(body.startDate()))throw invalid("Expected completion must be on or after the start date.");
        directory.requirePermission(actor,body.assignedHrId(),"onboarding.task.update");
        var versions=jdbc.queryForList("SELECT template_id FROM onboarding_template_versions WHERE tenant_id=? AND id=?",UUID.class,tenant,body.templateVersionId());
        if(versions.isEmpty())throw invalid("Select a published template in this tenant.");
        Template template=template(tenant,versions.getFirst(),body.templateVersionId());
        if(!template.status().equals("ACTIVE"))throw invalid("The template is inactive.");
        if(template.legalEntityId()!=null&&!template.legalEntityId().equals(employee.legalEntityId())||template.branchId()!=null&&!template.branchId().equals(employee.branchId())||template.departmentId()!=null&&!template.departmentId().equals(employee.departmentId())||template.employeeCategoryId()!=null&&!template.employeeCategoryId().equals(employee.employeeCategoryId())||template.employmentTypeId()!=null&&!template.employmentTypeId().equals(employee.employmentTypeId()))throw invalid("The template does not apply to this employee's current assignment.");
        UUID id=UUID.randomUUID();jdbc.update("INSERT INTO onboarding_instances(id,tenant_id,request_key,employee_id,template_version_id,assigned_hr_id,start_date,expected_completion_date) VALUES(?,?,?,?,?,?,?,?)",id,tenant,body.requestKey(),employee.id(),template.versionId(),body.assignedHrId(),body.startDate(),body.expectedCompletionDate());
        List<Map<String,Object>> definitions=jdbc.queryForList("SELECT * FROM onboarding_template_tasks WHERE tenant_id=? AND version_id=? ORDER BY display_order",tenant,template.versionId());
        Set<String> checkedOwners=new HashSet<>();checkedOwners.add(body.assignedHrId()+":onboarding.task.update");
        for(var task:definitions){
            String ownerType=(String)task.get("owner_type");UUID owner=switch(ownerType){case "EMPLOYEE"->linkedMembership(tenant,employee.id());case "HR"->body.assignedHrId();case "REPORTING_MANAGER"->{if(employee.reportingManagerId()==null)throw invalid("A reporting manager is required for this checklist.");yield linkedMembership(tenant,employee.reportingManagerId());}default->(UUID)task.get("specific_membership_id");};
            String needed=ownerType.equals("EMPLOYEE")?"ess.onboarding.task.update":"onboarding.task.update";
            if(checkedOwners.add(owner+":"+needed))directory.requirePermission(actor,owner,needed);
            LocalDate anchor="JOINING_DATE".equals(task.get("due_anchor"))?employee.joiningDate():body.startDate();
            UUID taskId=UUID.randomUUID();
            jdbc.update("""
                INSERT INTO onboarding_tasks(id,tenant_id,instance_id,employee_id,definition_id,title,description,category,owner_type,owner_membership_id,mandatory,verification_required,acknowledgement_required,due_date,display_order)
                VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """,taskId,tenant,id,employee.id(),task.get("id"),task.get("title"),task.get("description"),task.get("category"),ownerType,owner,task.get("mandatory"),task.get("verification_required"),task.get("acknowledgement_required"),anchor.plusDays(((Number)task.get("due_offset_days")).intValue()),task.get("display_order"));
            notifications.create(tenant,owner,"onboarding.task.assigned","Onboarding task assigned",(String)task.get("title"),ownerType.equals("EMPLOYEE")?"/self-service/onboarding":"/onboarding/tasks","task:"+taskId+":assigned:"+owner);
        }
        history(actor,id,null,"STARTED",null,"IN_PROGRESS","Onboarding started");audit.record(actor,"onboarding.started",id);
        return detailInTransaction(actor,id,false);
    });}
    public Page<Instance> list(UUID tenant,boolean own,int page,int size,String status,UUID branch,UUID department){return tenants.inScopedTenant(tenant,actor->{
        if(own){access.require(tenant,"ess.onboarding.view");UUID id=ess.own(actor).id();return listInTransaction(actor,page,size,status," AND i.employee_id=:own",new MapSqlParameterSource().addValue("own",id));}
        access.require(tenant,"onboarding.view");access.require(tenant,"employee.profile.view");
        String extra=" AND i.employee_id IN("+employees.visibleEmployeeIdsSql(actor)+")";
        var p=new MapSqlParameterSource().addValue("actor",actor.userId());
        if(branch!=null){extra+=" AND i.employee_id IN(SELECT employee_id FROM employee_assignments WHERE tenant_id=:tenant AND branch_id=:branch AND effective_to IS NULL)";p.addValue("branch",branch);}
        if(department!=null){extra+=" AND i.employee_id IN(SELECT employee_id FROM employee_assignments WHERE tenant_id=:tenant AND department_id=:department AND effective_to IS NULL)";p.addValue("department",department);}
        return listInTransaction(actor,page,size,status,extra,p);
    });}
    public Detail detail(UUID tenant,UUID id,boolean own){return tenants.inScopedTenant(tenant,actor->{
        access.require(tenant,own?"ess.onboarding.view":"onboarding.view");return detailInTransaction(actor,id,own);
    });}
    public List<Task> assignedTasks(UUID tenant){return tenants.inScopedTenant(tenant,actor->{
        if(!access.has(tenant,"onboarding.task.update"))access.require(tenant,"ess.onboarding.task.update");
        UUID member=directory.ownMembership(actor);
        return jdbc.query("SELECT * FROM onboarding_tasks WHERE tenant_id=? AND owner_membership_id=? AND status NOT IN ('COMPLETED','SKIPPED','CANCELLED') ORDER BY due_date,id LIMIT 200",taskMapper(member),tenant,member);
    });}
    public Task action(UUID tenant,UUID taskId,Action body){return tenants.inScopedTenant(tenant,actor->{
        employees.lockTenant(tenant);UUID member=directory.ownMembership(actor);
        var rows=jdbc.queryForList("SELECT * FROM onboarding_tasks WHERE tenant_id=? AND id=?",tenant,taskId);
        if(rows.isEmpty())throw missing("Task not found.");var task=rows.getFirst();UUID instance=(UUID)task.get("instance_id"),employee=(UUID)task.get("employee_id");
        String instanceStatus=jdbc.queryForObject("SELECT status FROM onboarding_instances WHERE tenant_id=? AND id=?",String.class,tenant,instance);
        if(!"IN_PROGRESS".equals(instanceStatus))throw invalid("This onboarding is already finalized.");
        if(((Number)task.get("version")).longValue()!=body.version())throw stale();
        String from=(String)task.get("status"),to;boolean owner=member.equals(task.get("owner_membership_id"));
        boolean reviewing=Set.of("VERIFY","REJECT").contains(body.action());
        if(reviewing){access.require(tenant,"onboarding.task.verify");employee(actor,employee);if(member.equals(task.get("submitted_by")))throw new ApiException(HttpStatus.FORBIDDEN,"SELF_VERIFICATION_DENIED","Another authorized HR user must verify this submission.");}
        else {
            if(!owner)throw new ApiException(HttpStatus.FORBIDDEN,"TASK_OWNER_REQUIRED","Only the assigned owner can perform this task action.");
            if("EMPLOYEE".equals(task.get("owner_type"))){access.require(tenant,"ess.onboarding.task.update");if(!ess.own(actor).id().equals(employee))throw missing("Task not found.");}
            else access.require(tenant,"onboarding.task.update");
        }
        boolean mandatory=(Boolean)task.get("mandatory"),verification=(Boolean)task.get("verification_required"),ack=(Boolean)task.get("acknowledgement_required");
        to=switch(body.action()){
            case "START"->{if(!Set.of("NOT_STARTED","REJECTED").contains(from))throw invalid("Task cannot be started from its current state.");yield "IN_PROGRESS";}
            case "COMPLETE","SUBMIT"->{if(!Set.of("NOT_STARTED","IN_PROGRESS","REJECTED").contains(from))throw invalid("Task cannot be submitted from its current state.");if(ack&&!body.acknowledged())throw invalid("Acknowledge this task before submitting it.");yield verification?"PENDING_VERIFICATION":"COMPLETED";}
            case "VERIFY"->{if(!from.equals("PENDING_VERIFICATION"))throw invalid("Only pending submissions can be verified.");yield "COMPLETED";}
            case "REJECT"->{if(!from.equals("PENDING_VERIFICATION")||body.comments()==null||body.comments().isBlank())throw invalid("Reject a pending submission with a reason.");yield "REJECTED";}
            case "SKIP"->{if(mandatory||Set.of("COMPLETED","PENDING_VERIFICATION","CANCELLED","SKIPPED").contains(from))throw invalid("Only an unfinished optional task can be skipped.");yield "SKIPPED";}
            default->throw invalid("Unsupported task action.");
        };
        boolean submitting=Set.of("COMPLETE","SUBMIT").contains(body.action());
        jdbc.update("UPDATE onboarding_tasks SET status=?,version=version+1,updated_at=now(),acknowledged_at=CASE WHEN ? THEN now() ELSE acknowledged_at END,submitted_by=CASE WHEN ? THEN ? ELSE submitted_by END WHERE tenant_id=? AND id=?",to,submitting&&body.acknowledged(),submitting,member,tenant,taskId);
        jdbc.update("UPDATE onboarding_instances SET version=version+1 WHERE tenant_id=? AND id=?",tenant,instance);
        history(actor,instance,taskId,body.action(),from,to,body.comments());audit.record(actor,"onboarding.task."+body.action().toLowerCase(Locale.ROOT),taskId);
        UUID hr=jdbc.queryForObject("SELECT assigned_hr_id FROM onboarding_instances WHERE tenant_id=? AND id=?",UUID.class,tenant,instance);
        UUID recipient=reviewing?(UUID)task.get("owner_membership_id"):hr;
        notifications.create(tenant,recipient,"onboarding.task.updated","Onboarding task updated",task.get("title")+": "+to.toLowerCase(Locale.ROOT).replace('_',' '),reviewing&&"EMPLOYEE".equals(task.get("owner_type"))?"/self-service/onboarding":"/onboarding","task:"+taskId+":"+(body.version()+1)+":"+recipient);
        return jdbc.queryForObject("SELECT * FROM onboarding_tasks WHERE tenant_id=? AND id=?",taskMapper(member),tenant,taskId);
    });}
    public Detail complete(UUID tenant,UUID id,Complete body){return tenants.inScopedTenant(tenant,actor->{
        access.require(tenant,"onboarding.complete");employees.lockTenant(tenant);Detail detail=detailInTransaction(actor,id,false);
        if(!detail.onboarding().status().equals("IN_PROGRESS"))throw invalid("Only in-progress onboarding can be finalized.");
        if(detail.onboarding().version()!=body.version())throw stale();
        if(detail.tasks().stream().anyMatch(t->t.mandatory()&&!t.status().equals("COMPLETED")))throw invalid("Complete and verify every mandatory task before finalizing onboarding.");
        for(Task task:detail.tasks())if(!task.mandatory()&&!Set.of("COMPLETED","SKIPPED").contains(task.status())){
            jdbc.update("UPDATE onboarding_tasks SET status='SKIPPED',version=version+1,updated_at=now() WHERE tenant_id=? AND id=?",tenant,task.id());
            history(actor,id,task.id(),"SKIP",task.status(),"SKIPPED","Optional task closed during onboarding finalization");
        }
        jdbc.update("UPDATE onboarding_instances SET status='COMPLETED',completed_at=now(),version=version+1 WHERE tenant_id=? AND id=?",tenant,id);
        history(actor,id,null,"COMPLETE","IN_PROGRESS","COMPLETED",body.comments());audit.record(actor,"onboarding.completed",id);
        var links=jdbc.queryForList("SELECT membership_id FROM employee_user_links WHERE tenant_id=? AND employee_id=? AND status='ACTIVE'",UUID.class,tenant,detail.onboarding().employeeId());
        for(UUID recipient:links)notifications.create(tenant,recipient,"onboarding.completed","Onboarding completed","Your onboarding has been completed by HR.","/self-service/onboarding","onboarding:"+id+":completed:"+recipient);
        return detailInTransaction(actor,id,false);
    });}
    public Detail cancel(UUID tenant,UUID id,Complete body){return tenants.inScopedTenant(tenant,actor->{
        access.require(tenant,"onboarding.complete");employees.lockTenant(tenant);Detail detail=detailInTransaction(actor,id,false);
        if(!detail.onboarding().status().equals("IN_PROGRESS"))throw invalid("Only in-progress onboarding can be cancelled.");
        if(detail.onboarding().version()!=body.version())throw stale();
        if(body.comments()==null||body.comments().isBlank())throw invalid("A cancellation reason is required.");
        for(Task task:detail.tasks())if(!Set.of("COMPLETED","SKIPPED","CANCELLED").contains(task.status())){
            jdbc.update("UPDATE onboarding_tasks SET status='CANCELLED',version=version+1,updated_at=now() WHERE tenant_id=? AND id=?",tenant,task.id());
            history(actor,id,task.id(),"CANCEL",task.status(),"CANCELLED",body.comments());
        }
        jdbc.update("UPDATE onboarding_instances SET status='CANCELLED',version=version+1 WHERE tenant_id=? AND id=?",tenant,id);
        history(actor,id,null,"CANCEL","IN_PROGRESS","CANCELLED",body.comments());audit.record(actor,"onboarding.cancelled",id);
        return detailInTransaction(actor,id,false);
    });}
    private Page<Instance> listInTransaction(Membership actor,int page,int size,String status,String extra,MapSqlParameterSource p){
        p.addValue("tenant",actor.tenantId());String where=" WHERE i.tenant_id=:tenant"+extra;
        if(status!=null&&!status.isBlank()){where+=" AND i.status=:status";p.addValue("status",status);}
        long total=Objects.requireNonNull(named.queryForObject("SELECT count(*) FROM onboarding_instances i"+where,p,Long.class));
        int current=Math.max(0,page),limit=Math.max(1,Math.min(100,size));p.addValue("limit",limit).addValue("offset",(long)current*limit);
        List<UUID> ids=named.queryForList("SELECT i.id FROM onboarding_instances i"+where+" ORDER BY i.created_at DESC,i.id LIMIT :limit OFFSET :offset",p,UUID.class);
        return new Page<>(ids.stream().map(id->instance(actor,id)).toList(),total,current,limit);
    }
    private Detail detailInTransaction(Membership actor,UUID id,boolean own){
        Instance instance=instance(actor,id);
        if(own){if(!ess.own(actor).id().equals(instance.employeeId()))throw missing("Onboarding not found.");}
        else {access.require(actor.tenantId(),"onboarding.view");employee(actor,instance.employeeId());}
        UUID member=directory.ownMembership(actor);
        List<Task> tasks=jdbc.query("SELECT * FROM onboarding_tasks WHERE tenant_id=? AND instance_id=? ORDER BY display_order,id",taskMapper(member),actor.tenantId(),id);
        var events=jdbc.query("SELECT * FROM onboarding_actions WHERE tenant_id=? AND instance_id=? ORDER BY created_at,id LIMIT 500",(r,n)->new Event(r.getObject("id",UUID.class),r.getObject("task_id",UUID.class),r.getObject("actor_membership_id",UUID.class),r.getString("action"),r.getString("from_status"),r.getString("to_status"),r.getString("comments"),r.getTimestamp("created_at").toInstant()),actor.tenantId(),id);
        return new Detail(instance,tasks,events);
    }
    private Instance instance(Membership actor,UUID id){
        var rows=jdbc.queryForList("SELECT * FROM onboarding_instances WHERE tenant_id=? AND id=?",actor.tenantId(),id);
        if(rows.isEmpty())throw missing("Onboarding not found.");var row=rows.getFirst();
        Employee e=employees.find(actor,(UUID)row.get("employee_id")).orElse(null);
        var counts=jdbc.queryForMap("SELECT count(*) total,count(*) FILTER(WHERE status IN ('COMPLETED','SKIPPED')) completed,count(*) FILTER(WHERE mandatory AND status<>'COMPLETED') pending FROM onboarding_tasks WHERE tenant_id=? AND instance_id=?",actor.tenantId(),id);
        long total=((Number)counts.get("total")).longValue(),done=((Number)counts.get("completed")).longValue();
        return new Instance(id,(UUID)row.get("employee_id"),e==null?null:e.displayName(),e==null?null:e.employeeCode(),e==null?null:e.branch(),e==null?null:e.department(),(UUID)row.get("template_version_id"),(UUID)row.get("assigned_hr_id"),((java.sql.Date)row.get("start_date")).toLocalDate(),((java.sql.Date)row.get("expected_completion_date")).toLocalDate(),(String)row.get("status"),((Number)row.get("version")).longValue(),total,done,((Number)counts.get("pending")).longValue(),total==0?0:(int)(100*done/total),row.get("completed_at")==null?null:((java.sql.Timestamp)row.get("completed_at")).toInstant());
    }
    private Template template(UUID tenant,UUID id,UUID requestedVersion){
        List<Map<String,Object>> rows=requestedVersion==null?jdbc.queryForList("SELECT t.code,t.status,v.* FROM onboarding_templates t JOIN onboarding_template_versions v ON v.tenant_id=t.tenant_id AND v.template_id=t.id AND v.version_number=t.latest_version WHERE t.tenant_id=? AND t.id=?",tenant,id):jdbc.queryForList("SELECT t.code,t.status,v.* FROM onboarding_templates t JOIN onboarding_template_versions v ON v.tenant_id=t.tenant_id AND v.template_id=t.id WHERE t.tenant_id=? AND t.id=? AND v.id=?",tenant,id,requestedVersion);
        if(rows.isEmpty())throw missing("Published template not found.");var row=rows.getFirst();UUID version=(UUID)row.get("id");
        var tasks=jdbc.query("SELECT * FROM onboarding_template_tasks WHERE tenant_id=? AND version_id=? ORDER BY display_order",(r,n)->new TaskInput(r.getString("title"),r.getString("description"),r.getString("category"),r.getString("owner_type"),r.getObject("specific_membership_id",UUID.class),r.getBoolean("mandatory"),r.getBoolean("verification_required"),r.getBoolean("acknowledgement_required"),r.getString("due_anchor"),r.getInt("due_offset_days")),tenant,version);
        return new Template(id,(String)row.get("code"),(String)row.get("name"),(String)row.get("status"),((Number)row.get("version_number")).intValue(),version,(String)row.get("description"),(UUID)row.get("legal_entity_id"),(UUID)row.get("branch_id"),(UUID)row.get("department_id"),(UUID)row.get("employee_category_id"),(UUID)row.get("employment_type_id"),tasks);
    }
    private void validateTemplate(Membership actor,TemplateInput body){
        Map<String,UUID> references=new LinkedHashMap<>();references.put("legal_entities",body.legalEntityId());references.put("branches",body.branchId());references.put("departments",body.departmentId());references.put("employee_categories",body.employeeCategoryId());references.put("employment_types",body.employmentTypeId());
        references.forEach((table,id)->{if(id!=null&&!Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM "+table+" WHERE tenant_id=? AND id=? AND status='ACTIVE')",Boolean.class,actor.tenantId(),id)))throw invalid("Template scope must use active masters in this tenant.");});
        if(body.branchId()!=null&&body.legalEntityId()!=null&&!Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM branches WHERE tenant_id=? AND id=? AND legal_entity_id=?)",Boolean.class,actor.tenantId(),body.branchId(),body.legalEntityId())))throw invalid("Template branch and legal entity do not match.");
        for(TaskInput task:body.tasks()){
            if(task.category().equals("DOCUMENT"))throw new ApiException(HttpStatus.CONFLICT,"DOCUMENT_SERVICE_REQUIRED","Document-dependent onboarding tasks require the shared document verification service, which is not yet available.");
            if(task.ownerType().equals("SPECIFIC_USER")){if(task.specificMembershipId()==null)throw invalid("Select a specific authorized user.");directory.requirePermission(actor,task.specificMembershipId(),"onboarding.task.update");}
            else if(task.specificMembershipId()!=null)throw invalid("Only specific-user tasks can set an explicit user.");
        }
    }
    private UUID linkedMembership(UUID tenant,UUID employee){var links=jdbc.queryForList("SELECT membership_id FROM employee_user_links WHERE tenant_id=? AND employee_id=? AND status='ACTIVE'",UUID.class,tenant,employee);if(links.size()!=1)throw invalid("An onboarding task owner does not have an active employee-account link.");return links.getFirst();}
    private Employee employee(Membership actor,UUID id){return employees.find(actor,id).orElseThrow(()->missing("Employee not found in your authorized scope."));}
    private RowMapper<Task> taskMapper(UUID member){return(r,n)->new Task(r.getObject("id",UUID.class),r.getObject("instance_id",UUID.class),r.getObject("employee_id",UUID.class),r.getString("title"),r.getString("description"),r.getString("category"),r.getString("owner_type"),r.getObject("owner_membership_id",UUID.class),member.equals(r.getObject("owner_membership_id",UUID.class)),r.getBoolean("mandatory"),r.getBoolean("verification_required"),r.getBoolean("acknowledgement_required"),r.getTimestamp("acknowledged_at")==null?null:r.getTimestamp("acknowledged_at").toInstant(),r.getObject("due_date",LocalDate.class),r.getString("status"),r.getLong("version"));}
    private void history(Membership actor,UUID instance,UUID task,String action,String from,String to,String comments){jdbc.update("INSERT INTO onboarding_actions(id,tenant_id,instance_id,task_id,actor_membership_id,action,from_status,to_status,comments) VALUES(?,?,?,?,?,?,?,?,?)",UUID.randomUUID(),actor.tenantId(),instance,task,directory.ownMembership(actor),action,from,to,comments);}
    private ApiException missing(String message){return new ApiException(HttpStatus.NOT_FOUND,"ONBOARDING_NOT_FOUND",message);}
    private ApiException invalid(String message){return new ApiException(HttpStatus.BAD_REQUEST,"ONBOARDING_VALIDATION_FAILED",message);}
    private ApiException stale(){return new ApiException(HttpStatus.CONFLICT,"STALE_RECORD","Reload the onboarding record before saving.");}
}
