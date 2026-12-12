package com.company.hrerp.employee;

import com.company.hrerp.identity.authorization.AccessService;
import com.company.hrerp.identity.user.MembershipDirectory;
import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import com.company.hrerp.shared.audit.AuditService;
import com.company.hrerp.shared.exception.ApiException;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class EmployeeAccountService {
    public record Link(UUID id,UUID membershipId,String name,String status) {}
    private final TenantTransactions tenants;private final EmployeeRepository employees;private final AccessService access;
    private final MembershipDirectory directory;private final JdbcTemplate jdbc;private final AuditService audit;
    public EmployeeAccountService(TenantTransactions tenants,EmployeeRepository employees,AccessService access,MembershipDirectory directory,JdbcTemplate jdbc,AuditService audit){this.tenants=tenants;this.employees=employees;this.access=access;this.directory=directory;this.jdbc=jdbc;this.audit=audit;}
    public List<Link> list(UUID tenant,UUID employee){return tenants.inScopedTenant(tenant,actor->{
        access.require(tenant,"employee.account.manage");required(actor,employee);
        var names=directory.entries(actor);
        return jdbc.query("SELECT id,membership_id,status FROM employee_user_links WHERE tenant_id=? AND employee_id=? ORDER BY created_at DESC",(r,n)->{
            UUID membership=r.getObject(2,UUID.class);return new Link(r.getObject(1,UUID.class),membership,names.stream().filter(e->e.id().equals(membership)).map(MembershipDirectory.Entry::name).findFirst().orElse("Inactive tenant account"),r.getString(3));},tenant,employee);
    });}
    public Link link(UUID tenant,UUID employee,UUID membership){return tenants.inScopedTenant(tenant,actor->{
        access.require(tenant,"employee.account.manage");employees.lockTenant(tenant);var e=required(actor,employee);
        if(e.recordStatus().equals("DRAFT"))throw new ApiException(HttpStatus.BAD_REQUEST,"DRAFT_ACCOUNT_LINK","Publish the employee record before linking an account.");
        var target=directory.requireAssignable(actor,membership);
        var existing=jdbc.queryForList("SELECT id FROM employee_user_links WHERE tenant_id=? AND employee_id=? AND membership_id=? AND status='ACTIVE'",UUID.class,tenant,employee,membership);
        if(!existing.isEmpty())return new Link(existing.getFirst(),membership,target.name(),"ACTIVE");
        UUID id=UUID.randomUUID();jdbc.update("INSERT INTO employee_user_links(id,tenant_id,employee_id,membership_id,status) VALUES(?,?,?,?,'ACTIVE')",id,tenant,employee,membership);
        audit.record(actor,"employee.account.linked",employee);return new Link(id,membership,target.name(),"ACTIVE");
    });}
    public void unlink(UUID tenant,UUID employee,UUID link){tenants.inScopedTenant(tenant,actor->{
        access.require(tenant,"employee.account.manage");employees.lockTenant(tenant);required(actor,employee);
        if(jdbc.update("UPDATE employee_user_links SET status='INACTIVE',updated_at=now() WHERE tenant_id=? AND employee_id=? AND id=? AND status='ACTIVE'",tenant,employee,link)!=1)throw new ApiException(HttpStatus.NOT_FOUND,"LINK_NOT_FOUND","Active link not found.");
        audit.record(actor,"employee.account.unlinked",employee);return null;
    });}
    private EmployeeDtos.Employee required(com.company.hrerp.platform.tenant.TenantMembershipRepository.Membership actor,UUID employee){return employees.find(actor,employee).orElseThrow(()->new ApiException(HttpStatus.NOT_FOUND,"EMPLOYEE_NOT_FOUND","Employee not found in your authorized scope."));}
}
