package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.AttendanceDay;
import ai.coyot.hr.organization.application.OrganizationLookup;
import java.time.Clock;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/** The attendance register: one line for each person for one month, a letter for each day, and the month totals. */
@Component
class RegisterReport extends AttendanceReport {

    /** The totals beside the days, of the month totals. */
    private static final Set<String> TOTALS = Set.of("present", "half", "absent", "off", "paidLeave", "unpaidLeave", "missing", "noShift");

    RegisterReport(AttendanceDays days, OrganizationLookup organization, Clock clock) {
        super(days, organization, clock, "attendance-register", "Attendance register");
    }

    @Override
    public List<Column> columns() {
        var all = new ArrayList<>(List.of(new Column("name", "Employee", Type.TEXT, true),
                new Column("employeeNumber", "Employee number", Type.TEXT, true)));
        for (var day = 1; day <= 31; day++) {
            all.add(new Column("d" + day, String.valueOf(day), Type.TEXT, true));
        }
        AttendanceTotalsReport.NUMBERS.stream().filter(c -> TOTALS.contains(c.key()))
                .forEach(c -> all.add(new Column(c.key(), c.label(), c.type(), true)));
        return all;
    }

    @Override
    public List<Filter> filters() {
        var all = new ArrayList<>(super.filters());
        all.removeIf(f -> f.name().equals("from") || f.name().equals("to"));
        all.addFirst(new Filter("month", "Month: any day in it (blank: this month)", FilterType.DATE, List.of()));
        return all;
    }

    @Override
    public List<Map<String, Object>> rows(Map<String, String> filters) {
        var chosen = AttendanceFilters.day(filters, "month");
        var month = YearMonth.from(chosen == null ? today() : chosen);
        var out = new ArrayList<Map<String, Object>>();
        for (var person : people(month.atDay(1), month.atEndOfMonth(), AttendanceFilters.id(filters, "branch"),
                AttendanceFilters.id(filters, "department"), AttendanceFilters.id(filters, "employee"))) {
            var row = new LinkedHashMap<String, Object>();
            row.put("name", person.name());
            row.put("employeeNumber", person.number());
            person.rows().forEach(d -> row.put("d" + d.getWorkDate().getDayOfMonth(), letters(d)));
            row.putAll(AttendanceTotalsReport.numbers(AttendanceDays.total(person.id(), person.label(), person.rows(), person.extras())));
            out.add(row);
        }
        return out;
    }

    /**
     * The letters of the Attendance page. Half a day of leave stands before what became of the other half, as the
     * totals count it: "L/P" worked the other half, "L/A" did not.
     */
    static String letters(AttendanceDay d) {
        var paid = d.getPaidLeaveDays().signum() > 0;
        var half = paid || d.getUnpaidLeaveDays().signum() > 0;
        var leave = paid ? "L" : "UL";
        return switch (d.getStatus()) {
            case PRESENT -> half ? leave + "/P" : "P";
            case HALF_DAY -> half ? leave + "/A" : "H";
            case ABSENT -> "A";
            case WEEKLY_OFF -> "WO";
            case HOLIDAY -> "HOL";
            case MISSING_PUNCH -> half ? leave + "/?" : "?";
            case NO_SHIFT -> "–";
            case IN_PROGRESS -> "…";
            case ON_LEAVE -> "L";
            case UNPAID_LEAVE -> "UL";
            case NOT_EMPLOYED -> "";
        };
    }
}
