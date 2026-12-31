package ai.coyot.hr.attendance.application;

import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.reports.ReportDefinition.Filter;
import ai.coyot.hr.reports.ReportDefinition.FilterType;
import ai.coyot.hr.reports.ReportDefinition.Option;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The filters that the punch and attendance reports share: days, branch, department and person. */
final class AttendanceFilters {

    private AttendanceFilters() {
    }

    static List<Filter> of(OrganizationLookup organization, String fromLabel, String toLabel) {
        var branches = organization.places().stream().map(b -> new Option(b.id().toString(), b.name())).toList();
        var departments = organization.departmentsByName().values().stream()
                .sorted(Comparator.comparing(e -> e.name().toLowerCase()))
                .map(e -> new Option(e.id().toString(), e.name())).toList();
        return List.of(
                new Filter("from", fromLabel, FilterType.DATE, List.of()),
                new Filter("to", toLabel, FilterType.DATE, List.of()),
                new Filter("branch", "Branch", FilterType.SELECT, branches),
                new Filter("department", "Department", FilterType.SELECT, departments),
                new Filter("employee", "Person", FilterType.PERSON, List.of()));
    }

    /** The first and last day chosen. */
    record Range(LocalDate from, LocalDate to) {
    }

    /** The days chosen; without a first day the first of the month, without a last one the end of that month. */
    static Range month(Map<String, String> filters, LocalDate today) {
        var from = day(filters, "from");
        var to = day(filters, "to");
        var first = from != null ? from : (to == null ? today : to).withDayOfMonth(1);
        return new Range(first, to != null ? to : java.time.YearMonth.from(first).atEndOfMonth());
    }

    static LocalDate day(Map<String, String> filters, String name) {
        return filters.containsKey(name) ? LocalDate.parse(filters.get(name)) : null;
    }

    static UUID id(Map<String, String> filters, String name) {
        return filters.containsKey(name) ? UUID.fromString(filters.get(name)) : null;
    }
}
