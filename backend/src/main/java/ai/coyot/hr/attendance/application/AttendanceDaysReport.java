package ai.coyot.hr.attendance.application;

import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.reports.ReportDefinition;
import ai.coyot.hr.reports.ReportException;
import ai.coyot.hr.reports.Reports;
import ai.coyot.hr.tenancy.application.Permission;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** The calculated attendance of each person for each day (at most 62 days; today when no dates are chosen). */
@Component
class AttendanceDaysReport implements ReportDefinition {

    /** Sent as the filter "waiting": overtime, work on a day off or a request that nobody has decided yet. */
    private static final String WAITING = "waiting";
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");

    private final AttendanceDays days;
    private final OrganizationLookup organization;
    private final Clock clock;

    AttendanceDaysReport(AttendanceDays days, OrganizationLookup organization, Clock clock) {
        this.days = days;
        this.organization = organization;
        this.clock = clock;
    }

    @Override
    public String code() {
        return "attendance-days";
    }

    @Override
    public String label() {
        return "Daily attendance";
    }

    @Override
    public String module() {
        return "attendance";
    }

    @Override
    public Permission permission() {
        return Permission.ATTENDANCE_VIEW;
    }

    @Override
    public List<Column> columns() {
        return List.of(
                new Column("date", "Day", Type.DATE, true),
                new Column("employeeNumber", "Employee number", Type.TEXT, true),
                new Column("name", "Employee", Type.TEXT, true),
                new Column("branch", "Branch", Type.TEXT, true),
                new Column("shift", "Shift", Type.TEXT, true),
                new Column("status", "Status", Type.TEXT, true),
                new Column("firstIn", "First in (branch clock)", Type.TEXT, true),
                new Column("lastOut", "Last out (branch clock)", Type.TEXT, true),
                new Column("worked", "Worked (hours)", Type.NUMBER, true),
                new Column("late", "Late (minutes)", Type.NUMBER, true),
                new Column("early", "Left early (minutes)", Type.NUMBER, false),
                new Column("credit", "Credit for missed time (minutes)", Type.NUMBER, false),
                new Column("overtime", "Overtime (minutes)", Type.NUMBER, true),
                new Column("overLimit", "Overtime over the limit (minutes)", Type.NUMBER, false),
                new Column("overtimeStatus", "Overtime approval", Type.TEXT, false),
                new Column("extraShift", "Extra work", Type.TEXT, false),
                new Column("extraWorked", "Extra work worked (hours)", Type.NUMBER, false),
                new Column("extraStatus", "Extra work approval", Type.TEXT, false),
                new Column("longDuty", "Long duty (hours)", Type.NUMBER, false),
                new Column("workedOff", "Worked on a day off", Type.TEXT, false),
                new Column("dayOffStatus", "Day off approval", Type.TEXT, false),
                new Column("paidLeave", "Leave (days)", Type.NUMBER, false),
                new Column("unpaidLeave", "Unpaid leave (days)", Type.NUMBER, false));
    }

    @Override
    public List<Filter> filters() {
        var all = new ArrayList<>(AttendanceFilters.of(organization, "From day (blank: today)",
                "Up to day (blank: the same day as From)"));
        all.add(new Filter("waiting", "Which days", FilterType.SELECT,
                List.of(new Option(WAITING, "Only days with something waiting"))));
        return all;
    }

