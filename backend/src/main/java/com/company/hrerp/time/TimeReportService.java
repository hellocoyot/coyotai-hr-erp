package com.company.hrerp.time;

import com.company.hrerp.identity.authorization.AccessService;
import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import com.company.hrerp.shared.audit.AuditService;
import com.company.hrerp.shared.exception.ApiException;
import com.company.hrerp.shared.export.Csv;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.stereotype.Service;

@Service
public class TimeReportService {
    private final TenantTransactions tenants;private final AccessService access;private final NamedParameterJdbcTemplate jdbc;private final AuditService audit;
    public TimeReportService(TenantTransactions tenants,AccessService access,JdbcTemplate jdbc,AuditService audit){this.tenants=tenants;this.access=access;this.jdbc=new NamedParameterJdbcTemplate(jdbc);this.audit=audit;}
    public String export(UUID tenant,String kind,LocalDate from,LocalDate to,UUID branch,UUID department,String status,String exception,int year){return tenants.inScopedTenant(tenant,actor->{
        String permission=switch(kind){case "attendance"->"attendance.export";case "leave","balances"->"leave.export";case "overtime"->"overtime.export";default->throw new IllegalArgumentException("Unsupported report");};access.require(tenant,permission);access.require(tenant,"employee.profile.view");
        if(!kind.equals("balances")&&(to.isBefore(from)||ChronoUnit.DAYS.between(from,to)>365))throw new ApiException(HttpStatus.BAD_REQUEST,"INVALID_REPORT_RANGE","Choose an ordered range of at most 366 days.");if(year<1900||year>2200)throw new ApiException(HttpStatus.BAD_REQUEST,"INVALID_YEAR","Choose a supported leave year.");
        var p=new MapSqlParameterSource("tenant",tenant).addValue("from",from).addValue("to",to).addValue("year",year);String sql,header;
        String scope="";if(branch!=null){scope+=" AND s.branch_id=:branch";p.addValue("branch",branch);}if(department!=null){scope+=" AND s.department_id=:department";p.addValue("department",department);}
        switch(kind){
            case "attendance"->{access.require(tenant,"attendance.view");String filters="";if(status!=null&&!status.isBlank()){filters+=" AND d.attendance_status=:status";p.addValue("status",status);}if(exception!=null&&!exception.isBlank()){filters+=" AND :exception=ANY(d.exceptions)";p.addValue("exception",exception);}
                header="Employee code,Employee,Work date,Branch,Department,Status,Gross minutes,Break minutes,Net minutes,Late minutes,Early minutes,Exceptions,Revision,Policy version";
                sql="SELECT e.employee_code,e.display_name,d.work_date,b.name,dep.name,d.attendance_status,d.gross_minutes,d.break_minutes,d.net_minutes,d.late_minutes,d.early_minutes,array_to_string(d.exceptions,'; '),d.revision,d.policy_version_id FROM attendance_daily_records d JOIN employee_shift_occurrences s ON s.tenant_id=d.tenant_id AND s.id=d.schedule_id JOIN employees e ON e.tenant_id=d.tenant_id AND e.id=d.employee_id JOIN branches b ON b.tenant_id=s.tenant_id AND b.id=s.branch_id JOIN departments dep ON dep.tenant_id=s.tenant_id AND dep.id=s.department_id WHERE d.tenant_id=:tenant AND d.work_date BETWEEN :from AND :to AND NOT EXISTS(SELECT 1 FROM attendance_daily_records n WHERE n.tenant_id=d.tenant_id AND n.schedule_id=d.schedule_id AND n.revision>d.revision)"+scope+filters+" ORDER BY d.work_date,e.employee_code";
            }
            case "leave"->{access.require(tenant,"leave.view");String filters="";if(status!=null&&!status.isBlank()){filters=" AND r.status=:status";p.addValue("status",status);}header="Employee code,Employee,Leave type,From,To,Days,Status,Policy version";
                sql="SELECT DISTINCT e.employee_code,e.display_name,t.name,r.from_date,r.to_date,r.units,r.status,r.policy_version_id FROM leave_requests r JOIN leave_types t ON t.tenant_id=r.tenant_id AND t.id=r.leave_type_id JOIN employees e ON e.tenant_id=r.tenant_id AND e.id=r.employee_id JOIN leave_request_days ld ON ld.tenant_id=r.tenant_id AND ld.request_id=r.id JOIN employee_shift_occurrences s ON s.tenant_id=ld.tenant_id AND s.id=ld.schedule_id WHERE r.tenant_id=:tenant AND r.from_date<=:to AND r.to_date>=:from"+scope+filters+" ORDER BY r.from_date,e.employee_code";
            }
            case "overtime"->{access.require(tenant,"overtime.view");header="Employee code,Employee,Work date,Approved minutes,Compensation,Comp-off days,Attendance revision";
                sql="SELECT e.employee_code,e.display_name,s.work_date,a.approved_minutes,a.compensation,c.days,a.record_id FROM overtime_approved_records a JOIN overtime_requests r ON r.tenant_id=a.tenant_id AND r.id=a.request_id JOIN employee_shift_occurrences s ON s.tenant_id=a.tenant_id AND s.id=a.schedule_id JOIN employees e ON e.tenant_id=r.tenant_id AND e.id=r.employee_id LEFT JOIN comp_off_credits c ON c.tenant_id=a.tenant_id AND c.approved_record_id=a.id WHERE a.tenant_id=:tenant AND s.work_date BETWEEN :from AND :to"+scope+" ORDER BY s.work_date,e.employee_code";
            }
            case "balances"->{access.require(tenant,"leave.view");header="Employee code,Employee,Leave type,Year,Balance,Reserved,Available";
                sql="SELECT e.employee_code,e.display_name,t.name,l.leave_year,sum(l.balance_delta),sum(l.reserved_delta),sum(l.balance_delta-l.reserved_delta) FROM leave_ledger_entries l JOIN employees e ON e.tenant_id=l.tenant_id AND e.id=l.employee_id JOIN leave_types t ON t.tenant_id=l.tenant_id AND t.id=l.leave_type_id JOIN employee_assignments s ON s.tenant_id=e.tenant_id AND s.employee_id=e.id AND s.effective_to IS NULL WHERE l.tenant_id=:tenant AND l.leave_year=:year"+scope+" GROUP BY e.employee_code,e.display_name,t.name,l.leave_year ORDER BY e.employee_code,t.name";
            }
            default->throw new IllegalArgumentException("Unsupported report");
        }
        var rows=jdbc.query(sql+" LIMIT 5001",p,(r,n)->{int columns=r.getMetaData().getColumnCount();List<String> cells=new ArrayList<>();for(int i=1;i<=columns;i++)cells.add(Csv.cell(r.getString(i)));return String.join(",",cells);});
        if(rows.size()>5000)throw new ApiException(HttpStatus.CONFLICT,"EXPORT_TOO_LARGE","Narrow the report filters to at most 5,000 rows.");audit.record(actor,"time.report."+kind+".exported",tenant);return header+"\r\n"+String.join("\r\n",rows)+(rows.isEmpty()?"":"\r\n");
    });}
}
