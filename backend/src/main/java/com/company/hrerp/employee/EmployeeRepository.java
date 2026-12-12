package com.company.hrerp.employee;

import com.company.hrerp.employee.EmployeeDtos.*;
import com.company.hrerp.platform.tenant.TenantMembershipRepository.Membership;
import java.sql.*;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.*;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.stereotype.Repository;

@Repository
public class EmployeeRepository {
    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;
    public EmployeeRepository(JdbcTemplate jdbc){this.jdbc=jdbc;this.named=new NamedParameterJdbcTemplate(jdbc);}
    private static final String FROM="""
        FROM employees e
        LEFT JOIN employee_employments em ON em.tenant_id=e.tenant_id AND em.employee_id=e.id AND em.effective_to IS NULL
        LEFT JOIN employee_assignments a ON a.tenant_id=e.tenant_id AND a.employee_id=e.id AND a.effective_to IS NULL
        LEFT JOIN legal_entities le ON le.tenant_id=em.tenant_id AND le.id=em.legal_entity_id
        LEFT JOIN branches b ON b.tenant_id=a.tenant_id AND b.id=a.branch_id
        LEFT JOIN departments d ON d.tenant_id=a.tenant_id AND d.id=a.department_id
        LEFT JOIN designations ds ON ds.tenant_id=a.tenant_id AND ds.id=a.designation_id
        LEFT JOIN work_locations wl ON wl.tenant_id=a.tenant_id AND wl.id=a.work_location_id
        LEFT JOIN employment_types et ON et.tenant_id=em.tenant_id AND et.id=em.employment_type_id
        LEFT JOIN employee_categories ec ON ec.tenant_id=em.tenant_id AND ec.id=em.employee_category_id
        LEFT JOIN employees manager ON manager.tenant_id=a.tenant_id AND manager.id=a.reporting_manager_id
        """;
    private static final String SELECT="""
        SELECT e.*,em.legal_entity_id,le.name legal_entity,a.branch_id,b.name branch,
        a.department_id,d.name department,a.designation_id,ds.name designation,a.job_grade_id,
        a.work_location_id,wl.name work_location,em.employment_type_id,et.name employment_type,
        em.employee_category_id,ec.name employee_category,a.reporting_manager_id,manager.display_name reporting_manager,
        em.date_of_joining,em.employment_status,em.probation_status,em.probation_end_date,em.confirmation_date,em.effective_from
        """;
    private String scope(Membership member){
        if(member.accessScope().equals("TENANT")) return "";
        if(member.accessScope().equals("OWN")) return " AND own_employee(e.tenant_id,e.id)";
        String column=member.accessScope().equals("ASSIGNED_BRANCHES")?"s.branch_id=a.branch_id":"s.legal_entity_id=em.legal_entity_id";
        return " AND EXISTS(SELECT 1 FROM user_access_scopes s JOIN tenant_memberships m ON m.tenant_id=s.tenant_id AND m.id=s.membership_id WHERE s.tenant_id=e.tenant_id AND m.user_id=:actor AND "+column+")";
    }
    public Optional<Employee> find(Membership member,UUID id){
        var p=new MapSqlParameterSource().addValue("tenant",member.tenantId()).addValue("actor",member.userId()).addValue("id",id);
        return named.query(SELECT+FROM+" WHERE e.tenant_id=:tenant AND e.id=:id"+scope(member),p,MAPPER).stream().findFirst();
    }
    public String visibleEmployeeIdsSql(Membership member){return "SELECT e.id "+FROM+" WHERE e.tenant_id=:tenant"+scope(member);}
    public Page<Employee> page(Membership member,Filter filter){
        int page=Math.max(0,filter.page()),size=Math.max(1,Math.min(100,filter.size()));
        var p=new MapSqlParameterSource().addValue("tenant",member.tenantId()).addValue("actor",member.userId());
        String where=" WHERE e.tenant_id=:tenant"+scope(member);
        if(filter.search()!=null && !filter.search().isBlank()) {
            String escaped=filter.search().trim().replace("!","!!").replace("%","!%").replace("_","!_");
            p.addValue("search","%"+escaped+"%");
            where+=" AND (e.display_name ILIKE :search ESCAPE '!' OR e.employee_code ILIKE :search ESCAPE '!' OR e.work_email ILIKE :search ESCAPE '!')";
        }
        UUID[] values={filter.legalEntityId(),filter.branchId(),filter.departmentId(),filter.designationId(),filter.employmentTypeId()};
        String[] columns={"em.legal_entity_id","a.branch_id","a.department_id","a.designation_id","em.employment_type_id"};
        for(int i=0;i<values.length;i++)if(values[i]!=null){where+=" AND "+columns[i]+"=:f"+i;p.addValue("f"+i,values[i]);}
        if(filter.status()!=null && !filter.status().isBlank()){where+=" AND em.employment_status=:status";p.addValue("status",filter.status());}
        if(filter.recordStatus()!=null && !filter.recordStatus().isBlank()){where+=" AND e.record_status=:record";p.addValue("record",filter.recordStatus());}
        if(filter.joinedFrom()!=null){where+=" AND em.date_of_joining>=:from";p.addValue("from",filter.joinedFrom());}
        if(filter.joinedTo()!=null){where+=" AND em.date_of_joining<=:to";p.addValue("to",filter.joinedTo());}
        String sort=Map.of("name","e.display_name","code","e.employee_code","joiningDate","em.date_of_joining","status","em.employment_status").getOrDefault(filter.sort()==null?"name":filter.sort(),"e.display_name");
        String direction="desc".equalsIgnoreCase(filter.direction())?"DESC":"ASC";
        long total=Objects.requireNonNull(named.queryForObject("SELECT count(*) "+FROM+where,p,Long.class));
        p.addValue("limit",size).addValue("offset",(long)page*size);
        return new Page<>(named.query(SELECT+FROM+where+" ORDER BY "+sort+" "+direction+" NULLS LAST,e.id LIMIT :limit OFFSET :offset",p,MAPPER),total,page,size);
    }
    public Summary summary(Membership member){
        var p=new MapSqlParameterSource().addValue("tenant",member.tenantId()).addValue("actor",member.userId());
        return named.queryForObject("""
            SELECT count(*) FILTER(WHERE e.record_status<>'DRAFT') total,
            count(*) FILTER(WHERE e.record_status='ACTIVE' AND em.employment_status='ACTIVE') active,
            count(*) FILTER(WHERE e.record_status='ACTIVE' AND em.probation_status='ON_PROBATION' AND em.employment_status='ACTIVE') probation,
            count(*) FILTER(WHERE e.record_status='ACTIVE' AND em.employment_status='NOTICE_PERIOD') notice,
            count(*) FILTER(WHERE e.record_status='INACTIVE' OR em.employment_status IN ('EXITED','CANCELLED')) inactive,
            count(*) FILTER(WHERE e.record_status='DRAFT') drafts
            """+FROM+" WHERE e.tenant_id=:tenant"+scope(member),p,(rs,n)->new Summary(rs.getLong(1),rs.getLong(2),rs.getLong(3),rs.getLong(4),rs.getLong(5),rs.getLong(6)));
    }
    public void lockTenant(UUID tenant){jdbc.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?,0))",Object.class,tenant.toString());}
    private static final RowMapper<Employee> MAPPER=(r,n)->new Employee(uuid(r,"id"),r.getString("employee_code"),r.getString("first_name"),r.getString("middle_name"),r.getString("last_name"),
        r.getString("display_name"),r.getString("work_email"),r.getString("work_phone"),r.getString("record_status"),r.getLong("version"),
        uuid(r,"legal_entity_id"),r.getString("legal_entity"),uuid(r,"branch_id"),r.getString("branch"),uuid(r,"department_id"),r.getString("department"),
        uuid(r,"designation_id"),r.getString("designation"),uuid(r,"work_location_id"),r.getString("work_location"),uuid(r,"job_grade_id"),
        uuid(r,"employment_type_id"),r.getString("employment_type"),uuid(r,"employee_category_id"),r.getString("employee_category"),
        uuid(r,"reporting_manager_id"),r.getString("reporting_manager"),r.getObject("date_of_joining",LocalDate.class),r.getString("employment_status"),
        r.getString("probation_status"),r.getObject("probation_end_date",LocalDate.class),r.getObject("confirmation_date",LocalDate.class),r.getObject("effective_from",LocalDate.class));
    private static UUID uuid(ResultSet r,String column)throws SQLException{return r.getObject(column,UUID.class);}
}
