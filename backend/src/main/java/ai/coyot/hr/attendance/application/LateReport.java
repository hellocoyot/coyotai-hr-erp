package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.AttendanceDay;
import ai.coyot.hr.organization.application.OrganizationLookup;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Who came late or left early, how often and how long; the most often late first. An excused day is not in it. */
@Component
class LateReport extends AttendanceReport {

    LateReport(AttendanceDays days, OrganizationLookup organization, Clock clock) {
        super(days, organization, clock, "attendance-late", "Late and left early");
    }

    @Override
    public List<Column> columns() {
        return List.of(
                new Column("employeeNumber", "Employee number", Type.TEXT, true),
                new Column("name", "Employee", Type.TEXT, true),
                new Column("lateDays", "Days late", Type.NUMBER, true),
                new Column("lateMinutes", "Late (minutes)", Type.NUMBER, true),
                new Column("mostLate", "Longest late (minutes)", Type.NUMBER, false),
                new Column("earlyDays", "Days left early", Type.NUMBER, true),
                new Column("earlyMinutes", "Left early (minutes)", Type.NUMBER, true),
                new Column("mostEarly", "Longest left early (minutes)", Type.NUMBER, false));
    }

    @Override
    public List<Map<String, Object>> rows(Map<String, String> filters) {
        var out = new ArrayList<Map<String, Object>>();
        for (var person : people(filters)) {
            var late = person.rows().stream().mapToInt(AttendanceDay::getLateMinutes).filter(m -> m > 0).summaryStatistics();
            var early = person.rows().stream().mapToInt(AttendanceDay::getEarlyMinutes).filter(m -> m > 0).summaryStatistics();
            if (late.getCount() + early.getCount() == 0) {
                continue;
            }
            var row = new LinkedHashMap<String, Object>();
            row.put("employeeNumber", person.number());
            row.put("name", person.name());
            row.put("lateDays", late.getCount());
            row.put("lateMinutes", late.getSum());
            row.put("mostLate", (long) Math.max(0, late.getMax()));
            row.put("earlyDays", early.getCount());
            row.put("earlyMinutes", early.getSum());
            row.put("mostEarly", (long) Math.max(0, early.getMax()));
            out.add(row);
        }
        // The people come by name, and this order keeps that among equals.
        out.sort(Comparator.comparing((Map<String, Object> r) -> (Long) r.get("lateDays")).thenComparing(r -> (Long) r.get("lateMinutes"))
                .thenComparing(r -> (Long) r.get("earlyDays")).thenComparing(r -> (Long) r.get("earlyMinutes")).reversed());
        return out;
    }
}
