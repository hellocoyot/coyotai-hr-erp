package ai.coyot.hr.tenancy.application;

import ai.coyot.hr.reports.ReportDefinition;
import ai.coyot.hr.reports.Reports;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** The people who can sign in to the company, as a report. */
@Component
class PeopleReport implements ReportDefinition {

    private final CompanyService company;

    PeopleReport(CompanyService company) {
        this.company = company;
    }

    @Override
    public String code() {
        return "people";
    }

    @Override
    public String label() {
        return "People";
    }

    @Override
    public Permission permission() {
        return Permission.MEMBERS_VIEW;
    }

    @Override
    public List<Column> columns() {
        return List.of(
                new Column("name", "Name", Type.TEXT, true),
                new Column("email", "Email", Type.TEXT, true),
                new Column("status", "Status", Type.TEXT, true));
    }

    @Override
    public List<Filter> filters() {
        return List.of(
                new Filter("search", "Name or email contains", FilterType.TEXT, List.of()),
                new Filter("status", "Status", FilterType.SELECT,
                        List.of(new Option("active", "Active"), new Option("inactive", "Inactive"))));
    }

    @Override
    public List<Map<String, Object>> rows(Map<String, String> filters) {
        var out = new ArrayList<Map<String, Object>>();
        var search = filters.get("search");
        for (var page = 0; out.size() < Reports.MAX_ROWS + 1; page++) {
            var found = company.members(page, 200);
            for (var member : found.items()) {
                var active = member.status().equals("ACTIVE");
                if (filters.containsKey("status") && filters.get("status").equals("active") != active) {
                    continue;
                }
                if (search != null && !member.fullName().toLowerCase().contains(search.toLowerCase())
                        && !member.email().toLowerCase().contains(search.toLowerCase())) {
                    continue;
                }
                var row = new LinkedHashMap<String, Object>();
                row.put("name", member.fullName());
                row.put("email", member.email());
                row.put("status", active ? "Active" : "Inactive");
                out.add(row);
            }
            if (found.items().size() < 200 || (page + 1) * 200L >= found.total()) {
                break;
            }
        }
        return out;
    }
}
