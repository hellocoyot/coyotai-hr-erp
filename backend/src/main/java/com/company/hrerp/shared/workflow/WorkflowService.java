package com.company.hrerp.shared.workflow;

import com.company.hrerp.employee.EmployeeRepository;
import com.company.hrerp.identity.authorization.AccessService;
import com.company.hrerp.identity.user.MembershipDirectory;
import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import com.company.hrerp.platform.tenant.TenantMembershipRepository.Membership;
import com.company.hrerp.shared.audit.AuditService;
import com.company.hrerp.shared.exception.ApiException;
import com.company.hrerp.shared.notification.NotificationService;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class WorkflowService {
    public record RouteInput(@NotBlank @Pattern(regexp="[A-Z0-9][A-Z0-9_-]{1,39}") String code,@NotBlank @Size(max=200) String name,
        @NotNull @Pattern(regexp="REGULARIZATION|LEAVE|LEAVE_CANCELLATION|OVERTIME|COMP_OFF|PAYROLL_SALARY|PAYROLL_RUN|PAYROLL_INPUT|PAYROLL_ADVANCE|PAYROLL_SETTLEMENT|RECRUITMENT_REQUISITION|RECRUITMENT_SELECTION|RECRUITMENT_OFFER") String domain,
        @NotNull LocalDate effectiveFrom,@NotNull @Size(min=1,max=5) List<UUID> approvers,@NotNull @PositiveOrZero Integer expectedVersion) implements com.company.hrerp.shared.api.StrictInput {}
    public record Route(UUID id,UUID versionId,String code,String name,String domain,int version,LocalDate effectiveFrom,List<UUID> approvers) {}
    public record Request(UUID id,String domain,UUID resourceId,UUID employeeId,String employeeName,String title,String status,long version,
        int currentStep,int totalSteps,boolean myTurn,Instant createdAt) {}
    public record Decision(@NotNull @Pattern(regexp="APPROVE|REJECT") String action,@NotBlank @Size(max=1000) String comments,@NotNull @PositiveOrZero Long version) {}
    private final TenantTransactions tenants;private final AccessService access;private final JdbcTemplate jdbc;private final MembershipDirectory directory;
    private final EmployeeRepository employees;private final AuditService audit;private final NotificationService notices;private final ObjectProvider<WorkflowDomain> domains;
    public WorkflowService(TenantTransactions tenants,AccessService access,JdbcTemplate jdbc,MembershipDirectory directory,EmployeeRepository employees,AuditService audit,NotificationService notices,ObjectProvider<WorkflowDomain> domains){this.tenants=tenants;this.access=access;this.jdbc=jdbc;this.directory=directory;this.employees=employees;this.audit=audit;this.notices=notices;this.domains=domains;}
    private void valid(boolean value,String message){if(!value)throw new ApiException(HttpStatus.CONFLICT,"WORKFLOW_CONFLICT",message);}
    private static final String ROUTES="SELECT r.*,v.id version_id,v.version,v.effective_from,v.approvers FROM workflow_routes r JOIN workflow_route_versions v ON v.tenant_id=r.tenant_id AND v.route_id=r.id ";
    private final org.springframework.jdbc.core.RowMapper<Route> routeMapper=(r,n)->new Route(r.getObject("id",UUID.class),r.getObject("version_id",UUID.class),r.getString("code"),r.getString("name"),r.getString("domain"),r.getInt("version"),r.getObject("effective_from",LocalDate.class),Arrays.asList((UUID[])r.getArray("approvers").getArray()));
    public List<Route> routes(UUID tenant){return tenants.inScopedTenant(tenant,a->{if(!access.has(tenant,"workflow.manage")&&!access.has(tenant,"time.configuration.manage")&&!access.has(tenant,"overtime.configuration.manage")&&!access.has(tenant,"payroll.configuration.view")&&!access.has(tenant,"recruitment.configuration.view"))access.require(tenant,"leave.configuration.manage");return jdbc.query(ROUTES+"WHERE r.tenant_id=? AND v.version=r.latest_version ORDER BY r.name LIMIT 200",routeMapper,tenant);});}
    public List<Route> routeVersions(UUID tenant){return tenants.inScopedTenant(tenant,a->{if(!access.has(tenant,"workflow.manage")&&!access.has(tenant,"time.configuration.manage")&&!access.has(tenant,"overtime.configuration.manage")&&!access.has(tenant,"payroll.configuration.view")&&!access.has(tenant,"recruitment.configuration.view"))access.require(tenant,"leave.configuration.manage");return jdbc.query(ROUTES+"WHERE r.tenant_id=? ORDER BY r.name,v.version DESC LIMIT 1000",routeMapper,tenant);});}
    public Route publish(UUID tenant,UUID id,RouteInput input){return tenants.inScopedTenant(tenant,a->{access.require(tenant,"workflow.manage");access.requireScope(a,null,null);employees.lockTenant(tenant);
        valid(new HashSet<>(input.approvers()).size()==input.approvers().size(),"Each approver must appear only once in a route.");for(UUID approver:input.approvers()){directory.requirePermission(a,approver,"workflow.act");String financialPermission=switch(input.domain()){case "PAYROLL_SALARY" -> "payroll.salary.approve";case "PAYROLL_RUN" -> "payroll.run.approve";case "PAYROLL_INPUT" -> "payroll.input.approve";case "PAYROLL_ADVANCE" -> "payroll.advance.approve";case "PAYROLL_SETTLEMENT" -> "payroll.settlement.approve";case "RECRUITMENT_REQUISITION" -> "recruitment.requisition.approve";case "RECRUITMENT_SELECTION" -> "recruitment.selection.approve";case "RECRUITMENT_OFFER" -> "recruitment.offer.approve";default -> null;};if(financialPermission!=null)directory.requirePermission(a,approver,financialPermission);}
        UUID route=id==null?UUID.randomUUID():id;int next=1;
        if(id==null){valid(input.expectedVersion()==0,"New routes begin at version zero.");jdbc.update("INSERT INTO workflow_routes(id,tenant_id,code,name,domain,latest_version) VALUES(?,?,?,?,?,1)",route,tenant,input.code(),input.name(),input.domain());}
        else{var existing=jdbc.query(ROUTES+"WHERE r.tenant_id=? AND r.id=? AND v.version=r.latest_version",routeMapper,tenant,id);valid(existing.size()==1,"Workflow route not found.");Route old=existing.getFirst();valid(old.version()==input.expectedVersion()&&old.domain().equals(input.domain())&&old.code().equals(input.code()),"Route changed, or its immutable key differs.");next=old.version()+1;jdbc.update("UPDATE workflow_routes SET name=?,latest_version=? WHERE tenant_id=? AND id=?",input.name(),next,tenant,id);}
        UUID version=UUID.randomUUID();jdbc.update("INSERT INTO workflow_route_versions(id,tenant_id,route_id,version,approvers,effective_from) VALUES(?,?,?,?,?::uuid[],?)",version,tenant,route,next,"{"+String.join(",",input.approvers().stream().map(UUID::toString).toList())+"}",input.effectiveFrom());audit.record(a,"workflow.route.published",route);
        return jdbc.queryForObject(ROUTES+"WHERE r.tenant_id=? AND v.id=?",routeMapper,tenant,version);
    });}
    public void requireRoute(UUID tenant,UUID version,String domain,LocalDate day){valid(Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM workflow_route_versions v JOIN workflow_routes r ON r.tenant_id=v.tenant_id AND r.id=v.route_id WHERE v.tenant_id=? AND v.id=? AND r.domain=? AND r.status='ACTIVE' AND v.effective_from<=?)",Boolean.class,tenant,version,domain,day)),"An active, effective workflow version is required for this request.");}
    public UUID open(Membership actor,UUID routeVersion,String domain,UUID resource,UUID employee,UUID branch,UUID entity,String title,LocalDate day){
        UUID tenant=actor.tenantId();requireRoute(tenant,routeVersion,domain,day);UUID requester=directory.ownMembership(actor);Route route=jdbc.queryForObject(ROUTES+"WHERE r.tenant_id=? AND v.id=?",routeMapper,tenant,routeVersion);
        valid(!route.approvers().contains(requester),"The configured route includes the requester. Independent approval is required; ask HR to publish an appropriate route.");
        UUID id=UUID.randomUUID();jdbc.update("INSERT INTO workflow_instances(id,tenant_id,route_version_id,domain,resource_id,employee_id,branch_id,legal_entity_id,requester_id,approvers,title,status) VALUES(?,?,?,?,?,?,?,?,?,?::uuid[],?,'PENDING')",id,tenant,routeVersion,domain,resource,employee,branch,entity,requester,"{"+String.join(",",route.approvers().stream().map(UUID::toString).toList())+"}",title);
        notices.create(tenant,route.approvers().getFirst(),"workflow.assigned","Approval requested",title,"/approvals","workflow:"+id+":assigned:0");audit.record(actor,"workflow.submitted",id);return id;
    }
    private static final String REQUESTS="SELECT w.*,COALESCE(e.display_name,CASE WHEN w.domain='PAYROLL_RUN' THEN 'Payroll group' ELSE 'Recruitment' END) display_name FROM workflow_instances w LEFT JOIN employees e ON e.tenant_id=w.tenant_id AND e.id=w.employee_id ";
    private Request request(java.sql.ResultSet r,UUID membership)throws java.sql.SQLException{UUID[] approvers=(UUID[])r.getArray("approvers").getArray();int current=r.getInt("current_step");return new Request(r.getObject("id",UUID.class),r.getString("domain"),r.getObject("resource_id",UUID.class),r.getObject("employee_id",UUID.class),r.getString("display_name"),r.getString("title"),r.getString("status"),r.getLong("version"),current,approvers.length,r.getString("status").equals("PENDING")&&current<approvers.length&&approvers[current].equals(membership),r.getTimestamp("created_at").toInstant());}
    public List<Request> inbox(UUID tenant){return tenants.inScopedTenant(tenant,a->{access.require(tenant,"workflow.view");UUID membership=directory.ownMembership(a);return jdbc.query(REQUESTS+"WHERE w.tenant_id=? AND ?=ANY(w.approvers) AND (w.domain LIKE 'RECRUITMENT_%' OR has_permission(w.tenant_id,'employee.profile.view')) ORDER BY w.created_at DESC LIMIT 200",(r,n)->request(r,membership),tenant,membership);});}
    public List<Map<String,Object>> history(UUID tenant,UUID id){return tenants.inScopedTenant(tenant,a->{access.require(tenant,"workflow.view");UUID membership=directory.ownMembership(a);var requests=jdbc.query(REQUESTS+"WHERE w.tenant_id=? AND w.id=? AND (?=ANY(w.approvers) OR w.requester_id=?)",(r,n)->request(r,membership),tenant,id,membership,membership);if(requests.isEmpty())throw new ApiException(HttpStatus.NOT_FOUND,"WORKFLOW_NOT_FOUND","Request not found.");Request request=requests.getFirst();if(request.domain().startsWith("PAYROLL_")||request.domain().startsWith("RECRUITMENT_")){WorkflowDomain handler=domains.orderedStream().filter(d->d.supports(request.domain())).findFirst().orElseThrow(()->new ApiException(HttpStatus.CONFLICT,"WORKFLOW_HANDLER_REQUIRED","Request details unavailable."));handler.context(a,request.domain(),request.resourceId());}return com.company.hrerp.shared.api.ApiValues.rows(jdbc.queryForList("SELECT action,step,comments,created_at FROM workflow_actions WHERE tenant_id=? AND instance_id=? ORDER BY created_at,id LIMIT 100",tenant,id));});}
    public Object context(UUID tenant,UUID id){return tenants.inScopedTenant(tenant,a->{access.require(tenant,"workflow.view");UUID membership=directory.ownMembership(a);var rows=jdbc.query(REQUESTS+"WHERE w.tenant_id=? AND w.id=? AND (?=ANY(w.approvers) OR w.requester_id=?)",(r,n)->request(r,membership),tenant,id,membership,membership);if(rows.isEmpty())throw new ApiException(HttpStatus.NOT_FOUND,"WORKFLOW_NOT_FOUND","Request not found.");Request request=rows.getFirst();WorkflowDomain handler=domains.orderedStream().filter(d->d.supports(request.domain())).findFirst().orElseThrow(()->new ApiException(HttpStatus.CONFLICT,"WORKFLOW_HANDLER_REQUIRED","Request details unavailable."));return handler.context(a,request.domain(),request.resourceId());});}
    public void cancelInTransaction(Membership actor,UUID id,String reason){
        UUID own=directory.ownMembership(actor);valid(jdbc.update("UPDATE workflow_instances SET status='CANCELLED',version=version+1 WHERE tenant_id=? AND id=? AND requester_id=? AND status='PENDING'",actor.tenantId(),id,own)==1,"Pending request could not be withdrawn.");
        jdbc.update("INSERT INTO workflow_actions(id,tenant_id,instance_id,step,action,comments,actor_id) VALUES(?,?,?,0,'CANCELLED',?,?)",UUID.randomUUID(),actor.tenantId(),id,reason,actor.userId());audit.record(actor,"workflow.withdrawn",id);
    }
    public Request decide(UUID tenant,UUID id,Decision input){return tenants.inScopedTenant(tenant,a->{access.require(tenant,"workflow.act");access.require(tenant,"workflow.view");employees.lockTenant(tenant);UUID membership=directory.ownMembership(a);
        var rows=jdbc.queryForList("SELECT * FROM workflow_instances WHERE tenant_id=? AND id=?",tenant,id);if(rows.isEmpty())throw new ApiException(HttpStatus.NOT_FOUND,"WORKFLOW_NOT_FOUND","Approval request not found.");Map<String,Object> row=rows.getFirst();
        access.requireScope(a,(UUID)row.get("branch_id"),(UUID)row.get("legal_entity_id"));
        Request current=jdbc.queryForObject(REQUESTS+"WHERE w.tenant_id=? AND w.id=?",(r,n)->request(r,membership),tenant,id);
        if(!current.domain().startsWith("RECRUITMENT_"))access.require(tenant,"employee.profile.view");valid(current.status().equals("PENDING")&&current.version()==input.version(),"Request changed or is no longer pending.");if(!current.myTurn())throw new ApiException(HttpStatus.FORBIDDEN,"APPROVER_NOT_ASSIGNED","Only the assigned approver for the current step may decide this request.");
        valid(!row.get("requester_id").equals(membership),"Self approval is not allowed.");boolean approve=input.action().equals("APPROVE");boolean terminal=!approve||current.currentStep()+1==current.totalSteps();
        WorkflowDomain handler=domains.orderedStream().filter(d->d.supports(current.domain())).findFirst().orElseThrow(()->new ApiException(HttpStatus.CONFLICT,"WORKFLOW_HANDLER_REQUIRED","This request type has no active domain handler."));handler.authorizeDecision(a,current.domain(),current.resourceId());if(terminal)handler.decided(a,current.domain(),current.resourceId(),approve);
        String state=terminal?(approve?"APPROVED":"REJECTED"):"PENDING";int step=approve?current.currentStep()+1:current.currentStep();
        jdbc.update("UPDATE workflow_instances SET status=?,current_step=?,version=version+1 WHERE tenant_id=? AND id=?",state,step,tenant,id);
        jdbc.update("INSERT INTO workflow_actions(id,tenant_id,instance_id,step,action,comments,actor_id) VALUES(?,?,?,?,?,?,?)",UUID.randomUUID(),tenant,id,current.currentStep(),input.action(),input.comments(),a.userId());
        if(terminal)notices.create(tenant,(UUID)row.get("requester_id"),"workflow.decided","Request "+state.toLowerCase(Locale.ROOT),current.title(),current.domain().startsWith("RECRUITMENT_")?"/recruitment/requisitions":"/self-service","workflow:"+id+":decision:"+current.version());
        else {UUID[] approvers;try{approvers=(UUID[])((java.sql.Array)row.get("approvers")).getArray();}catch(java.sql.SQLException ex){throw new IllegalStateException(ex);}notices.create(tenant,approvers[step],"workflow.assigned","Approval requested",current.title(),"/approvals","workflow:"+id+":assigned:"+step);}
        audit.record(a,"workflow."+input.action().toLowerCase(Locale.ROOT),id);return jdbc.queryForObject(REQUESTS+"WHERE w.tenant_id=? AND w.id=?",(r,n)->request(r,membership),tenant,id);
    });}
}



