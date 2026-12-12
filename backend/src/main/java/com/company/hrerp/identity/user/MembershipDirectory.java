package com.company.hrerp.identity.user;

import com.company.hrerp.employee.EmployeeRepository;
import com.company.hrerp.identity.authorization.AccessService;
import com.company.hrerp.platform.tenant.TenantMembershipRepository.Membership;
import com.company.hrerp.shared.exception.ApiException;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class MembershipDirectory {
    public record Entry(UUID id,String name,String status) {}
    private final JdbcTemplate jdbc;
    private final AccessService access;
    private final EmployeeRepository employees;
    public MembershipDirectory(JdbcTemplate jdbc,AccessService access,EmployeeRepository employees){this.jdbc=jdbc;this.access=access;this.employees=employees;}
    public UUID ownMembership(Membership actor){return jdbc.queryForObject("SELECT id FROM tenant_memberships WHERE tenant_id=? AND user_id=? AND status='ACTIVE'",UUID.class,actor.tenantId(),actor.userId());}
    public List<Entry> entries(Membership actor){
        if(!access.has(actor.tenantId(),"employee.account.manage")&&!access.has(actor.tenantId(),"onboarding.create")&&!access.has(actor.tenantId(),"onboarding.template.manage")&&!access.has(actor.tenantId(),"recruitment.job.manage")&&!access.has(actor.tenantId(),"recruitment.interview.schedule")&&!access.has(actor.tenantId(),"recruitment.assessment.manage"))access.require(actor.tenantId(),"workflow.manage");
        List<Entry> result=jdbc.query("SELECT * FROM authorized_membership_directory(?)",(r,n)->new Entry(r.getObject(1,UUID.class),r.getString(2),r.getString(3)),actor.tenantId());
        if(actor.accessScope().equals("TENANT"))return result;
        UUID own=ownMembership(actor);
        var named=new org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate(jdbc);
        var parameters=new org.springframework.jdbc.core.namedparam.MapSqlParameterSource().addValue("tenant",actor.tenantId()).addValue("actor",actor.userId());
        Set<UUID> visible=new HashSet<>(named.queryForList("SELECT membership_id FROM employee_user_links WHERE tenant_id=:tenant AND status='ACTIVE' AND employee_id IN("+employees.visibleEmployeeIdsSql(actor)+")",parameters,UUID.class));
        visible.add(own);
        return result.stream().filter(entry->visible.contains(entry.id())).toList();
    }
    public Entry requireAssignable(Membership actor,UUID membership){return entries(actor).stream().filter(e->e.id().equals(membership)).findFirst().orElseThrow(()->new ApiException(HttpStatus.BAD_REQUEST,"ASSIGNEE_NOT_AUTHORIZED","Select an active, authorized tenant user."));}
    public void requirePermission(Membership actor,UUID membership,String permission){
        requireAssignable(actor,membership);
        if(!jdbc.queryForList("SELECT permission_code FROM authorized_membership_permissions(?,?)",String.class,actor.tenantId(),membership).contains(permission))
            throw new ApiException(HttpStatus.BAD_REQUEST,"ASSIGNEE_PERMISSION_REQUIRED","The selected user lacks the permission needed for this task.");
    }
}

