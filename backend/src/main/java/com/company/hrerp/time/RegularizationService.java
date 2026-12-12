package com.company.hrerp.time;

import com.company.hrerp.time.TimeDtos.*;
import com.company.hrerp.shared.api.ApiValues;
import com.company.hrerp.employee.*;
import com.company.hrerp.identity.authorization.AccessService;
import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import com.company.hrerp.platform.tenant.TenantMembershipRepository.Membership;
import com.company.hrerp.shared.audit.AuditService;
import com.company.hrerp.shared.exception.ApiException;
import com.company.hrerp.shared.workflow.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class RegularizationService implements WorkflowDomain {
    private final TenantTransactions tenants;private final AccessService access;private final EmployeeRepository employees;private final EmployeeSelfService ess;
    private final TimeService time;private final WorkflowService workflows;private final JdbcTemplate jdbc;private final AuditService audit;
    public RegularizationService(TenantTransactions tenants,AccessService access,EmployeeRepository employees,EmployeeSelfService ess,TimeService time,WorkflowService workflows,JdbcTemplate jdbc,AuditService audit){this.tenants=tenants;this.access=access;this.employees=employees;this.ess=ess;this.time=time;this.workflows=workflows;this.jdbc=jdbc;this.audit=audit;}
    private void valid(boolean ok,String message){if(!ok)throw new ApiException(HttpStatus.CONFLICT,"REGULARIZATION_CONFLICT",message);}
    public Map<String,Object> create(UUID tenant,RegularizationInput in){return tenants.inScopedTenant(tenant,a->{access.require(tenant,"ess.attendance.regularize");access.require(tenant,"ess.attendance.view");access.require(tenant,"ess.profile.view");employees.lockTenant(tenant);UUID own=ess.own(a).id();Schedule s=time.schedule(tenant,in.scheduleId());
        if(!s.employeeId().equals(own))throw new ApiException(HttpStatus.NOT_FOUND,"SCHEDULE_NOT_FOUND","Schedule not found.");
        valid(s.status().equals("ACTIVE")&&time.employmentMatches(tenant,s),"Correction requires an active schedule with the correct dated employment assignment.");
        var prior=jdbc.queryForList("SELECT * FROM attendance_regularization_requests WHERE tenant_id=? AND employee_id=? AND request_key=?",tenant,own,in.requestKey());
        if(!prior.isEmpty()){Map<String,Object> p=prior.getFirst();valid(p.get("schedule_id").equals(s.id())&&p.get("punch_type").equals(in.punchType())&&((Timestamp)p.get("occurred_at")).toInstant().equals(in.occurredAt())&&p.get("reason").equals(in.reason().trim()),"This request key was used for another correction.");return view(tenant,(UUID)p.get("id"));}
        time.open(tenant,s.legalEntityId(),s.workDate());AttendancePolicy p=time.snapshot(tenant,s.id()).attendancePolicy();Shift sh=time.snapshot(tenant,s.id()).shift();
        valid(p.regularizationDeadlineDays()!=null&&p.regularizationRouteVersionId()!=null,"Regularization is not enabled with an approval route in this schedule's policy.");
        valid(!LocalDate.now(ZoneId.of(s.timeZone())).isAfter(s.workDate().plusDays(p.regularizationDeadlineDays())),"The configured correction deadline has passed.");
        valid(s.endAt().isBefore(Instant.now())&&!in.occurredAt().isAfter(Instant.now()),"Request a correction after the shift has finished.");
        valid(!in.occurredAt().isBefore(s.startAt().minusSeconds(sh.clockInBeforeMinutes()*60L))&&!in.occurredAt().isAfter(s.endAt().plusSeconds(sh.clockOutAfterMinutes()*60L)),"The requested event is outside the shift association window.");
        UUID id=UUID.randomUUID();jdbc.update("INSERT INTO attendance_regularization_requests(id,tenant_id,schedule_id,employee_id,request_key,route_version_id,punch_type,occurred_at,reason,status,created_by) VALUES(?,?,?,?,?,?,?,?,?,'PENDING',?)",id,tenant,s.id(),own,in.requestKey(),p.regularizationRouteVersionId(),in.punchType(),Timestamp.from(in.occurredAt()),in.reason().trim(),a.userId());
        workflows.open(a,p.regularizationRouteVersionId(),"REGULARIZATION",id,own,s.branchId(),s.legalEntityId(),"Attendance correction · "+s.workDate(),s.workDate());audit.record(a,"attendance.regularization.submitted",id);return view(tenant,id);
    });}
    private Map<String,Object> view(UUID tenant,UUID id){return ApiValues.dates(jdbc.queryForMap("SELECT r.id,r.schedule_id,r.punch_type,r.occurred_at,r.reason,r.status,r.created_at,w.id workflow_id FROM attendance_regularization_requests r LEFT JOIN workflow_instances w ON w.tenant_id=r.tenant_id AND w.resource_id=r.id AND w.domain='REGULARIZATION' WHERE r.tenant_id=? AND r.id=?",tenant,id));}
    public List<Map<String,Object>> list(UUID tenant,boolean own){return tenants.inScopedTenant(tenant,a->{UUID employee=null;if(own){access.require(tenant,"ess.attendance.view");employee=ess.own(a).id();}else access.require(tenant,"attendance.view");
        return ApiValues.rows(jdbc.queryForList("SELECT r.id,r.schedule_id,s.work_date,r.punch_type,r.occurred_at,r.reason,r.status,r.created_at FROM attendance_regularization_requests r JOIN employee_shift_occurrences s ON s.tenant_id=r.tenant_id AND s.id=r.schedule_id WHERE r.tenant_id=? AND (CAST(? AS uuid) IS NULL OR r.employee_id=?) ORDER BY r.created_at DESC LIMIT 200",tenant,employee,employee));
    });}
    @Override public boolean supports(String domain){return domain.equals("REGULARIZATION");}
    @Override public Object context(Membership actor,String domain,UUID resource){Map<String,Object> request=view(actor.tenantId(),resource);Schedule s=time.schedule(actor.tenantId(),(UUID)request.get("schedule_id"));access.requireScope(actor,s.branchId(),s.legalEntityId());return Map.of("correction",request,"schedule",s,"policy",time.snapshot(actor.tenantId(),s.id()).attendancePolicy());}
    @Override public void decided(Membership actor,String domain,UUID id,boolean approved){
        UUID tenant=actor.tenantId();Map<String,Object> request=jdbc.queryForMap("SELECT * FROM attendance_regularization_requests WHERE tenant_id=? AND id=?",tenant,id);valid(request.get("status").equals("PENDING"),"Correction request is no longer pending.");Schedule s=time.schedule(tenant,(UUID)request.get("schedule_id"));access.requireScope(actor,s.branchId(),s.legalEntityId());time.open(tenant,s.legalEntityId(),s.workDate());
        jdbc.update("UPDATE attendance_regularization_requests SET status=? WHERE tenant_id=? AND id=?",approved?"APPROVED":"REJECTED",tenant,id);
        if(approved){jdbc.update("INSERT INTO attendance_adjustments(id,tenant_id,schedule_id,request_id,punch_type,occurred_at,approved_by) VALUES(?,?,?,?,?,?,?)",UUID.randomUUID(),tenant,s.id(),id,request.get("punch_type"),request.get("occurred_at"),actor.userId());time.process(actor,s);}
        audit.record(actor,approved?"attendance.regularization.applied":"attendance.regularization.rejected",id);
    }
}
