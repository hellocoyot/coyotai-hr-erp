package ai.coyot.hr.reports;

import ai.coyot.hr.tenancy.application.Permission;
import java.util.List;
import java.util.Map;

/**
 * One report. A module registers one as a Spring bean: its columns, its filters, and a way to produce the rows.
 * The engine does the rest: choosing columns, sorting, paging, Excel and CSV files, saved reports, and the
 * permission and audit checks.
 */
public interface ReportDefinition {

    enum Type { TEXT, NUMBER, DATE, DATETIME, YES_NO }

    enum FilterType { TEXT, SELECT, DATE, PERSON }

    /** @param key what rows are keyed by; @param label the heading in files; @param byDefault shown unless unticked */
    record Column(String key, String label, Type type, boolean byDefault) {
    }

    record Option(String value, String label) {
    }

    /** A DATE filter is a day written as 2026-12-31. A SELECT lists its options. A PERSON is an employee's id. */
    record Filter(String name, String label, FilterType type, List<Option> options) {
    }

    String code();

    String label();

    Permission permission();

    /** The module this report belongs to: it is gone while that module is off. {@code null}: the Reports module alone. */
    default String module() {
        return null;
    }

    List<Column> columns();

    /** The filters people may use. May depend on the company (for example the kinds that appear in its audit log). */
    List<Filter> filters();

    /**
     * Every row that matches, newest or most natural order first. Keys are the column keys; values are text,
     * numbers, true/false, {@code Instant} or {@code LocalDate}. At most {@link Reports#MAX_ROWS} are used.
     * Filters the person left empty are absent from the map.
     */
    List<Map<String, Object>> rows(Map<String, String> filters);

    /**
     * An optional last line, for example the totals of a count report. It is shown below the rows and added at the
     * end of an Excel or CSV file; it is never sorted or paged. Keys are column keys. {@code null}: no such line.
     */
    default Map<String, Object> totalRow(List<Map<String, Object>> rows) {
        return null;
    }
}
