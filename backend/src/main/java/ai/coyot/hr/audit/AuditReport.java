package ai.coyot.hr.audit;

import ai.coyot.hr.reports.ReportDefinition;
import ai.coyot.hr.reports.Reports;
import ai.coyot.hr.tenancy.application.Permission;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** The audit log as a report, so it can be filtered, chosen columns for, and exported. */
@Component
class AuditReport implements ReportDefinition {

    private final AuditLog log;

    AuditReport(AuditLog log) {
        this.log = log;
    }

    @Override
    public String code() {
        return "audit-log";
    }

    @Override
    public String label() {
        return "Audit log";
    }

    @Override
    public Permission permission() {
        return Permission.AUDIT_VIEW;
    }

    @Override
    public List<Column> columns() {
        return List.of(
                new Column("at", "When", Type.DATETIME, true),
                new Column("actor", "Who", Type.TEXT, true),
                new Column("action", "What happened", Type.TEXT, true),
                new Column("entityType", "Kind of record", Type.TEXT, true),
                new Column("summary", "Record", Type.TEXT, true),
                new Column("ipAddress", "From address", Type.TEXT, false));
    }

    @Override
    public List<Filter> filters() {
        var kinds = log.entityTypes().stream().map(k -> new Option(k, k)).toList();
        return List.of(
                new Filter("entityType", "Kind of record", FilterType.SELECT, kinds),
                new Filter("actor", "Who contains", FilterType.TEXT, List.of()),
                new Filter("from", "From day", FilterType.DATE, List.of()),
                new Filter("to", "Until day", FilterType.DATE, List.of()));
    }

    @Override
    public List<Map<String, Object>> rows(Map<String, String> filters) {
        var from = filters.containsKey("from") ? LocalDate.parse(filters.get("from")).atStartOfDay().toInstant(ZoneOffset.UTC) : null;
        var to = filters.containsKey("to") ? LocalDate.parse(filters.get("to")).plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC) : null;
        var out = new ArrayList<Map<String, Object>>();
        for (var page = 0; out.size() < Reports.MAX_ROWS + 1; page++) {
            var found = log.list(filters.get("entityType"), filters.get("actor"), from, to, page, 200);
            for (var entry : found.items()) {
                var row = new LinkedHashMap<String, Object>();
                row.put("at", entry.at());
                row.put("actor", entry.actor());
                row.put("action", switch (entry.action()) {
                    case "CREATE" -> "Added";
                    case "UPDATE" -> "Changed";
                    case "DELETE" -> "Deleted";
                    default -> "Viewed";
                });
                row.put("entityType", entry.entityType());
                row.put("summary", entry.summary());
                row.put("ipAddress", entry.ipAddress());
                out.add(row);
            }
            if (found.items().size() < 200 || out.size() >= found.total()) {
                break;
            }
        }
        return out;
    }
}
