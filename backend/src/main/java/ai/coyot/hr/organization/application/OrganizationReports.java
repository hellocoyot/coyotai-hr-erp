package ai.coyot.hr.organization.application;

import ai.coyot.hr.reports.ReportDefinition;
import ai.coyot.hr.reports.ReportDefinition.Column;
import ai.coyot.hr.reports.ReportDefinition.Filter;
import ai.coyot.hr.reports.ReportDefinition.FilterType;
import ai.coyot.hr.reports.ReportDefinition.Option;
import ai.coyot.hr.reports.ReportDefinition.Type;
import ai.coyot.hr.reports.Reports;
import ai.coyot.hr.tenancy.application.Permission;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The company structure as reports: legal companies, branches, departments, job titles and grades. */
@Configuration
class OrganizationReports {

    private static final List<Filter> NAME_AND_STATUS = List.of(
            new Filter("search", "Name contains", FilterType.TEXT, List.of()),
            new Filter("status", "Status", FilterType.SELECT, List.of(new Option("active", "Active"),
                    new Option("inactive", "Inactive"))));

    /** Everything a list service has, page by page, up to the report limit. */
    private static <T> List<T> all(BiFunction<Integer, Integer, Paged<T>> list) {
        var out = new ArrayList<T>();
        for (var page = 0; out.size() < Reports.MAX_ROWS + 1; page++) {
            var found = list.apply(page, 200);
            out.addAll(found.items());
            if (found.items().size() < 200 || out.size() >= found.total()) {
                break;
            }
        }
        return out;
    }

    private static String status(boolean active) {
        return active ? "Active" : "Inactive";
    }

    /** Applies the name and status filters that every structure report has. */
    private static boolean keep(Map<String, String> filters, String name, boolean active) {
        var search = filters.get("search");
        if (search != null && !name.toLowerCase().contains(search.toLowerCase())) {
            return false;
        }
        var state = filters.get("status");
        return state == null || state.equals("active") == active;
    }

    private record Simple<T>(String code, String label, List<Column> columns,
            Function<Map<String, String>, List<Map<String, Object>>> source) implements ReportDefinition {
        @Override
        public Permission permission() {
            return Permission.ORGANIZATION_VIEW;
        }

        @Override
        public List<Filter> filters() {
            return NAME_AND_STATUS;
        }

        @Override
        public List<Map<String, Object>> rows(Map<String, String> filters) {
            return source.apply(filters);
        }
    }

    private static Map<String, Object> row(Object... pairs) {
        var out = new LinkedHashMap<String, Object>();
        for (var i = 0; i < pairs.length; i += 2) {
            out.put((String) pairs[i], pairs[i + 1]);
        }
        return out;
    }

    @Bean
    ReportDefinition legalCompaniesReport(LegalEntityService entities) {
        return new Simple<>("legal-companies", "Legal companies", List.of(
                new Column("name", "Legal company", Type.TEXT, true),
                new Column("country", "Country", Type.TEXT, true),
                new Column("currency", "Currency", Type.TEXT, true),
                new Column("fiscalYearStartMonth", "Financial year starts in month", Type.NUMBER, true),
                new Column("address", "Address", Type.TEXT, false),
                new Column("status", "Status", Type.TEXT, true)), filters -> all(entities::list).stream()
                .filter(e -> keep(filters, e.name(), e.active()))
                .map(e -> row("name", e.name(), "country", e.countryCode(), "currency", e.currency(),
                        "fiscalYearStartMonth", e.fiscalYearStartMonth(), "address", e.address(),
                        "status", status(e.active()))).toList());
    }

    @Bean
    ReportDefinition branchesReport(LocationService locations, LegalEntityService entities) {
        return new Simple<>("branches", "Branches", List.of(
                new Column("name", "Branch", Type.TEXT, true),
                new Column("legalCompany", "Legal company", Type.TEXT, true),
                new Column("address", "Address", Type.TEXT, true),
                new Column("timeZone", "Time zone", Type.TEXT, true),
                new Column("radiusM", "Attendance radius (metres)", Type.NUMBER, false),
                new Column("status", "Status", Type.TEXT, true)), filters -> {
            var names = new HashMap<UUID, String>();
            all(entities::list).forEach(e -> names.put(e.id(), e.name()));
            return all(locations::list).stream().filter(b -> keep(filters, b.name(), b.active()))
                    .map(b -> row("name", b.name(), "legalCompany", names.get(b.legalEntityId()), "address", b.address(),
                            "timeZone", b.timeZone(), "radiusM", b.radiusM(), "status", status(b.active()))).toList();
        });
    }

    @Bean
    ReportDefinition departmentsReport(DepartmentService departments) {
        return new Simple<>("departments", "Departments", List.of(
                new Column("name", "Department", Type.TEXT, true),
                new Column("parent", "Part of", Type.TEXT, true),
                new Column("status", "Status", Type.TEXT, true)), filters -> {
            var found = all(departments::list);
            var names = new HashMap<UUID, String>();
            found.forEach(d -> names.put(d.id(), d.name()));
            return found.stream().filter(d -> keep(filters, d.name(), d.active()))
                    .map(d -> row("name", d.name(), "parent", d.parentId() == null ? null : names.get(d.parentId()),
                            "status", status(d.active()))).toList();
        });
    }

    @Bean
    ReportDefinition jobTitlesReport(ListService lists) {
        return new Simple<>("job-titles", "Job titles", List.of(
                new Column("name", "Job title", Type.TEXT, true),
                new Column("status", "Status", Type.TEXT, true)), filters ->
                all((page, size) -> lists.list(ListKind.designations, page, size)).stream()
                        .filter(i -> keep(filters, i.name(), i.active()))
                        .map(i -> row("name", i.name(), "status", status(i.active()))).toList());
    }

    @Bean
    ReportDefinition gradesReport(ListService lists) {
        return new Simple<>("grades", "Grades", List.of(
                new Column("name", "Grade", Type.TEXT, true),
                new Column("order", "Order", Type.NUMBER, true),
                new Column("status", "Status", Type.TEXT, true)), filters ->
                all((page, size) -> lists.list(ListKind.grades, page, size)).stream()
                        .filter(i -> keep(filters, i.name(), i.active()))
                        .map(i -> row("name", i.name(), "order", i.sortOrder(), "status", status(i.active()))).toList());
    }
}
