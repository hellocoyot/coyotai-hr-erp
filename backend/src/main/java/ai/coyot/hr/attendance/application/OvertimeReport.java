package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.AttendanceDay.OvertimeStatus;
import ai.coyot.hr.attendance.domain.ExtraShift;
import ai.coyot.hr.attendance.infrastructure.ShiftRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Every piece of overtime, the latest day first: overtime, and extra shifts that count as overtime. The approved hours
 * are those of the month totals ("Overtime" and "Extra shifts as overtime").
 */
@Component
class OvertimeReport extends AttendanceReport {

    /** Not a column: the minutes, so the total line is not made of rounded hours. */
    private static final String MINUTES = "#minutes";
    private static final String STATUS = "#status";

    private final ShiftRepository shifts;

    OvertimeReport(AttendanceDays days, OrganizationLookup organization, Clock clock, ShiftRepository shifts) {
        super(days, organization, clock, "overtime", "Overtime");
        this.shifts = shifts;
    }

    @Override
    public List<Column> columns() {
        return List.of(
                new Column("name", "Employee", Type.TEXT, true),
                new Column("employeeNumber", "Employee number", Type.TEXT, true),
                new Column("date", "Day", Type.DATE, true),
                new Column("branch", "Branch", Type.TEXT, true),
                new Column("kind", "What", Type.TEXT, true),
                new Column("approved", "Approved (hours)", Type.NUMBER, true),
                new Column("waiting", "Waiting (hours)", Type.NUMBER, true),
                new Column("rejected", "Rejected (hours)", Type.NUMBER, true),
                new Column("overLimit", "Over the limit, not counted (hours)", Type.NUMBER, false));
    }

    @Override
    public List<Filter> filters() {
        var all = new ArrayList<>(super.filters());
        all.add(new Filter("status", "Approval", FilterType.SELECT, List.of(new Option("APPROVED", "Approved"),
                new Option("PENDING", "Waiting"), new Option("REJECTED", "Rejected"))));
        return all;
    }

    @Override
    public List<Map<String, Object>> rows(Map<String, String> filters) {
        var names = new HashMap<UUID, String>();
        organization.places().forEach(p -> names.put(p.id(), p.name()));
        var shiftNames = new HashMap<UUID, String>();
        shifts.findAll().forEach(s -> shiftNames.put(s.getId(), s.getName()));
        var out = new ArrayList<Map<String, Object>>();
        for (var person : people(filters)) {
            var branchOf = new HashMap<LocalDate, String>();
            for (var d : person.rows()) {
                branchOf.put(d.getWorkDate(), names.get(d.getLocationId()));
                add(out, person, d.getWorkDate(), names.get(d.getLocationId()), "Overtime", d.getOvertimeStatus(), d.getOvertimeMinutes(),
                        d.getOverLimitMinutes());
            }
            for (var e : person.extras()) {
                if (e.getKind() != ExtraShift.Kind.DAY_OFF) {
                    var shift = shiftNames.get(e.getShiftId());
                    add(out, person, e.getWorkDate(), branchOf.get(e.getWorkDate()), e.getKind() == ExtraShift.Kind.OVERTIME ? "Overtime"
                            : "Extra shift" + (shift == null ? "" : " " + shift), e.getApprovalStatus(), e.getOvertimeMinutes(), e.getOverLimitMinutes());
                }
            }
        }
        var status = filters.get("status");
        out.removeIf(r -> status != null && r.get(STATUS) != OvertimeStatus.valueOf(status));
        out.sort(Comparator.comparing((Map<String, Object> r) -> (LocalDate) r.get("date")).reversed());
        return out;
    }

    @Override
    public Map<String, Object> totalRow(List<Map<String, Object>> rows) {
        var line = new LinkedHashMap<String, Object>();
        line.put("name", "Total");
        line.put("approved", hours(rows, OvertimeStatus.APPROVED));
        line.put("waiting", hours(rows, OvertimeStatus.PENDING));
        line.put("rejected", hours(rows, OvertimeStatus.REJECTED));
        return line;
    }

    private static double hours(List<Map<String, Object>> rows, OvertimeStatus status) {
        return AttendanceTotalsReport.hours(rows.stream().filter(r -> r.get(STATUS) == status).mapToInt(r -> (Integer) r.get(MINUTES)).sum());
    }

    private static void add(List<Map<String, Object>> out, AttendanceDays.PersonDays person, LocalDate date, String branch, String what,
            OvertimeStatus status, int minutes, int overLimit) {
        if (minutes == 0 || status == OvertimeStatus.NONE) {
            return;
        }
        var row = new LinkedHashMap<String, Object>();
        row.put("date", date);
        row.put("employeeNumber", person.number());
        row.put("name", person.name());
        row.put("branch", branch);
        row.put("kind", what);
        row.put("approved", status == OvertimeStatus.APPROVED ? AttendanceTotalsReport.hours(minutes) : null);
        row.put("waiting", status == OvertimeStatus.PENDING ? AttendanceTotalsReport.hours(minutes) : null);
        row.put("rejected", status == OvertimeStatus.REJECTED ? AttendanceTotalsReport.hours(minutes) : null);
        row.put("overLimit", AttendanceTotalsReport.hours(overLimit));
        row.put(MINUTES, minutes);
        row.put(STATUS, status);
        out.add(row);
    }
}
