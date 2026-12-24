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
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** The calculated attendance of each person for each day (at most 62 days; today when no dates are chosen). */
@Component
class AttendanceDaysReport implements ReportDefinition {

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
                new Column("overtime", "Overtime (minutes)", Type.NUMBER, true),
                new Column("overtimeStatus", "Overtime approval", Type.TEXT, false),
                new Column("workedOff", "Worked on a day off", Type.TEXT, false),
                new Column("reward", "Earned for the day off", Type.TEXT, false),
                new Column("rewardStatus", "Day-off approval", Type.TEXT, false));
    }

    @Override
    public List<Filter> filters() {
        var branches = organization.places().stream().map(b -> new Option(b.id().toString(), b.name())).toList();
        var departments = organization.departmentsByName().values().stream()
                .sorted(Comparator.comparing(e -> e.name().toLowerCase()))
                .map(e -> new Option(e.id().toString(), e.name())).toList();
        return List.of(
                new Filter("from", "From day (blank: today)", FilterType.DATE, List.of()),
                new Filter("to", "Up to day (blank: the same day as From)", FilterType.DATE, List.of()),
                new Filter("branch", "Branch", FilterType.SELECT, branches),
                new Filter("department", "Department", FilterType.SELECT, departments));
    }

    @Override
    public List<Map<String, Object>> rows(Map<String, String> filters) {
        var today = LocalDate.now(clock);
        var from = filters.containsKey("from") ? LocalDate.parse(filters.get("from")) : null;
        var to = filters.containsKey("to") ? LocalDate.parse(filters.get("to")) : null;
        if (from == null) {
            from = to == null ? today : to;
        }
        if (to == null) {
            to = from;
        }
        List<AttendanceDays.View> found;
        try {
            found = days.forExport(from, to, id(filters.get("branch")), id(filters.get("department")), Reports.MAX_ROWS + 1);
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
            row.put("overtime", d.overtimeMinutes());
            row.put("overtimeStatus", d.overtimeMinutes() == 0 ? "" : switch (d.overtimeStatus()) {
                case APPROVED -> "Approved";
                case PENDING -> "Waiting";
                case REJECTED -> "Rejected";
                case NONE -> "";
            });
            row.put("workedOff", d.workedOnOffDay() ? "Yes" : "");
            row.put("reward", switch (d.reward()) {
                case NONE -> "";
                case PAY -> "Extra pay";
                case DAY_OFF -> d.rewardDays() + " day off";
            });
            row.put("rewardStatus", switch (d.rewardStatus()) {
                case APPROVED -> "Approved";
                case PENDING -> "Waiting";
                case REJECTED -> "Rejected";
                case NONE -> "";
            });
            out.add(row);
        }
        return out;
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
        };
    }

    private static UUID id(String text) {
        return text == null ? null : UUID.fromString(text);
    }
}
