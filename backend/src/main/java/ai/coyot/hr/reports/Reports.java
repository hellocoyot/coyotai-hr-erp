package ai.coyot.hr.reports;

import ai.coyot.hr.audit.AuditLog;
import ai.coyot.hr.dataio.SheetWriter;
import ai.coyot.hr.tenancy.application.ModuleLookup;
import ai.coyot.hr.tenancy.application.ModuleOffException;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.hibernate.id.uuid.UuidVersion7Strategy;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** The report engine: a list of reports, running them, files, and saved reports. */
@Service
public class Reports {

    /** A report with more rows than this is cut off (and says so). */
    public static final int MAX_ROWS = 50_000;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Schema(name = "ReportColumn")
    public record ColumnView(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String key,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String label,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ReportDefinition.Type type,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean byDefault) {
    }

    @Schema(name = "ReportFilter")
    public record FilterView(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String label,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ReportDefinition.FilterType type,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<ReportDefinition.Option> options) {
    }

    @Schema(name = "ReportInfo")
    public record Info(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String code,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String label,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<ColumnView> columns,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<FilterView> filters) {
    }

    @Schema(name = "ReportResult")
    public record Result(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<ColumnView> columns,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<List<Object>> rows,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long total,
            /** True when the report was cut off at {@link Reports#MAX_ROWS} rows. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean cutOff,
            /** A last line for reports that have one (such as a total), in the order of {@code columns}; else empty. */
            List<Object> totalRow) {
    }

    @Schema(name = "SavedReport")
    public record Saved(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Map<String, String> filters,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> columns) {
    }

    /** A file ready to send. */
    public record File(String name, String contentType, byte[] bytes) {
    }

    private final Map<String, ReportDefinition> reports = new LinkedHashMap<>();
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final AuditLog audit;
    private final ModuleLookup modules;
    private final Clock clock;

    Reports(List<ReportDefinition> registered, JdbcTemplate jdbc, TransactionTemplate transaction, AuditLog audit,
            Clock clock, ModuleLookup modules) {
        this.modules = modules;
        registered.stream().sorted(Comparator.comparing(ReportDefinition::code)).forEach(r -> reports.put(r.code(), r));
        if (reports.size() != registered.size()) {
            throw new IllegalStateException("Two reports share a code");
        }
        this.jdbc = jdbc;
        this.transaction = transaction;
        this.audit = audit;
        this.clock = clock;
    }

    /** The reports the signed-in person may run. */
    public List<Info> list() {
        var scope = signedIn();
        var on = modules.enabledFor(scope.tenantId());
        return reports.values().stream().filter(r -> allowed(r, scope) && switchedOn(r, on)).map(this::info).toList();
    }

    public Info info(String code) {
        return info(definition(code));
    }

    /** Runs a report: filtered, sorted, the chosen columns, one page. */
    public Result run(String code, Map<String, String> filters, List<String> columns, String sort, boolean descending,
            int page, int size) {
        var report = definition(code);
        var chosen = chosen(report, columns);
        var all = fetch(report, filters);
        sort(all.rows(), chosen, sort, descending, report);
        var from = Math.min(all.rows().size(), page * size);
        var slice = all.rows().subList(from, Math.min(all.rows().size(), from + size));
        var total = report.totalRow(all.rows());
        return new Result(chosen.stream().map(Reports::view).toList(), cells(slice, chosen), all.rows().size(),
                all.cutOff(), total == null ? null : cells(List.of(total), chosen).get(0));
    }

    /** The whole report as an Excel or CSV file. The export is written to the audit log. */
    public File export(String code, Map<String, String> filters, List<String> columns, String sort,
            boolean descending, String format) {
        var report = definition(code);
        if (!format.equals("xlsx") && !format.equals("csv")) {
            throw new ReportException("report.format");
        }
        var chosen = chosen(report, columns);
        var all = fetch(report, filters);
        sort(all.rows(), chosen, sort, descending, report);
        var headers = chosen.stream().map(ReportDefinition.Column::label).toList();
        var lines = new ArrayList<>(all.rows());
        var total = report.totalRow(all.rows());
        if (total != null) {
            lines.add(total);
        }
        var rows = cells(lines, chosen).stream().map(row -> row.stream().map(Reports::fileValue).toList()).toList();
        var bytes = format.equals("xlsx") ? SheetWriter.xlsx(report.label(), headers, rows) : SheetWriter.csv(headers, rows);
        transaction.executeWithoutResult(tx -> audit.record("ACCESS", "Report", null,
                "Exported report “" + report.label() + "” (" + format + ", " + all.rows().size() + " rows)"));
        var name = report.code() + "-" + LocalDate.now(clock.withZone(java.time.ZoneOffset.UTC)) + "." + format;
        return new File(name, format.equals("xlsx")
                ? "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" : "text/csv; charset=utf-8", bytes);
    }

    // ----- saved reports -----

    public List<Saved> saved(String code) {
        var scope = signedIn();
        definition(code);
        return transaction.execute(tx -> jdbc.query("""
                select id, name, filters::text, columns::text from saved_reports
                where user_id = ? and report_code = ? order by lower(name)
                """, (rs, i) -> new Saved(rs.getObject(1, UUID.class), rs.getString(2),
                        JSON.readValue(rs.getString(3), new TypeReference<Map<String, String>>() { }),
                        JSON.readValue(rs.getString(4), new TypeReference<List<String>>() { })),
                scope.userId(), code));
    }