    @Override
    public List<Map<String, Object>> rows(Map<String, String> filters) {
        var today = LocalDate.now(clock);
        var from = AttendanceFilters.day(filters, "from");
        var to = AttendanceFilters.day(filters, "to");
        if (from == null) {
            from = to == null ? today : to;
        }
        if (to == null) {
            to = from;
        }
        List<AttendanceDays.View> found;
        try {
            found = days.forExport(from, to, AttendanceFilters.id(filters, "branch"), AttendanceFilters.id(filters, "department"),
                    AttendanceFilters.id(filters, "employee"), filters.containsKey("waiting"),
                    Reports.MAX_ROWS + 1);
        } catch (AttendanceException e) {
            throw new ReportException(e.code());
        }
        var out = new ArrayList<Map<String, Object>>();
        for (var d : found) {
            var zone = d.timeZone() == null ? ZoneId.of("UTC") : ZoneId.of(d.timeZone());
            var row = new LinkedHashMap<String, Object>();
            row.put("date", d.date());
            row.put("employeeNumber", d.employeeNumber());
            row.put("name", d.employeeName());
            row.put("branch", d.branchName());
            row.put("shift", d.shiftName());
            row.put("status", label(d.status()));
            row.put("firstIn", d.firstIn() == null ? null : CLOCK.format(d.firstIn().atZone(zone)));
            row.put("lastOut", d.lastOut() == null ? null : CLOCK.format(d.lastOut().atZone(zone)));
            row.put("worked", Math.round(d.workedMinutes() / 6.0) / 10.0);
            row.put("late", d.lateMinutes());
            row.put("early", d.earlyMinutes());
            row.put("credit", d.creditMinutes());
            // Overtime that was asked for stands beside the overtime found from the punches on earlier days.
            var planned = d.extraWork().stream().filter(e -> e.kind() == ai.coyot.hr.attendance.domain.ExtraShift.Kind.OVERTIME).toList();
            row.put("overtime", d.overtimeMinutes() + planned.stream().mapToInt(ExtraWorkViews.View::overtimeMinutes).sum());
            row.put("overtimeStatus", java.util.stream.Stream.concat(d.overtimeMinutes() == 0 ? java.util.stream.Stream.<String>empty()
                    : java.util.stream.Stream.of(label(d.overtimeStatus())), planned.stream().map(e -> label(e.approvalStatus())))
                    .filter(t -> !t.isEmpty()).distinct().collect(java.util.stream.Collectors.joining(", ")));
            row.put("overLimit", d.overLimitMinutes() + d.extraWork().stream().mapToInt(ExtraWorkViews.View::overLimitMinutes).sum());
            row.put("extraShift", joined(d, AttendanceDaysReport::kind));
            row.put("extraWorked", Math.round(d.extraWork().stream().mapToInt(ExtraWorkViews.View::workedMinutes).sum() / 6.0) / 10.0);
            row.put("extraStatus", joined(d, e -> e.approvalStatus() == ai.coyot.hr.attendance.domain.AttendanceDay.OvertimeStatus.NONE
                    ? label(e.state()) : label(e.approvalStatus())));
            row.put("longDuty", Math.round(d.longDutyMinutes() / 6.0) / 10.0);
            row.put("workedOff", d.workedOnOffDay() ? "Yes" : "");
            row.put("dayOffStatus", label(d.dayOffStatus()));
            row.put("paidLeave", d.paidLeaveDays().doubleValue());
            row.put("unpaidLeave", d.unpaidLeaveDays().doubleValue());
            out.add(row);
        }
        return out;
    }

    private static String joined(AttendanceDays.View day, java.util.function.Function<ExtraWorkViews.View, String> text) {
        return day.extraWork().stream().map(text).collect(java.util.stream.Collectors.joining(", "));
    }

    private static String label(ai.coyot.hr.attendance.domain.ExtraShift.State s) {
        return switch (s) {
            case PLANNED -> "Planned";
            case IN_PROGRESS -> "In progress";
            case WORKED -> "Worked";
            case NOT_WORKED -> "Not worked";
            case MISSING_PUNCH -> "Missing punch";
            case DAY_CHANGED -> "Day changed";
        };
    }

    private static String kind(ExtraWorkViews.View e) {
        return switch (e.kind()) {
            case OVERTIME -> "Overtime";
            case DAY_OFF -> "Work on a day off";
            case EXTRA_SHIFT -> "Extra shift" + (e.shiftName() == null ? "" : " " + e.shiftName());
        };
    }

    private static String label(ai.coyot.hr.attendance.domain.AttendanceDay.OvertimeStatus s) {
        return switch (s) {
            case APPROVED -> "Approved";
            case PENDING -> "Waiting";
            case REJECTED -> "Rejected";
            case NONE -> "";
        };
    }

    private static String label(ai.coyot.hr.attendance.domain.AttendanceDay.Status s) {
        return switch (s) {
            case PRESENT -> "Present";
            case HALF_DAY -> "Half day";
            case ABSENT -> "Absent";
            case WEEKLY_OFF -> "Weekly off";
            case HOLIDAY -> "Holiday";
            case MISSING_PUNCH -> "Missing punch";
            case NO_SHIFT -> "No shift";
            case NOT_EMPLOYED -> "Not employed";
            case IN_PROGRESS -> "In progress";
            case ON_LEAVE -> "On leave";
            case UNPAID_LEAVE -> "Unpaid leave";
        };
    }
}
