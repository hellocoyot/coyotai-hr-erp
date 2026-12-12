package com.company.hrerp.time;

import com.company.hrerp.time.TimeDtos.*;
import com.company.hrerp.time.TimeDtos.Process;
import com.company.hrerp.time.TimeDtos.Period;
import com.company.hrerp.employee.*;
import com.company.hrerp.employee.EmployeeDtos.Page;
import com.company.hrerp.identity.authorization.AccessService;
import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import com.company.hrerp.platform.tenant.TenantMembershipRepository.Membership;
import com.company.hrerp.shared.audit.AuditService;
import com.company.hrerp.shared.exception.ApiException;
import java.sql.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.*;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

@Service
public class TimeService {
    private final TenantTransactions tenants;private final AccessService access;private final EmployeeRepository employees;
    private final EmployeeSelfService ess;private final JdbcTemplate jdbc;private final NamedParameterJdbcTemplate named;
    private final AuditService audit;private final JsonMapper json;
    public TimeService(TenantTransactions tenants,AccessService access,EmployeeRepository employees,EmployeeSelfService ess,JdbcTemplate jdbc,AuditService audit,JsonMapper json){
        this.tenants=tenants;this.access=access;this.employees=employees;this.ess=ess;this.jdbc=jdbc;this.named=new NamedParameterJdbcTemplate(jdbc);this.audit=audit;this.json=json;
    }
    private ApiException missing(){return new ApiException(HttpStatus.NOT_FOUND,"TIME_RECORD_NOT_FOUND","The time record is unavailable in your authorized scope.");}
    private void valid(boolean condition,String code,String message){if(!condition)throw new ApiException(HttpStatus.CONFLICT,code,message);}
    private void admin(Membership actor){access.requireScope(actor,null,null);}
    private void hr(Membership actor,String permission){access.require(actor.tenantId(),permission);access.require(actor.tenantId(),"employee.profile.view");}
    private void ownAccess(Membership actor){access.require(actor.tenantId(),"ess.attendance.view");access.require(actor.tenantId(),"ess.profile.view");}
    private String encode(Object value){return json.writeValueAsString(value);}
    private Configuration decode(String text){return json.readValue(text,Configuration.class);}
    private static Instant instant(ResultSet r,String key)throws SQLException{Timestamp t=r.getTimestamp(key);return t==null?null:t.toInstant();}
    private static UUID id(ResultSet r,String key)throws SQLException{return r.getObject(key,UUID.class);}
    private static final String DEFINITIONS="SELECT d.id,d.kind,d.code,d.name,d.status,v.version,v.id version_id,v.effective_from,v.configuration FROM time_definitions d JOIN time_definition_versions v ON v.tenant_id=d.tenant_id AND v.definition_id=d.id ";
    private Definition definition(ResultSet r)throws SQLException{return new Definition(id(r,"id"),r.getString("kind"),r.getString("code"),r.getString("name"),r.getString("status"),r.getInt("version"),id(r,"version_id"),r.getObject("effective_from",LocalDate.class),decode(r.getString("configuration")));}
    public List<Definition> definitions(UUID tenant,String kind){return tenants.inScopedTenant(tenant,a->{
        access.require(tenant,"time.configuration.view");
        return jdbc.query(DEFINITIONS+"WHERE d.tenant_id=? AND v.version=d.latest_version AND (CAST(? AS text) IS NULL OR d.kind=?) ORDER BY d.kind,d.name LIMIT 500",(r,n)->definition(r),tenant,kind,kind);
    });}
    public List<Definition> definitionVersions(UUID tenant){return tenants.inScopedTenant(tenant,a->{access.require(tenant,"time.configuration.view");return jdbc.query(DEFINITIONS+"WHERE d.tenant_id=? ORDER BY d.kind,d.name,v.version DESC LIMIT 2000",(r,n)->definition(r),tenant);});}
    private Definition version(UUID tenant,UUID versionId,String kind,LocalDate date){
        var rows=jdbc.query(DEFINITIONS+"WHERE d.tenant_id=? AND v.id=? AND d.kind=?",(r,n)->definition(r),tenant,versionId,kind);
        if(rows.isEmpty())throw missing();Definition d=rows.getFirst();valid(d.status().equals("ACTIVE"),"CONFIGURATION_INACTIVE","A selected time definition is inactive.");
        valid(!date.isBefore(d.effectiveFrom()),"CONFIGURATION_NOT_EFFECTIVE","A selected version is not effective on the schedule date.");return d;
    }
    public Definition publish(UUID tenant,UUID definitionId,DefinitionInput input){return tenants.inScopedTenant(tenant,a->{
        access.require(tenant,"time.configuration.manage");access.require(tenant,"time.configuration.view");admin(a);employees.lockTenant(tenant);validateConfiguration(tenant,input);
        UUID target=definitionId==null?UUID.randomUUID():definitionId;int next=1;
        if(definitionId!=null){var prior=jdbc.query(DEFINITIONS+"WHERE d.tenant_id=? AND d.id=? AND v.version=d.latest_version",(r,n)->definition(r),tenant,target);if(prior.isEmpty())throw missing();Definition p=prior.getFirst();
            valid(p.version()==input.expectedVersion(),"VERSION_CONFLICT","Configuration changed. Reload before publishing.");valid(p.code().equals(input.code())&&p.kind().equals(input.kind()),"IMMUTABLE_DEFINITION_KEY","Code and kind cannot change.");
            valid(!input.effectiveFrom().isBefore(p.effectiveFrom()),"INVALID_EFFECTIVE_DATE","A new version cannot start before the previous version.");next=p.version()+1;
            jdbc.update("UPDATE time_definitions SET name=?,latest_version=? WHERE tenant_id=? AND id=?",input.name().trim(),next,tenant,target);
        }else {valid(input.expectedVersion()==0,"VERSION_CONFLICT","A new definition must start at version zero.");jdbc.update("INSERT INTO time_definitions(id,tenant_id,kind,code,name,latest_version) VALUES(?,?,?,?,?,1)",target,tenant,input.kind(),input.code(),input.name().trim());}
        UUID v=UUID.randomUUID();jdbc.update("INSERT INTO time_definition_versions(id,tenant_id,definition_id,version,effective_from,configuration,created_by) VALUES(?,?,?,?,?,?::jsonb,?)",v,tenant,target,next,input.effectiveFrom(),encode(input.configuration()),a.userId());
        audit.record(a,"time.configuration.published",target);return version(tenant,v,input.kind(),input.effectiveFrom());
    });}
    private void reference(UUID tenant,String table,UUID id){if(id!=null)valid(Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM "+table+" WHERE tenant_id=? AND id=? AND status='ACTIVE')",Boolean.class,tenant,id)),"INVALID_APPLICABILITY","Applicability must reference an active record in this tenant.");}
    private void validateConfiguration(UUID tenant,DefinitionInput in){
        Configuration c=in.configuration();int present=(c.workCalendar()==null?0:1)+(c.holidayCalendar()==null?0:1)+(c.shift()==null?0:1)+(c.attendancePolicy()==null?0:1);
        valid(present==1,"INVALID_CONFIGURATION","Provide exactly one configuration section for the selected kind.");
        switch(in.kind()) {
            case "WORK_CALENDAR" -> {valid(c.workCalendar()!=null,"INVALID_CONFIGURATION","A work calendar section is required.");WorkCalendar w=c.workCalendar();
                valid(w.workingPattern().size()%7==0,"INVALID_CYCLE","Work patterns must contain whole weeks, up to eight weeks.");valid(!w.exceptions().containsValue(null),"INVALID_EXCEPTION","Calendar exception values cannot be empty.");reference(tenant,"branches",w.branchId());reference(tenant,"employee_categories",w.employeeCategoryId());}
            case "HOLIDAY_CALENDAR" -> {valid(c.holidayCalendar()!=null,"INVALID_CONFIGURATION","A holiday calendar section is required.");HolidayCalendar h=c.holidayCalendar();Set<LocalDate> dates=new HashSet<>();
                for(Holiday holiday:h.holidays()){valid(holiday.date().getYear()==h.year()&&dates.add(holiday.date()),"DUPLICATE_OR_INVALID_HOLIDAY","Holidays must have unique dates in the configured year.");valid(holiday.optional()==holiday.type().equals("OPTIONAL"),"INVALID_OPTIONAL_HOLIDAY","Optional status must agree with the holiday type.");}reference(tenant,"branches",h.branchId());}
            case "SHIFT" -> {valid(c.shift()!=null,"INVALID_CONFIGURATION","A shift section is required.");Shift s=c.shift();long duration=Duration.between(s.startTime(),s.endTime()).toMinutes();if(duration<=0)duration+=1440;
                valid(s.expectedMinutes()<=duration-s.unpaidBreakMinutes(),"INVALID_SHIFT_HOURS","Expected minutes must fit the shift after unpaid breaks.");valid(s.type().equals("OVERNIGHT")==!s.endTime().isAfter(s.startTime())||s.type().equals("ROTATIONAL")||s.type().equals("FLEXIBLE"),"INVALID_OVERNIGHT_SHIFT","Use an overnight shift for a shift that ends on the following day.");}
            case "ATTENDANCE_POLICY" -> {valid(c.attendancePolicy()!=null,"INVALID_CONFIGURATION","An attendance policy section is required.");AttendancePolicy p=c.attendancePolicy();valid(p.halfDayMinutes()<=p.fullDayMinutes(),"INVALID_POLICY_HOURS","Half-day minutes cannot exceed full-day minutes.");valid((p.regularizationDeadlineDays()==null)==(p.regularizationRouteVersionId()==null),"INVALID_REGULARIZATION_POLICY","Set both a correction deadline and approval route, or leave both disabled.");if(p.regularizationRouteVersionId()!=null)valid(Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM workflow_route_versions v JOIN workflow_routes r ON r.tenant_id=v.tenant_id AND r.id=v.route_id WHERE v.tenant_id=? AND v.id=? AND r.domain='REGULARIZATION' AND r.status='ACTIVE' AND v.effective_from<=?)",Boolean.class,tenant,p.regularizationRouteVersionId(),in.effectiveFrom())),"INVALID_REGULARIZATION_ROUTE","Choose an effective regularization approval route in this tenant.");}
            default -> throw new ApiException(HttpStatus.BAD_REQUEST,"INVALID_DEFINITION_KIND","Unknown time definition kind.");
        }
    }
    public Definition status(UUID tenant,UUID id,DefinitionStatus input){return tenants.inScopedTenant(tenant,a->{
        access.require(tenant,"time.configuration.manage");access.require(tenant,"time.configuration.view");admin(a);employees.lockTenant(tenant);
        valid(jdbc.update("UPDATE time_definitions SET status=? WHERE tenant_id=? AND id=? AND latest_version=?",input.status(),tenant,id,input.expectedVersion())==1,"VERSION_CONFLICT","Definition changed or is unavailable.");audit.record(a,"time.configuration.status",id);
        return jdbc.queryForObject(DEFINITIONS+"WHERE d.tenant_id=? AND d.id=? AND v.version=d.latest_version",(r,n)->definition(r),tenant,id);
    });}

    private static final String SCHEDULES="SELECT s.*,e.display_name,e.employee_code,s.snapshot->>'shiftName' shift_name FROM employee_shift_occurrences s JOIN employees e ON e.tenant_id=s.tenant_id AND e.id=s.employee_id ";
    private static final RowMapper<Schedule> SCHEDULE_MAPPER=(r,n)->new Schedule(id(r,"id"),id(r,"employee_id"),r.getString("display_name"),r.getString("employee_code"),r.getObject("work_date",LocalDate.class),id(r,"legal_entity_id"),id(r,"branch_id"),id(r,"department_id"),r.getString("time_zone"),instant(r,"start_at"),instant(r,"end_at"),r.getString("day_type"),id(r,"shift_version_id"),id(r,"work_calendar_version_id"),id(r,"holiday_calendar_version_id"),id(r,"policy_version_id"),r.getString("shift_name"),r.getString("reason"),r.getString("status"));
    Schedule schedule(UUID tenant,UUID schedule){return jdbc.query(SCHEDULES+"WHERE s.tenant_id=? AND s.id=?",SCHEDULE_MAPPER,tenant,schedule).stream().findFirst().orElseThrow(this::missing);}
    private void range(LocalDate from,LocalDate to,int maximum){valid(!to.isBefore(from)&&ChronoUnit.DAYS.between(from,to)<maximum,"INVALID_DATE_RANGE","Choose an ordered date range of at most "+maximum+" days.");}
    private Instant zoned(LocalDate date,LocalTime time,ZoneId zone){LocalDateTime local=LocalDateTime.of(date,time);var offsets=zone.getRules().getValidOffsets(local);valid(offsets.size()==1,"AMBIGUOUS_SHIFT_TIME","This shift falls in a daylight-saving gap or overlap. Choose unambiguous shift times.");return local.toInstant(offsets.getFirst());}
    private record Employment(UUID id,UUID assignment,UUID entity,UUID branch,UUID department,UUID category,String recordStatus) {}
    private Employment employment(Membership actor,UUID employee,LocalDate day){
        var rows=jdbc.query("""
            SELECT em.id,a.id assignment_id,em.legal_entity_id,a.branch_id,a.department_id,em.employee_category_id,e.record_status FROM employee_employments em
            JOIN employee_assignments a ON a.tenant_id=em.tenant_id AND a.employment_id=em.id AND a.employee_id=em.employee_id
            JOIN employees e ON e.tenant_id=em.tenant_id AND e.id=em.employee_id
            WHERE em.tenant_id=? AND em.employee_id=? AND e.record_status<>'DRAFT' AND em.date_of_joining<=?
            AND em.effective_from<=? AND (em.effective_to IS NULL OR em.effective_to>=?)
            AND a.effective_from<=? AND (a.effective_to IS NULL OR a.effective_to>=?) AND em.employment_status IN ('ACTIVE','NOTICE_PERIOD')
            """,(r,n)->new Employment(id(r,"id"),id(r,"assignment_id"),id(r,"legal_entity_id"),id(r,"branch_id"),id(r,"department_id"),id(r,"employee_category_id"),r.getString("record_status")),actor.tenantId(),employee,day,day,day,day,day);
        if(rows.size()!=1)throw new ApiException(HttpStatus.CONFLICT,"NO_EFFECTIVE_EMPLOYMENT","An employee needs one active employment and organization assignment for every scheduled date.");
        Employment e=rows.getFirst();access.requireScope(actor,e.branch(),e.entity());return e;
    }
    public List<Schedule> assign(UUID tenant,Assignment input,boolean preview){return tenants.inScopedTenant(tenant,a->{
        hr(a,"time.schedule.manage");access.require(tenant,"time.schedule.view");employees.lockTenant(tenant);range(input.fromDate(),input.toDate(),93);
        valid(new HashSet<>(input.employeeIds()).size()==input.employeeIds().size(),"DUPLICATE_EMPLOYEE","Choose each employee once.");
        ZoneId zone;try{zone=ZoneId.of(input.timeZone());}catch(DateTimeException ex){throw new ApiException(HttpStatus.BAD_REQUEST,"INVALID_TIME_ZONE","Choose an IANA time zone.");}
        var prior=jdbc.query(SCHEDULES+"WHERE s.tenant_id=? AND s.assignment_key=? ORDER BY s.work_date,s.employee_id",SCHEDULE_MAPPER,tenant,input.requestKey());
        if(!prior.isEmpty()){
            valid(prior.size()==input.employeeIds().size()*(ChronoUnit.DAYS.between(input.fromDate(),input.toDate())+1)&&prior.stream().allMatch(s->input.employeeIds().contains(s.employeeId())&&!s.workDate().isBefore(input.fromDate())&&!s.workDate().isAfter(input.toDate())&&s.shiftVersionId().equals(input.shiftVersionId())&&s.workCalendarVersionId().equals(input.workCalendarVersionId())&&Objects.equals(s.holidayCalendarVersionId(),input.holidayCalendarVersionId())&&s.policyVersionId().equals(input.policyVersionId())&&s.timeZone().equals(input.timeZone())&&s.reason().equals(input.reason())),"IDEMPOTENCY_CONFLICT","This assignment request key was already used for different schedules.");return prior;
        }
        List<Schedule> resolved=new ArrayList<>();
        for(UUID employee:input.employeeIds())for(LocalDate day=input.fromDate();!day.isAfter(input.toDate());day=day.plusDays(1)){
            Employment em=employment(a,employee,day);Definition shift=version(tenant,input.shiftVersionId(),"SHIFT",day),work=version(tenant,input.workCalendarVersionId(),"WORK_CALENDAR",day),policy=version(tenant,input.policyVersionId(),"ATTENDANCE_POLICY",day);
            valid(em.recordStatus().equals("ACTIVE")||day.isBefore(LocalDate.now(zone)),"EMPLOYEE_RECORD_INACTIVE","Inactive employee records may only receive historical schedules before today. Record status and dated employment remain independent.");
            Definition holiday=input.holidayCalendarVersionId()==null?null:version(tenant,input.holidayCalendarVersionId(),"HOLIDAY_CALENDAR",day);
            WorkCalendar wc=work.configuration().workCalendar();Shift sh=shift.configuration().shift();
            valid(policy.configuration().attendancePolicy().fullDayMinutes()<=sh.expectedMinutes(),"POLICY_SHIFT_MISMATCH","The attendance policy full-day threshold cannot exceed this shift's expected minutes.");
            valid((wc.branchId()==null||wc.branchId().equals(em.branch()))&&(wc.employeeCategoryId()==null||wc.employeeCategoryId().equals(em.category())),"CALENDAR_NOT_APPLICABLE","The work calendar does not apply to this employee's dated assignment.");
            String dayType=wc.exceptions().getOrDefault(day,wc.workingPattern().get(Math.floorMod(ChronoUnit.DAYS.between(wc.cycleAnchor(),day),wc.workingPattern().size())))?"WORKING":"WEEKLY_OFF";
            if(holiday!=null){HolidayCalendar hc=holiday.configuration().holidayCalendar();valid(hc.year()==day.getYear()&&(hc.branchId()==null||hc.branchId().equals(em.branch())),"HOLIDAY_CALENDAR_NOT_APPLICABLE","The holiday calendar must match the schedule year and branch.");
                LocalDate holidayDate=day;Optional<Holiday> h=hc.holidays().stream().filter(x->x.date().equals(holidayDate)&&!x.optional()).findFirst();
                if(h.isPresent()&&(!dayType.equals("WEEKLY_OFF")||hc.overlapRule().equals("HOLIDAY_WINS")))dayType=h.get().halfDay()?"HALF_HOLIDAY":"HOLIDAY";
            }
            Instant start=zoned(day,sh.startTime(),zone),end=zoned(sh.endTime().isAfter(sh.startTime())?day:day.plusDays(1),sh.endTime(),zone);
            valid(Duration.between(start,end).toMinutes()-sh.unpaidBreakMinutes()>=sh.expectedMinutes(),"SHIFT_DURATION_CONFLICT","The resolved shift duration cannot meet its expected minutes in this time zone. Configure an appropriate shift for this date.");
            long overlaps=jdbc.queryForObject("SELECT count(*) FROM employee_shift_occurrences WHERE tenant_id=? AND employee_id=? AND status='ACTIVE' AND (work_date=? OR (start_at<?::timestamptz+make_interval(mins=>greatest(?::int,(snapshot->'shift'->>'minimumRestMinutes')::int)) AND end_at>?::timestamptz-make_interval(mins=>greatest(?::int,(snapshot->'shift'->>'minimumRestMinutes')::int))))",Long.class,tenant,employee,day,Timestamp.from(end),sh.minimumRestMinutes(),Timestamp.from(start),sh.minimumRestMinutes());
            valid(overlaps==0,"SCHEDULE_CONFLICT","A schedule overlaps this date or the minimum-rest window. Existing schedules are retained.");
            valid(resolved.stream().filter(s->s.employeeId().equals(employee)).noneMatch(s->s.startAt().isBefore(end.plusSeconds(sh.minimumRestMinutes()*60L))&&s.endAt().isAfter(start.minusSeconds(sh.minimumRestMinutes()*60L))),"SCHEDULE_CONFLICT","The proposed shifts do not satisfy the minimum rest period.");
            open(tenant,em.entity(),day);UUID occurrence=UUID.randomUUID();
            Schedule s=new Schedule(occurrence,employee,"","",day,em.entity(),em.branch(),em.department(),zone.getId(),start,end,dayType,input.shiftVersionId(),input.workCalendarVersionId(),input.holidayCalendarVersionId(),input.policyVersionId(),shift.name(),input.reason());resolved.add(s);
            if(!preview){Map<String,Object> snapshot=new LinkedHashMap<>();snapshot.put("shiftName",shift.name());snapshot.put("shift",sh);snapshot.put("policy",policy.configuration().attendancePolicy());snapshot.put("workCalendar",wc);if(holiday!=null)snapshot.put("holidayCalendar",holiday.configuration().holidayCalendar());
                jdbc.update("""
                    INSERT INTO employee_shift_occurrences(id,tenant_id,employee_id,work_date,assignment_key,employment_id,employee_assignment_id,legal_entity_id,branch_id,department_id,shift_version_id,work_calendar_version_id,holiday_calendar_version_id,policy_version_id,time_zone,start_at,end_at,day_type,snapshot,reason,created_by)
                    VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?::jsonb,?,?)
                    """,occurrence,tenant,employee,day,input.requestKey(),em.id(),em.assignment(),em.entity(),em.branch(),em.department(),input.shiftVersionId(),input.workCalendarVersionId(),input.holidayCalendarVersionId(),input.policyVersionId(),zone.getId(),Timestamp.from(start),Timestamp.from(end),dayType,encode(snapshot),input.reason(),a.userId());
            }
        }
        if(!preview)audit.record(a,"time.schedules.assigned",input.requestKey());return resolved;
    });}
    public Page<Schedule> schedules(UUID tenant,boolean own,LocalDate from,LocalDate to,UUID employee,UUID branch,UUID department,int page,int size){return tenants.inScopedTenant(tenant,a->{
        UUID selected=employee;if(own){ownAccess(a);selected=ess.own(a).id();}else hr(a,"time.schedule.view");
        return schedulePage(tenant,from,to,selected,branch,department,page,size);
    });}
    public Page<Schedule> overtimeSchedules(UUID tenant,LocalDate from,LocalDate to,int page,int size){return tenants.inScopedTenant(tenant,a->{access.require(tenant,"ess.overtime.view");access.require(tenant,"ess.profile.view");return schedulePage(tenant,from,to,ess.own(a).id(),null,null,page,size);});}
    private Page<Schedule> schedulePage(UUID tenant,LocalDate from,LocalDate to,UUID employee,UUID branch,UUID department,int page,int size){
        range(from,to,367);int p=Math.max(0,page),s=Math.max(1,Math.min(100,size));var params=new MapSqlParameterSource("tenant",tenant).addValue("from",from).addValue("to",to).addValue("limit",s).addValue("offset",(long)p*s);
        String where=" WHERE s.tenant_id=:tenant AND s.status='ACTIVE' AND s.work_date BETWEEN :from AND :to";UUID[] ids={employee,branch,department};String[] columns={"s.employee_id","s.branch_id","s.department_id"};for(int i=0;i<ids.length;i++)if(ids[i]!=null){where+=" AND "+columns[i]+"=:f"+i;params.addValue("f"+i,ids[i]);}
        Long total=named.queryForObject("SELECT count(*) FROM employee_shift_occurrences s"+where,params,Long.class);
        return new Page<>(named.query(SCHEDULES+where+" ORDER BY s.work_date DESC,e.display_name,s.id LIMIT :limit OFFSET :offset",params,SCHEDULE_MAPPER),total==null?0:total,p,s);
    }
    void open(UUID tenant,UUID entity,LocalDate day){valid(jdbc.queryForObject("SELECT count(*) FROM attendance_periods WHERE tenant_id=? AND legal_entity_id=? AND ? BETWEEN from_date AND to_date AND status='FINALIZED'",Long.class,tenant,entity,day)==0,"ATTENDANCE_FINALIZED","Attendance is finalized. An authorized user must reopen the period with a reason.");}
    Configuration snapshot(UUID tenant,UUID schedule){String value=jdbc.queryForObject("SELECT snapshot::text FROM employee_shift_occurrences WHERE tenant_id=? AND id=?",String.class,tenant,schedule);var tree=json.readTree(value);return new Configuration(null,null,json.treeToValue(tree.get("shift"),Shift.class),json.treeToValue(tree.get("policy"),AttendancePolicy.class));}
    public Punch record(UUID tenant,PunchInput input){return tenants.inScopedTenant(tenant,a->{hr(a,"attendance.punch.record");employees.lockTenant(tenant);Schedule s=schedule(tenant,input.scheduleId());access.requireScope(a,s.branchId(),s.legalEntityId());return record(a,s,input.source(),input.sourceId(),input.eventKey(),input.punchType(),input.occurredAt());});}
    public Punch webPunch(UUID tenant,WebPunch input){return tenants.inScopedTenant(tenant,a->{
        ownAccess(a);access.require(tenant,"ess.attendance.punch");employees.lockTenant(tenant);var profile=ess.own(a);UUID own=profile.id();Schedule s=schedule(tenant,input.scheduleId());if(!s.employeeId().equals(own))throw missing();valid(profile.recordStatus().equals("ACTIVE")&&employmentMatches(tenant,s),"EMPLOYMENT_NOT_ELIGIBLE","Web punching requires an active employee and the current dated employment assignment for this schedule.");
        valid(snapshot(tenant,s.id()).attendancePolicy().webPunchAllowed(),"WEB_PUNCH_DISABLED","Web attendance punching is disabled by this schedule's policy.");
        var prior=punchByKey(tenant,"WEB",a.userId().toString(),input.requestKey().toString());if(prior.isPresent()){valid(prior.get().punchType().equals(input.punchType())&&sameSchedule(tenant,prior.get().id(),s.id()),"IDEMPOTENCY_CONFLICT","The punch key was used for a different action.");return prior.get();}
        return record(a,s,"WEB",a.userId().toString(),input.requestKey().toString(),input.punchType(),Instant.now());
    });}
    private boolean sameSchedule(UUID tenant,UUID event,UUID schedule){return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM attendance_raw_events WHERE tenant_id=? AND id=? AND schedule_id=?)",Boolean.class,tenant,event,schedule));}
    private static final RowMapper<Punch> PUNCH_MAPPER=(r,n)->new Punch(id(r,"id"),r.getString("source"),r.getString("source_id"),r.getString("event_key"),r.getString("punch_type"),instant(r,"occurred_at"),instant(r,"recorded_at"));
    private Optional<Punch> punchByKey(UUID tenant,String source,String sourceId,String key){return jdbc.query("SELECT * FROM attendance_raw_events WHERE tenant_id=? AND source=? AND source_id=? AND event_key=?",PUNCH_MAPPER,tenant,source,sourceId,key).stream().findFirst();}
    private Punch record(Membership actor,Schedule schedule,String source,String sourceId,String key,String type,Instant at){
        at=at.truncatedTo(ChronoUnit.MICROS);
        UUID tenant=actor.tenantId();Optional<Punch> prior=punchByKey(tenant,source,sourceId,key);
        if(prior.isPresent()){Punch p=prior.get();valid(p.punchType().equals(type)&&p.occurredAt().equals(at)&&sameSchedule(tenant,p.id(),schedule.id()),"IDEMPOTENCY_CONFLICT","The source event key was used for a different punch.");return p;}
        valid(schedule.status().equals("ACTIVE"),"SCHEDULE_CANCELLED","Choose an active schedule.");open(tenant,schedule.legalEntityId(),schedule.workDate());Shift sh=snapshot(tenant,schedule.id()).shift();
        valid(!at.isBefore(schedule.startAt().minusSeconds(sh.clockInBeforeMinutes()*60L))&&!at.isAfter(schedule.endAt().plusSeconds(sh.clockOutAfterMinutes()*60L)),"PUNCH_OUTSIDE_SHIFT_WINDOW","The event is outside the configured schedule association window.");
        valid(!at.isAfter(Instant.now().plusSeconds(60)),"FUTURE_PUNCH","An attendance event cannot be in the future.");
        UUID id=UUID.randomUUID();jdbc.update("INSERT INTO attendance_raw_events(id,tenant_id,employee_id,schedule_id,source,source_id,event_key,punch_type,occurred_at,recorded_by) VALUES(?,?,?,?,?,?,?,?,?,?)",id,tenant,schedule.employeeId(),schedule.id(),source,sourceId,key,type,Timestamp.from(at),actor.userId());audit.record(actor,"attendance.punch.recorded",id);
        return jdbc.queryForObject("SELECT * FROM attendance_raw_events WHERE tenant_id=? AND id=?",PUNCH_MAPPER,tenant,id);
    }
    private List<Punch> punches(UUID tenant,UUID schedule){return jdbc.query("""
        SELECT id,source,source_id,event_key,punch_type,occurred_at,recorded_at FROM attendance_raw_events WHERE tenant_id=? AND schedule_id=?
        UNION ALL SELECT id,'APPROVED_CORRECTION',request_id::text,request_id::text,punch_type,occurred_at,created_at FROM attendance_adjustments WHERE tenant_id=? AND schedule_id=?
        ORDER BY occurred_at,recorded_at,id
        """,PUNCH_MAPPER,tenant,schedule,tenant,schedule);}
    private List<Map<String,Object>> datedOrganizations(UUID tenant,Schedule s){return jdbc.queryForList("""
        SELECT em.legal_entity_id,a.branch_id FROM employee_employments em JOIN employee_assignments a ON a.tenant_id=em.tenant_id AND a.employment_id=em.id AND a.employee_id=em.employee_id
        WHERE em.tenant_id=? AND em.employee_id=? AND em.employment_status IN ('ACTIVE','NOTICE_PERIOD') AND em.date_of_joining<=?
        AND em.effective_from<=? AND (em.effective_to IS NULL OR em.effective_to>=?) AND a.effective_from<=? AND (a.effective_to IS NULL OR a.effective_to>=?)
        """,tenant,s.employeeId(),s.workDate(),s.workDate(),s.workDate(),s.workDate(),s.workDate());}
    boolean employmentMatches(UUID tenant,Schedule s){var organizations=datedOrganizations(tenant,s);return organizations.size()==1&&organizations.getFirst().get("legal_entity_id").equals(s.legalEntityId())&&organizations.getFirst().get("branch_id").equals(s.branchId());}
    public List<Daily> process(UUID tenant,Process input){return tenants.inScopedTenant(tenant,a->{hr(a,"attendance.process");access.require(tenant,"attendance.view");employees.lockTenant(tenant);List<Daily> result=new ArrayList<>();for(UUID id:new LinkedHashSet<>(input.scheduleIds()))result.add(process(a,schedule(tenant,id)));return result;});}
    Daily process(Membership actor,Schedule s){
        UUID tenant=actor.tenantId();access.requireScope(actor,s.branchId(),s.legalEntityId());open(tenant,s.legalEntityId(),s.workDate());
        valid(s.status().equals("ACTIVE"),"SCHEDULE_CANCELLED","Cancelled schedules cannot be processed.");
        valid(s.endAt().isBefore(Instant.now()),"SHIFT_NOT_FINISHED","Process attendance only after the scheduled shift has finished.");
        Configuration c=snapshot(tenant,s.id());List<Punch> events=punches(tenant,s.id());
        List<LeaveLink> leave=jdbc.query("SELECT r.id,d.units,d.session FROM leave_request_days d JOIN leave_requests r ON r.tenant_id=d.tenant_id AND r.id=d.request_id WHERE d.tenant_id=? AND d.schedule_id=? AND r.status='APPROVED' AND d.units>0 ORDER BY r.id",(r,n)->new LeaveLink(id(r,"id"),r.getBigDecimal("units"),r.getString("session")),tenant,s.id());
        java.math.BigDecimal units=leave.stream().map(LeaveLink::units).reduce(java.math.BigDecimal.ZERO,java.math.BigDecimal::add);
        boolean fullRelief=units.compareTo(s.dayType().equals("HALF_HOLIDAY")?new java.math.BigDecimal("0.5"):java.math.BigDecimal.ONE)>=0;
        Schedule effective=s;Shift effectiveShift=c.shift();AttendancePolicy effectivePolicy=c.attendancePolicy();
        if(!leave.isEmpty()&&!fullRelief){
            // AM/PM sessions divide the resolved shift at its elapsed-time midpoint.
            // Both the required hours and fixed unpaid break scale with remaining work.
            Instant middle=s.startAt().plusSeconds(Duration.between(s.startAt(),s.endAt()).getSeconds()/2);boolean morning=leave.getFirst().session().equals("AM");
            effective=new Schedule(s.id(),s.employeeId(),s.employeeName(),s.employeeCode(),s.workDate(),s.legalEntityId(),s.branchId(),s.departmentId(),s.timeZone(),morning?middle:s.startAt(),morning?s.endAt():middle,s.dayType(),s.shiftVersionId(),s.workCalendarVersionId(),s.holidayCalendarVersionId(),s.policyVersionId(),s.shiftName(),s.reason());
            Shift sh=c.shift();AttendancePolicy p=c.attendancePolicy();int expected=Math.max(1,sh.expectedMinutes()/2),required=Math.max(1,p.fullDayMinutes()/2);
            effectiveShift=new Shift(sh.type(),sh.startTime(),sh.endTime(),expected,sh.unpaidBreakMinutes()/2,sh.clockInBeforeMinutes(),sh.clockOutAfterMinutes(),sh.minimumRestMinutes());
            effectivePolicy=new AttendancePolicy(required,Math.min(required,Math.max(1,p.halfDayMinutes()/2)),p.lateGraceMinutes(),p.earlyGraceMinutes(),p.duplicateWindowSeconds(),p.webPunchAllowed(),p.inferUnknownDirection());
        }
        Calculation calc=AttendanceCalculator.calculate(effective,effectiveShift,effectivePolicy,events);
        if(!leave.isEmpty()){
            List<String> exceptions=new ArrayList<>(calc.exceptions());String status=calc.status();
            if(fullRelief){status="ON_LEAVE";if(events.isEmpty())exceptions.clear();else exceptions.add("LEAVE_WORK_CONFLICT");}
            else {exceptions.add("PARTIAL_LEAVE");if(calc.firstIn()!=null&&calc.firstIn().isBefore(effective.startAt())||calc.lastOut()!=null&&calc.lastOut().isAfter(effective.endAt()))exceptions.add("LEAVE_WORK_CONFLICT");}
            calc=new Calculation(calc.normalized(),calc.pairs(),calc.grossMinutes(),calc.breakMinutes(),calc.netMinutes(),calc.lateMinutes(),calc.earlyMinutes(),calc.firstIn(),calc.lastOut(),status,List.copyOf(exceptions),leave);
        }
        var organizations=datedOrganizations(tenant,s);if(organizations.size()!=1||!employmentMatches(tenant,s)){
            List<String> exceptions=new ArrayList<>(calc.exceptions());String state=calc.status();if(organizations.isEmpty()){state="NOT_SCHEDULED";if(!events.isEmpty()||!leave.isEmpty())exceptions.add("EMPLOYMENT_CONFLICT");}else exceptions.add("ASSIGNMENT_CONFLICT");
            calc=new Calculation(calc.normalized(),calc.pairs(),calc.grossMinutes(),calc.breakMinutes(),calc.netMinutes(),calc.lateMinutes(),calc.earlyMinutes(),calc.firstIn(),calc.lastOut(),state,List.copyOf(exceptions),leave);
        }
        String encoded=encode(calc);var prior=jdbc.queryForList("SELECT id,calculation::text FROM attendance_daily_records WHERE tenant_id=? AND schedule_id=? ORDER BY revision DESC LIMIT 1",tenant,s.id());
        if(!prior.isEmpty()&&json.readTree((String)prior.getFirst().get("calculation")).equals(json.readTree(encoded)))return daily(tenant,(UUID)prior.getFirst().get("id"));
        int next=jdbc.queryForObject("SELECT coalesce(max(revision),0)+1 FROM attendance_daily_records WHERE tenant_id=? AND schedule_id=?",Integer.class,tenant,s.id());UUID id=UUID.randomUUID();
        jdbc.update("""
            INSERT INTO attendance_daily_records(id,tenant_id,schedule_id,employee_id,work_date,revision,policy_version_id,attendance_status,gross_minutes,break_minutes,net_minutes,late_minutes,early_minutes,first_in,last_out,exceptions,calculation,created_by)
            VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?::text[],?::jsonb,?)
            """,id,tenant,s.id(),s.employeeId(),s.workDate(),next,s.policyVersionId(),calc.status(),calc.grossMinutes(),calc.breakMinutes(),calc.netMinutes(),calc.lateMinutes(),calc.earlyMinutes(),calc.firstIn()==null?null:Timestamp.from(calc.firstIn()),calc.lastOut()==null?null:Timestamp.from(calc.lastOut()),"{"+String.join(",",calc.exceptions())+"}",encoded,actor.userId());
        audit.record(actor,"attendance.calculated",id);return daily(tenant,id);
    }
    public void recalculateInTransaction(Membership actor,UUID scheduleId){Schedule s=schedule(actor.tenantId(),scheduleId);if(s.endAt().isBefore(Instant.now()))process(actor,s);}
    private static final String DAILY="SELECT d.*,s.branch_id,s.department_id,e.display_name,e.employee_code FROM attendance_daily_records d JOIN employee_shift_occurrences s ON s.tenant_id=d.tenant_id AND s.id=d.schedule_id JOIN employees e ON e.tenant_id=d.tenant_id AND e.id=d.employee_id ";
    private static final RowMapper<Daily> DAILY_MAPPER=(r,n)->new Daily(id(r,"id"),id(r,"schedule_id"),id(r,"employee_id"),r.getString("display_name"),r.getString("employee_code"),r.getObject("work_date",LocalDate.class),id(r,"branch_id"),id(r,"department_id"),r.getInt("revision"),id(r,"policy_version_id"),r.getString("attendance_status"),r.getInt("gross_minutes"),r.getInt("break_minutes"),r.getInt("net_minutes"),r.getInt("late_minutes"),r.getInt("early_minutes"),instant(r,"first_in"),instant(r,"last_out"),Arrays.asList((String[])r.getArray("exceptions").getArray()),instant(r,"created_at"));
    private Daily daily(UUID tenant,UUID id){return jdbc.queryForObject(DAILY+"WHERE d.tenant_id=? AND d.id=?",DAILY_MAPPER,tenant,id);}
    public Detail detail(UUID tenant,UUID scheduleId,boolean own){return tenants.inScopedTenant(tenant,a->{
        if(own)ownAccess(a);else hr(a,"attendance.view");Schedule s=schedule(tenant,scheduleId);if(own&&!s.employeeId().equals(ess.own(a).id()))throw missing();if(!own)access.requireScope(a,s.branchId(),s.legalEntityId());
        List<Daily> revisions=jdbc.query(DAILY+"WHERE d.tenant_id=? AND d.schedule_id=? ORDER BY d.revision DESC LIMIT 100",DAILY_MAPPER,tenant,s.id());
        Calculation calc=revisions.isEmpty()?null:json.readValue(jdbc.queryForObject("SELECT calculation::text FROM attendance_daily_records WHERE tenant_id=? AND id=?",String.class,tenant,revisions.getFirst().id()),Calculation.class);
        return new Detail(s,punches(tenant,s.id()),revisions,calc,com.company.hrerp.shared.api.ApiValues.rows(jdbc.queryForList("SELECT action,reason,created_at FROM time_schedule_actions WHERE tenant_id=? AND schedule_id=? ORDER BY created_at,id",tenant,s.id())));
    });}
    public void cancelSchedule(UUID tenant,UUID id,ScheduleCancel input){tenants.inScopedTenant(tenant,a->{hr(a,"time.schedule.manage");employees.lockTenant(tenant);Schedule s=schedule(tenant,id);access.requireScope(a,s.branchId(),s.legalEntityId());open(tenant,s.legalEntityId(),s.workDate());valid(s.status().equals("ACTIVE"),"SCHEDULE_CANCELLED","This schedule is already cancelled.");
        valid(jdbc.queryForObject("SELECT count(*) FROM attendance_raw_events WHERE tenant_id=? AND schedule_id=?",Long.class,tenant,id)==0&&jdbc.queryForObject("SELECT count(*) FROM attendance_daily_records WHERE tenant_id=? AND schedule_id=?",Long.class,tenant,id)==0,"SCHEDULE_HAS_ATTENDANCE","Recorded or calculated attendance must retain its original schedule. Use regularization and controlled review instead.");
        valid(jdbc.queryForObject("SELECT count(*) FROM leave_request_days d JOIN leave_requests r ON r.tenant_id=d.tenant_id AND r.id=d.request_id WHERE d.tenant_id=? AND d.schedule_id=? AND r.status IN ('PENDING_APPROVAL','APPROVED')",Long.class,tenant,id)==0,"SCHEDULE_HAS_LEAVE","Resolve pending or approved leave before changing this schedule.");
        valid(jdbc.queryForObject("SELECT count(*) FROM attendance_regularization_requests WHERE tenant_id=? AND schedule_id=? AND status='PENDING'",Long.class,tenant,id)==0,"SCHEDULE_HAS_REQUESTS","Resolve pending correction requests before changing this schedule.");
        jdbc.update("UPDATE employee_shift_occurrences SET status='CANCELLED' WHERE tenant_id=? AND id=?",tenant,id);jdbc.update("INSERT INTO time_schedule_actions(id,tenant_id,schedule_id,action,reason,actor_id) VALUES(?,?,?,'CANCELLED',?,?)",UUID.randomUUID(),tenant,id,input.reason().trim(),a.userId());audit.record(a,"time.schedule.cancelled",id);return null;
    });}
    public Page<Daily> dailyList(UUID tenant,boolean own,LocalDate from,LocalDate to,UUID employee,UUID branch,UUID department,String status,String exception,String search,int page,int size){return tenants.inScopedTenant(tenant,a->{
        UUID selected=employee;if(own){ownAccess(a);selected=ess.own(a).id();}else hr(a,"attendance.view");range(from,to,367);
        int p=Math.max(0,page),s=Math.max(1,Math.min(100,size));var args=new MapSqlParameterSource("tenant",tenant).addValue("from",from).addValue("to",to).addValue("limit",s).addValue("offset",(long)p*s);
        String where=" WHERE d.tenant_id=:tenant AND d.work_date BETWEEN :from AND :to AND NOT EXISTS(SELECT 1 FROM attendance_daily_records newer WHERE newer.tenant_id=d.tenant_id AND newer.schedule_id=d.schedule_id AND newer.revision>d.revision)";
        UUID[] ids={selected,branch,department};String[] columns={"d.employee_id","s.branch_id","s.department_id"};for(int i=0;i<ids.length;i++)if(ids[i]!=null){where+=" AND "+columns[i]+"=:f"+i;args.addValue("f"+i,ids[i]);}
        if(status!=null&&!status.isBlank()){where+=" AND d.attendance_status=:status";args.addValue("status",status);}if(exception!=null&&!exception.isBlank()){where+=" AND :exception=ANY(d.exceptions)";args.addValue("exception",exception);}
        if(search!=null&&!search.isBlank()){valid(search.length()<=200,"SEARCH_TOO_LONG","Search using at most 200 characters.");where+=" AND (e.display_name ILIKE :search ESCAPE '!' OR e.employee_code ILIKE :search ESCAPE '!')";args.addValue("search","%"+search.trim().replace("!","!!").replace("%","!%").replace("_","!_")+"%");}
        Long count=named.queryForObject("SELECT count(*) FROM attendance_daily_records d JOIN employee_shift_occurrences s ON s.tenant_id=d.tenant_id AND s.id=d.schedule_id JOIN employees e ON e.tenant_id=d.tenant_id AND e.id=d.employee_id"+where,args,Long.class);
        return new Page<>(named.query(DAILY+where+" ORDER BY d.work_date DESC,e.display_name,d.id LIMIT :limit OFFSET :offset",args,DAILY_MAPPER),count==null?0:count,p,s);
    });}
    public Map<String,Long> summary(UUID tenant,LocalDate day){return tenants.inScopedTenant(tenant,a->{hr(a,"attendance.view");Map<String,Long> result=new LinkedHashMap<>();
        jdbc.query("""
            SELECT d.attendance_status,count(*) total FROM attendance_daily_records d WHERE d.tenant_id=? AND d.work_date=?
            AND NOT EXISTS(SELECT 1 FROM attendance_daily_records n WHERE n.tenant_id=d.tenant_id AND n.schedule_id=d.schedule_id AND n.revision>d.revision)
            GROUP BY d.attendance_status
            """,r->{result.put(r.getString("attendance_status"),r.getLong("total"));},tenant,day);
        jdbc.query("""
            SELECT count(*) FILTER(WHERE 'LATE'=ANY(d.exceptions)) late,
            count(*) FILTER(WHERE d.exceptions && ARRAY['MISSING_IN','MISSING_OUT','UNKNOWN_DIRECTION']) missing
            FROM attendance_daily_records d WHERE d.tenant_id=? AND d.work_date=? AND NOT EXISTS(
             SELECT 1 FROM attendance_daily_records n WHERE n.tenant_id=d.tenant_id AND n.schedule_id=d.schedule_id AND n.revision>d.revision)
            """,r->{result.put("LATE",r.getLong("late"));result.put("MISSING_PUNCH",r.getLong("missing"));},tenant,day);return result;
    });}

    private static final RowMapper<Period> PERIOD_MAPPER=(r,n)->new Period(id(r,"id"),id(r,"legal_entity_id"),r.getString("name"),r.getObject("from_date",LocalDate.class),r.getObject("to_date",LocalDate.class),r.getString("status"),r.getLong("version"),instant(r,"finalized_at"));
    public List<Period> periods(UUID tenant){return tenants.inScopedTenant(tenant,a->{hr(a,"attendance.view");admin(a);return jdbc.query("SELECT * FROM attendance_periods WHERE tenant_id=? ORDER BY from_date DESC LIMIT 100",PERIOD_MAPPER,tenant);});}
    public Period createPeriod(UUID tenant,PeriodInput input){return tenants.inScopedTenant(tenant,a->{hr(a,"attendance.finalize");admin(a);employees.lockTenant(tenant);range(input.fromDate(),input.toDate(),367);reference(tenant,"legal_entities",input.legalEntityId());
        valid(jdbc.queryForObject("SELECT count(*) FROM attendance_periods WHERE tenant_id=? AND legal_entity_id=? AND from_date<=? AND to_date>=?",Long.class,tenant,input.legalEntityId(),input.toDate(),input.fromDate())==0,"PERIOD_OVERLAP","An attendance period already covers part of this date range.");
        UUID id=UUID.randomUUID();jdbc.update("INSERT INTO attendance_periods(id,tenant_id,legal_entity_id,name,from_date,to_date,status,created_by) VALUES(?,?,?,?,?,?,'OPEN',?)",id,tenant,input.legalEntityId(),input.name(),input.fromDate(),input.toDate(),a.userId());audit.record(a,"attendance.period.created",id);return jdbc.queryForObject("SELECT * FROM attendance_periods WHERE tenant_id=? AND id=?",PERIOD_MAPPER,tenant,id);
    });}
    public Period periodAction(UUID tenant,UUID id,PeriodAction input,boolean reopen){return tenants.inScopedTenant(tenant,a->{hr(a,reopen?"attendance.reopen":"attendance.finalize");admin(a);employees.lockTenant(tenant);Period p=jdbc.query("SELECT * FROM attendance_periods WHERE tenant_id=? AND id=?",PERIOD_MAPPER,tenant,id).stream().findFirst().orElseThrow(this::missing);
        valid(p.version()==input.version(),"VERSION_CONFLICT","The period changed. Reload before continuing.");valid(reopen?p.status().equals("FINALIZED"):!p.status().equals("FINALIZED"),"INVALID_PERIOD_TRANSITION","This period transition is unavailable.");
        if(!reopen){valid(p.toDate().isBefore(LocalDate.now(ZoneOffset.UTC)),"PERIOD_NOT_FINISHED","Finalize only completed attendance dates.");
            long missing=jdbc.queryForObject("""
                SELECT count(*) FROM employee_employments em JOIN employees e ON e.tenant_id=em.tenant_id AND e.id=em.employee_id
                CROSS JOIN generate_series(?::date,?::date,'1 day') days(day)
                WHERE em.tenant_id=? AND em.legal_entity_id=? AND e.record_status<>'DRAFT' AND em.employment_status IN ('ACTIVE','NOTICE_PERIOD')
                AND em.date_of_joining<=days.day::date AND em.effective_from<=days.day::date AND (em.effective_to IS NULL OR em.effective_to>=days.day::date)
                AND NOT EXISTS(SELECT 1 FROM employee_shift_occurrences s WHERE s.tenant_id=em.tenant_id AND s.employee_id=em.employee_id AND s.work_date=days.day::date AND s.legal_entity_id=em.legal_entity_id AND s.status='ACTIVE')
                """,Long.class,p.fromDate(),p.toDate(),tenant,p.legalEntityId());valid(missing==0,"MISSING_SCHEDULES","Every employed day in the period needs a resolved work/off/holiday schedule.");
            long unresolved=jdbc.queryForObject("""
                SELECT count(*) FROM employee_shift_occurrences s LEFT JOIN LATERAL(SELECT * FROM attendance_daily_records d WHERE d.tenant_id=s.tenant_id AND d.schedule_id=s.id ORDER BY revision DESC LIMIT 1) d ON true
                WHERE s.tenant_id=? AND s.status='ACTIVE' AND s.legal_entity_id=? AND s.work_date BETWEEN ? AND ? AND
                (d.id IS NULL OR d.attendance_status='INCOMPLETE' OR d.exceptions && ARRAY['LEAVE_WORK_CONFLICT','EMPLOYMENT_CONFLICT','ASSIGNMENT_CONFLICT']
                OR EXISTS(SELECT 1 FROM attendance_regularization_requests r WHERE r.tenant_id=s.tenant_id AND r.schedule_id=s.id AND r.status='PENDING')
                OR EXISTS(SELECT 1 FROM leave_request_days ld JOIN leave_requests lr ON lr.tenant_id=ld.tenant_id AND lr.id=ld.request_id WHERE ld.tenant_id=s.tenant_id AND ld.schedule_id=s.id AND lr.status='PENDING_APPROVAL')
                OR EXISTS(SELECT 1 FROM leave_request_days ld JOIN leave_cancellation_requests lc ON lc.tenant_id=ld.tenant_id AND lc.request_id=ld.request_id WHERE ld.tenant_id=s.tenant_id AND ld.schedule_id=s.id AND lc.status='PENDING')
                OR jsonb_array_length(d.calculation->'normalized')<>((SELECT count(*) FROM attendance_raw_events r WHERE r.tenant_id=s.tenant_id AND r.schedule_id=s.id)+(SELECT count(*) FROM attendance_adjustments a WHERE a.tenant_id=s.tenant_id AND a.schedule_id=s.id)))
                """,Long.class,tenant,p.legalEntityId(),p.fromDate(),p.toDate());valid(unresolved==0,"UNRESOLVED_ATTENDANCE","Process all schedules and resolve incomplete or unprocessed punches before finalizing.");
            jdbc.update("""
                INSERT INTO attendance_period_snapshots(id,tenant_id,period_id,period_version,schedule_id,record_id)
                SELECT gen_random_uuid(),s.tenant_id,?,?,s.id,d.id FROM employee_shift_occurrences s JOIN LATERAL(
                 SELECT id FROM attendance_daily_records d WHERE d.tenant_id=s.tenant_id AND d.schedule_id=s.id ORDER BY revision DESC LIMIT 1) d ON true
                WHERE s.tenant_id=? AND s.status='ACTIVE' AND s.legal_entity_id=? AND s.work_date BETWEEN ? AND ?
                """,id,p.version()+1,tenant,p.legalEntityId(),p.fromDate(),p.toDate());
        }
        String action=reopen?"REOPENED":"FINALIZED";jdbc.update("UPDATE attendance_periods SET status=?,version=version+1,finalized_at=? WHERE tenant_id=? AND id=?",action,reopen?null:Timestamp.from(Instant.now()),tenant,id);
        jdbc.update("INSERT INTO attendance_period_actions(id,tenant_id,period_id,action,reason,actor_id) VALUES(?,?,?,?,?,?)",UUID.randomUUID(),tenant,id,action,input.reason().trim(),a.userId());audit.record(a,"attendance.period."+action.toLowerCase(Locale.ROOT),id);
        return jdbc.queryForObject("SELECT * FROM attendance_periods WHERE tenant_id=? AND id=?",PERIOD_MAPPER,tenant,id);
    });}
}
