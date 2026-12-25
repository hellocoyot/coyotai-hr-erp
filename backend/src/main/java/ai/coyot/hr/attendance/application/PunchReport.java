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
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Every punch in a stretch of days (at most 31; today when no dates are chosen), the way People → Attendance →
 * Punches lists them: cancelled punches are included and marked. Each person sees only the people their role reaches.
 */
@Component
class PunchReport implements ReportDefinition {

    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final PunchService punches;
    private final OrganizationLookup organization;
    private final Clock clock;

    PunchReport(PunchService punches, OrganizationLookup organization, Clock clock) {
        this.punches = punches;
        this.organization = organization;
        this.clock = clock;
    }

    @Override
    public String code() {
        return "punches";
    }

    @Override
    public String label() {
        return "Punches";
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
                new Column("time", "Time (branch clock)", Type.TEXT, true),
                new Column("kind", "In or out", Type.TEXT, true),
                new Column("source", "Where from", Type.TEXT, true),
                new Column("status", "Status", Type.TEXT, true),
                new Column("distance", "Metres from the branch", Type.NUMBER, false),
                new Column("accuracy", "Location accuracy (metres)", Type.NUMBER, false),
                new Column("reason", "Reason (added by HR)", Type.TEXT, false),
                new Column("cancelReason", "Reason cancelled", Type.TEXT, false));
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
                new Filter("department", "Department", FilterType.SELECT, departments),
                new Filter("employee", "Person", FilterType.PERSON, List.of()));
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
        List<PunchService.View> found;
        try {
            found = punches.forExport(from, to, id(filters.get("branch")), id(filters.get("department")),
                    id(filters.get("employee")), Reports.MAX_ROWS + 1);
        } catch (AttendanceException e) {
            throw new ReportException(e.code());
        }
        var out = new java.util.ArrayList<Map<String, Object>>();
        for (var p : found) {
            var row = new LinkedHashMap<String, Object>();
            row.put("date", p.businessDate());
            row.put("employeeNumber", p.employeeNumber());
            row.put("name", p.employeeName());
            row.put("branch", p.branchName());
            row.put("time", CLOCK.format(p.punchedAt().atZone(ZoneId.of(p.timeZone()))));
            row.put("kind", p.kind() == ai.coyot.hr.attendance.domain.Punch.Kind.IN ? "In" : "Out");
            row.put("source", switch (p.source()) {
                case PHONE -> "Phone";
                case COMPUTER -> "Computer";
                case HR -> "Added by HR";
                case MACHINE -> "Machine";
                case REQUEST -> "Approved request";
            });
            row.put("status", p.cancelled() ? "Cancelled" : "Counted");
            row.put("distance", p.distanceMetres());
            row.put("accuracy", p.accuracyMetres());
            row.put("reason", p.reason());
            row.put("cancelReason", p.cancelReason());
            out.add(row);
        }
        return out;
    }

    private static UUID id(String text) {
        return text == null ? null : UUID.fromString(text);
    }
}