    public UUID save(String code, String name, Map<String, String> filters, List<String> columns) {
        var scope = signedIn();
        var report = definition(code);
        chosen(report, columns);
        if (name == null || name.isBlank() || name.strip().length() > 100) {
            throw new ReportException("report.name");
        }
        var id = UuidVersion7Strategy.INSTANCE.generateUuid(null);
        try {
            transaction.executeWithoutResult(tx -> jdbc.update("""
                    insert into saved_reports (id, tenant_id, user_id, report_code, name, filters, columns, created_at)
                    values (?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?)
                    """, id, scope.tenantId(), scope.userId(), code, name.strip(),
                    JSON.writeValueAsString(filters == null ? Map.of() : filters),
                    JSON.writeValueAsString(columns == null ? List.of() : columns), Timestamp.from(clock.instant())));
        } catch (DuplicateKeyException e) {
            throw new ReportException("report.name-taken");
        }
        return id;
    }

    /** Only the person's own saved reports can be removed. */
    public void removeSaved(UUID id) {
        var scope = signedIn();
        var removed = transaction.execute(tx -> jdbc.update("delete from saved_reports where id = ? and user_id = ?",
                id, scope.userId()));
        if (removed == 0) {
            throw new ReportException("report.missing");
        }
    }

    // ----- inside -----

    private record Fetched(List<Map<String, Object>> rows, boolean cutOff) {
    }

    private Fetched fetch(ReportDefinition report, Map<String, String> filters) {
        var given = new LinkedHashMap<String, String>();
        var known = report.filters();
        if (filters != null) {
            filters.forEach((name, value) -> {
                var filter = known.stream().filter(f -> f.name().equals(name)).findFirst()
                        .orElseThrow(() -> new ReportException("report.filter"));
                if (value == null || value.isBlank()) {
                    return;
                }
                if (filter.type() == ReportDefinition.FilterType.DATE) {
                    try {
                        LocalDate.parse(value.strip());
                    } catch (java.time.format.DateTimeParseException e) {
                        throw new ReportException("report.filter");
                    }
                }
                if (filter.type() == ReportDefinition.FilterType.PERSON) {
                    try {
                        UUID.fromString(value.strip());
                    } catch (IllegalArgumentException e) {
                        throw new ReportException("report.filter");
                    }
                }
                if (filter.type() == ReportDefinition.FilterType.SELECT
                        && filter.options().stream().noneMatch(o -> o.value().equals(value.strip()))) {
                    throw new ReportException("report.filter");
                }
                given.put(name, value.strip());
            });
        }
        var rows = new ArrayList<>(report.rows(given));
        var cut = rows.size() > MAX_ROWS;
        return new Fetched(cut ? new ArrayList<>(rows.subList(0, MAX_ROWS)) : rows, cut);
    }

    private List<ReportDefinition.Column> chosen(ReportDefinition report, List<String> keys) {
        if (keys == null || keys.isEmpty()) {
            return report.columns().stream().filter(ReportDefinition.Column::byDefault).toList();
        }
        var out = new ArrayList<ReportDefinition.Column>();
        for (var key : keys) {
            out.add(report.columns().stream().filter(c -> c.key().equals(key)).findFirst()
                    .orElseThrow(() -> new ReportException("report.column")));
        }
        if (out.stream().map(ReportDefinition.Column::key).distinct().count() != out.size()) {
            throw new ReportException("report.column");
        }
        return out;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void sort(List<Map<String, Object>> rows, List<ReportDefinition.Column> chosen, String sort,
            boolean descending, ReportDefinition report) {
        if (sort == null || sort.isBlank()) {
            return;
        }
        if (report.columns().stream().noneMatch(c -> c.key().equals(sort))) {
            throw new ReportException("report.column");
        }
        Comparator<Object> value = Comparator.nullsLast((a, b) -> a instanceof Comparable x && a.getClass() == b.getClass()
                ? x.compareTo(b) : String.valueOf(a).compareToIgnoreCase(String.valueOf(b)));
        Comparator<Map<String, Object>> order = Comparator.comparing(row -> row.get(sort),
                descending ? value.reversed() : value);
        rows.sort(order);
    }

    private static List<List<Object>> cells(List<Map<String, Object>> rows, List<ReportDefinition.Column> columns) {
        return rows.stream().map(row -> columns.stream().map(c -> row.get(c.key())).toList()).toList();
    }

    private static Object fileValue(Object value) {
        return value instanceof Instant instant ? instant.toString().replace('T', ' ').replaceAll("\\.\\d+Z$", "Z")
                : value;
    }

    private Info info(ReportDefinition report) {
        return new Info(report.code(), report.label(), report.columns().stream().map(Reports::view).toList(),
                report.filters().stream().map(f -> new FilterView(f.name(), f.label(), f.type(), f.options() == null
                        ? List.of() : f.options())).toList());
    }

    private static ColumnView view(ReportDefinition.Column column) {
        return new ColumnView(column.key(), column.label(), column.type(), column.byDefault());
    }

    private ReportDefinition definition(String code) {
        var scope = signedIn();
        var report = reports.get(code);
        if (report == null) {
            throw new ReportException("report.missing");
        }
        if (!switchedOn(report, modules.enabledFor(scope.tenantId()))) {
            throw new ModuleOffException();
        }
        TenantContext.require(report.permission());
        return report;
    }

    private static boolean switchedOn(ReportDefinition report, Set<String> on) {
        return report.module() == null || on.contains(report.module());
    }

    private static boolean allowed(ReportDefinition report, TenantContext.Scope scope) {
        return scope.permissions().contains(report.permission());
    }

    private static TenantContext.Scope signedIn() {
        var scope = TenantContext.current();
        if (scope.userId() == null || scope.tenantId() == null) {
            throw new org.springframework.security.access.AccessDeniedException("Not signed in to a company");
        }
        return scope;
    }
}
