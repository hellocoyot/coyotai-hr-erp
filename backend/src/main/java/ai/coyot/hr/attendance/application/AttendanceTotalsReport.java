package ai.coyot.hr.attendance.application;

import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.reports.ReportDefinition;
import ai.coyot.hr.reports.ReportException;
import ai.coyot.hr.reports.Reports;
import ai.coyot.hr.tenancy.application.Permission;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** One line of attendance totals for each person: this month, or any stretch of at most 62 days. */
@Component
class AttendanceTotalsReport implements ReportDefinition {

    /** The numbers of a line; the report by branch has the same ones. */
    static final List<Column> NUMBERS = List.of(
                new Column("present", "Present (days)", ReportDefinition.Type.NUMBER, true),
                new Column("half", "Half days", ReportDefinition.Type.NUMBER, true),
                new Column("absent", "Absent (days)", ReportDefinition.Type.NUMBER, true),
                new Column("off", "Days off", ReportDefinition.Type.NUMBER, true),
                new Column("late", "Days late", ReportDefinition.Type.NUMBER, true),
                new Column("worked", "Worked (hours)", ReportDefinition.Type.NUMBER, true),
                new Column("overtime", "Overtime (hours)", ReportDefinition.Type.NUMBER, true),
                new Column("missing", "Missing punches (days)", ReportDefinition.Type.NUMBER, true),
                new Column("noShift", "No shift (days)", ReportDefinition.Type.NUMBER, true),
                new Column("overtimeWaiting", "Overtime waiting for approval (hours)", ReportDefinition.Type.NUMBER, true),
                new Column("workedOff", "Days off worked", ReportDefinition.Type.NUMBER, true),
                new Column("workedOffWaiting", "Days off worked, waiting for approval", ReportDefinition.Type.NUMBER, true),
                new Column("overLimit", "Overtime over the limit (hours)", ReportDefinition.Type.NUMBER, false),
                new Column("extraShifts", "Extra shifts", ReportDefinition.Type.NUMBER, false),
                new Column("extraOvertime", "Extra shifts as overtime (hours)", ReportDefinition.Type.NUMBER, false),
                new Column("extraWaiting", "Extra shifts waiting for approval", ReportDefinition.Type.NUMBER, false),
                new Column("extraPay", "Work on days off for extra pay (hours)", ReportDefinition.Type.NUMBER, false),
                new Column("longDuty", "Long duties (days)", ReportDefinition.Type.NUMBER, false),
                new Column("paidLeave", "Leave (days)", ReportDefinition.Type.NUMBER, false),
                new Column("unpaidLeave", "Unpaid leave (days)", ReportDefinition.Type.NUMBER, false));

    private final AttendanceDays days;
    private final OrganizationLookup organization;
    private final Clock clock;

    AttendanceTotalsReport(AttendanceDays days, OrganizationLookup organization, Clock clock) {
        this.days = days;
        this.organization = organization;
        this.clock = clock;
    }

    @Override
    public String code() {
        return "attendance-totals";
    }

    @Override
    public String label() {
        return "Attendance month totals";
    }

    @Override
    public String module() {
        return "attendance";
    }

    @Override
    public Permission permission() {
        return Permission.ATTENDANCE_VIEW;
    }

    /** The same numbers as People, Attendance, Month totals. */
    @Override
    public List<Column> columns() {
        var all = new ArrayList<>(List.of(new Column("employeeNumber", "Employee number", Type.TEXT, true),
                new Column("name", "Employee", Type.TEXT, true)));
        all.addAll(NUMBERS);
        return all;
    }

    @Override
    public List<Filter> filters() {
        return AttendanceFilters.of(organization, "From day (blank: the first of the month)",
                "Up to day (blank: the end of that month)");
    }

    @Override
    public List<Map<String, Object>> rows(Map<String, String> filters) {
        var from = AttendanceFilters.day(filters, "from");
        var to = AttendanceFilters.day(filters, "to");
        if (from == null) {
            from = YearMonth.from(to == null ? LocalDate.now(clock) : to).atDay(1);
        }
        if (to == null) {
            to = YearMonth.from(from).atEndOfMonth();
        }
        List<AttendanceDays.Totals> found;
        try {
            found = days.totalsForExport(from, to, AttendanceFilters.id(filters, "branch"),
                    AttendanceFilters.id(filters, "department"), AttendanceFilters.id(filters, "employee"),
                    Reports.MAX_ROWS + 1);
        } catch (AttendanceException e) {
            throw new ReportException(e.code());
        }
        var out = new ArrayList<Map<String, Object>>();
        for (var t : found) {
            var row = new LinkedHashMap<String, Object>();
            row.put("employeeNumber", t.employeeNumber());
            row.put("name", t.employeeName());
            row.putAll(numbers(t));
            out.add(row);
        }
        return out;
    }

    static Map<String, Object> numbers(AttendanceDays.Totals t) {
        var row = new LinkedHashMap<String, Object>();
        row.put("present", t.present());
        row.put("half", t.halfDays());
        row.put("absent", t.absent());
        row.put("off", t.weeklyOffs() + t.holidays());
        row.put("late", t.lateDays());
        row.put("worked", hours(t.workedMinutes()));
        row.put("overtime", hours(t.overtimeApprovedMinutes()));
        row.put("missing", t.missingPunch());
        row.put("noShift", t.noShift());
        row.put("overtimeWaiting", hours(t.overtimePendingMinutes()));
        row.put("workedOff", t.workedOffDays());
        row.put("workedOffWaiting", t.workedOffPendingDays());
        row.put("overLimit", hours(t.overLimitMinutes()));
        row.put("extraShifts", t.extraShiftsApproved());
        row.put("extraOvertime", hours(t.extraOvertimeApprovedMinutes()));
        row.put("extraWaiting", t.extraShiftsPending());
        row.put("extraPay", hours(t.dayOffExtraPayMinutes()));
        row.put("longDuty", t.longDutyDays());
        row.put("paidLeave", t.paidLeaveDays().doubleValue());
        row.put("unpaidLeave", t.unpaidLeaveDays().doubleValue());
        return row;
    }

    /** Minutes as hours with two decimals: 485 minutes are 8.08 hours. */
    static double hours(int minutes) {
        return Math.round(minutes / 0.6) / 100.0;
    }
}
