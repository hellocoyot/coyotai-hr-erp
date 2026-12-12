package com.company.hrerp.employee;

import com.company.hrerp.employee.EmployeeDtos.*;
import com.company.hrerp.identity.authorization.AccessService;
import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import com.company.hrerp.platform.tenant.TenantMembershipRepository.Membership;
import com.company.hrerp.shared.audit.AuditService;
import com.company.hrerp.shared.exception.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class EmployeeSelfService {
    public static final Set<String> EDITABLE=Set.of("mobileNumber","alternateMobile","personalEmail","addresses","emergencyContacts");
    public record Profile(Employee employee,PersonalView personal,Map<String,String> policies) {}
    public record Dashboard(Employee employee,long pendingOnboarding,long incompleteTasks,long unreadNotifications) {}
    public record ContactPatch(@NotNull @Size(min=1,max=5) Set<String> fields,
            @Email @Size(max=254) String personalEmail,@Size(max=30) String mobileNumber,@Size(max=30) String alternateMobile,
            @Size(max=2) List<@Valid Address> addresses,@Size(max=10) List<@Valid Contact> emergencyContacts,
            @NotNull @PositiveOrZero Long version) {}
    public record PolicyInput(@NotNull @Size(max=5) Map<String,@Pattern(regexp="READ_ONLY|DIRECT_EDIT|APPROVAL_REQUIRED") String> policies) {}
    private final TenantTransactions tenants;private final AccessService access;private final EmployeeRepository employees;
    private final EmployeeService service;private final JdbcTemplate jdbc;private final AuditService audit;
    public EmployeeSelfService(TenantTransactions tenants,AccessService access,EmployeeRepository employees,EmployeeService service,JdbcTemplate jdbc,AuditService audit){this.tenants=tenants;this.access=access;this.employees=employees;this.service=service;this.jdbc=jdbc;this.audit=audit;}
    public Employee own(Membership actor){
        var ids=jdbc.queryForList("SELECT employee_id FROM employee_user_links WHERE tenant_id=? AND status='ACTIVE' AND membership_id IN(SELECT id FROM tenant_memberships WHERE tenant_id=? AND user_id=? AND status='ACTIVE')",UUID.class,actor.tenantId(),actor.tenantId(),actor.userId());
        if(ids.size()!=1)throw new ApiException(HttpStatus.NOT_FOUND,"EMPLOYEE_LINK_REQUIRED","Your account is not linked to an employee record in this organization.");
        Membership own=new Membership(actor.tenantId(),actor.code(),actor.name(),actor.status(),actor.deploymentType(),actor.userId(),"OWN");
        Employee e=employees.find(own,ids.getFirst()).orElseThrow(()->new ApiException(HttpStatus.NOT_FOUND,"EMPLOYEE_NOT_FOUND","Your linked employee is unavailable."));
        if(e.recordStatus().equals("DRAFT"))throw new ApiException(HttpStatus.FORBIDDEN,"EMPLOYEE_DRAFT","Self-service is unavailable for draft employee records.");
        return e;
    }
    public Profile profile(UUID tenant){return tenants.inScopedTenant(tenant,actor->{
        access.require(tenant,"ess.profile.view");Employee e=own(actor);
        return new Profile(e,service.readPersonal(actor,e.id(),e.version()),policiesInTransaction(tenant));
    });}
    public Dashboard dashboard(UUID tenant){return tenants.inScopedTenant(tenant,actor->{
        access.require(tenant,"ess.dashboard.view");access.require(tenant,"ess.profile.view");Employee e=own(actor);
        long pending=Objects.requireNonNull(jdbc.queryForObject("SELECT count(*) FROM onboarding_instances WHERE tenant_id=? AND employee_id=? AND status='IN_PROGRESS'",Long.class,tenant,e.id()));
        long tasks=Objects.requireNonNull(jdbc.queryForObject("SELECT count(*) FROM onboarding_tasks t JOIN onboarding_instances i ON i.tenant_id=t.tenant_id AND i.id=t.instance_id WHERE t.tenant_id=? AND t.employee_id=? AND i.status='IN_PROGRESS' AND t.status NOT IN ('COMPLETED','SKIPPED','CANCELLED')",Long.class,tenant,e.id()));
        long notices=Objects.requireNonNull(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE tenant_id=? AND read_at IS NULL",Long.class,tenant));
        return new Dashboard(e,pending,tasks,notices);
    });}
    public Profile update(UUID tenant,ContactPatch body){return tenants.inScopedTenant(tenant,actor->{
        access.require(tenant,"ess.profile.view");access.require(tenant,"ess.profile.update");employees.lockTenant(tenant);Employee e=own(actor);
        Map<String,String> policies=policiesInTransaction(tenant);
        if(!EDITABLE.containsAll(body.fields()))throw new ApiException(HttpStatus.BAD_REQUEST,"ESS_FIELD_NOT_ALLOWED","Only configured contact fields may be changed through self-service.");
        for(String field:body.fields()){
            String policy=policies.get(field);
            if(policy.equals("APPROVAL_REQUIRED"))throw new ApiException(HttpStatus.CONFLICT,"APPROVAL_SERVICE_REQUIRED","This field requires HR approval. Approval requests are not yet available; contact HR.");
            if(!policy.equals("DIRECT_EDIT"))throw new ApiException(HttpStatus.FORBIDDEN,"ESS_FIELD_READ_ONLY","A submitted field is read-only under your organization's policy.");
        }
        PersonalView prior=service.readPersonal(actor,e.id(),e.version());
        Personal p=prior.personal()==null?new Personal(null,null,null,null,null,null,null,null,null,null,null):prior.personal();
        Personal next=new Personal(p.dateOfBirth(),p.gender(),body.fields().contains("personalEmail")?body.personalEmail():p.personalEmail(),
            body.fields().contains("mobileNumber")?body.mobileNumber():p.mobileNumber(),body.fields().contains("alternateMobile")?body.alternateMobile():p.alternateMobile(),p.bloodGroup(),p.maritalStatus(),p.nationality(),p.qualification(),p.previousExperienceMonths(),p.previousEmployer());
        if(body.fields().contains("addresses")&&body.addresses()==null || body.fields().contains("emergencyContacts")&&body.emergencyContacts()==null)throw new ApiException(HttpStatus.BAD_REQUEST,"ESS_SECTION_REQUIRED","Provide the selected contact section, or an empty list to clear it.");
        service.bump(tenant,e.id(),body.version());
        service.savePersonal(tenant,e.id(),next,body.fields().contains("addresses")?body.addresses():null,body.fields().contains("emergencyContacts")?body.emergencyContacts():null);
        jdbc.update("INSERT INTO employee_profile_change_events(id,tenant_id,employee_id,changed_fields,actor_id) VALUES(?,?,?,?::text[],?)",UUID.randomUUID(),tenant,e.id(),"{"+String.join(",",body.fields().stream().sorted().toList())+"}",actor.userId());
        audit.record(actor,"ess.profile.updated",e.id());Employee updated=own(actor);
        return new Profile(updated,service.readPersonal(actor,e.id(),updated.version()),policies);
    });}
    public Map<String,String> policies(UUID tenant){return tenants.inScopedTenant(tenant,actor->{
        access.require(tenant,"configuration.manage");return policiesInTransaction(tenant);
    });}
    public Map<String,String> policies(UUID tenant,PolicyInput body){return tenants.inTenant(tenant,actor->{
        access.require(tenant,"configuration.manage");employees.lockTenant(tenant);
        if(!EDITABLE.containsAll(body.policies().keySet())||body.policies().containsValue(null))throw new ApiException(HttpStatus.BAD_REQUEST,"ESS_POLICY_INVALID","Select supported contact fields and update policies.");
        body.policies().forEach((field,policy)->jdbc.update("INSERT INTO ess_field_policies(tenant_id,field_key,policy) VALUES(?,?,?) ON CONFLICT(tenant_id,field_key) DO UPDATE SET policy=excluded.policy",tenant,field,policy));
        audit.record(actor,"ess.field-policy.updated",tenant);return policiesInTransaction(tenant);
    });}
    private Map<String,String> policiesInTransaction(UUID tenant){
        Map<String,String> result=new TreeMap<>();EDITABLE.forEach(key->result.put(key,"READ_ONLY"));
        jdbc.query("SELECT field_key,policy FROM ess_field_policies WHERE tenant_id=?",(org.springframework.jdbc.core.RowCallbackHandler)r->result.put(r.getString(1),r.getString(2)),tenant);
        return result;
    }
}
