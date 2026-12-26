package ai.coyot.hr.dataio;

import ai.coyot.hr.audit.AuditLog;
import ai.coyot.hr.files.FileKind;
import ai.coyot.hr.files.FileStorage;
import ai.coyot.hr.tenancy.application.ModuleLookup;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.hibernate.id.uuid.UuidVersion7Strategy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Excel import: download a template, fill it, upload it to be checked (nothing is saved), read the problems row
 * by row, and apply it. A file is applied only if every row is valid, and then all of it or none.
 */
@Service
public class Imports {

    public static final long MAX_BYTES = 5L * 1024 * 1024;
    /** How many issues are kept and shown. The counts are always complete. */
    static final int MAX_ISSUES = 200;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Schema(name = "ImportColumn")
    public record ColumnView(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean required,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String hint) {
    }

    @Schema(name = "ImportKindView")
    public record KindView(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String code,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String label,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<ColumnView> columns) {
    }

    @Schema(name = "ImportIssue")
    public record IssueView(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int row,
            String column,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String code,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean note) {
    }

    @Schema(name = "ImportBatch")
    public record BatchView(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String kind,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String fileName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String status,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int rows,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int errors,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int notes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canApply,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<IssueView> issues,
            Integer added,
            Integer skipped) {
    }

    private final Map<String, ImportKind> kinds = new LinkedHashMap<>();
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final FileStorage files;
    private final AuditLog audit;
    private final Clock clock;

    private final ModuleLookup modules;

    Imports(List<ImportKind> registered, JdbcTemplate jdbc, TransactionTemplate transaction, FileStorage files,
            AuditLog audit, Clock clock, ModuleLookup modules) {
        this.modules = modules;
        registered.stream().sorted(Comparator.comparing(ImportKind::code)).forEach(k -> kinds.put(k.code(), k));
        if (kinds.size() != registered.size()) {
            throw new IllegalStateException("Two import kinds share a code");
        }
        this.jdbc = jdbc;
        this.transaction = transaction;
        this.files = files;
        this.audit = audit;
        this.clock = clock;
    }

    /** What the signed-in person may import. */
    public List<KindView> kinds() {
        var scope = TenantContext.current();
        return kinds.values().stream().filter(this::switchedOn).filter(k -> scope.permissions().contains(k.permission()) || scope.companyAdmin())
                .map(k -> new KindView(k.code(), k.label(), k.columns().stream()
                        .map(c -> new ColumnView(c.name(), c.required(), c.hint())).toList())).toList();
    }

    /** An empty .xlsx with the column headers, and a second sheet explaining each column. */
    public byte[] template(String code) {
        var kind = kind(code);
        TenantContext.require(kind.permission());
        try (var book = new XSSFWorkbook(); var out = new ByteArrayOutputStream()) {
            Font bold = book.createFont();
            bold.setBold(true);
            var head = book.createCellStyle();
            head.setFont(bold);
            var data = book.createSheet("Data");
            var top = data.createRow(0);
            for (var c = 0; c < kind.columns().size(); c++) {
                var cell = top.createCell(c);
                cell.setCellValue(kind.columns().get(c).name());
                cell.setCellStyle(head);
                data.setColumnWidth(c, 28 * 256);
            }
            data.createFreezePane(0, 1);
            var notes = book.createSheet("Notes");
            var line = notes.createRow(0);
            line.createCell(0).setCellValue("Column");
            line.createCell(1).setCellValue("Needed?");
            line.createCell(2).setCellValue("Example");
            line.createCell(3).setCellValue("About");
            for (var c = 0; c < 4; c++) {
                line.getCell(c).setCellStyle(head);
                notes.setColumnWidth(c, (c == 3 ? 70 : 26) * 256);
            }
            var r = 1;
            for (var column : kind.columns()) {
                var row = notes.createRow(r++);
                row.createCell(0).setCellValue(column.name());
                row.createCell(1).setCellValue(column.required() ? "Yes" : "No");
                row.createCell(2).setCellValue(kind.example().getOrDefault(column.name(), ""));
                row.createCell(3).setCellValue(column.hint());
            }
            var rules = notes.createRow(r + 1);
            rules.createCell(0).setCellValue("Fill in the Data sheet from row 2. Up to " + SheetReader.MAX_ROWS
                    + " rows. Formulas are not allowed: paste values only.");
            book.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Reads and checks the file and keeps it for applying. Saves nothing else. */
    public BatchView check(String code, String fileName, byte[] bytes) {
        var kind = kind(code);
        var scope = TenantContext.require(kind.permission());
        var saved = files.save("import", fileName, bytes, Set.of(FileKind.ZIP), MAX_BYTES);
        Outcome outcome;
        try {
            outcome = inspect(kind, bytes);
        } catch (RuntimeException e) {
            files.delete(saved.id()); // nothing is kept for a file that could not be read
            throw e;
        }
        var id = UuidVersion7Strategy.INSTANCE.generateUuid(null);
        transaction.executeWithoutResult(tx -> jdbc.update("""
                insert into import_batches (id, tenant_id, kind, file_id, file_name, status, row_count, error_count,
                                            note_count, issues, created_at, created_by)
                values (?, ?, ?, ?, ?, 'CHECKED', ?, ?, ?, ?::jsonb, ?, ?)
                """, id, scope.tenantId(), kind.code(), saved.id(), saved.fileName(), outcome.rows(), outcome.errors(),
                outcome.notes(), JSON.writeValueAsString(outcome.kept()), Timestamp.from(clock.instant()),
                scope.userId()));
        return new BatchView(id, kind.code(), saved.fileName(), "CHECKED", outcome.rows(), outcome.errors(),
                outcome.notes(), outcome.errors() == 0, outcome.kept().stream().map(Imports::view).toList(), null, null);
    }

    /** Applies a checked file. The file is checked again first, in case the data changed since. */
    public BatchView apply(UUID batchId) {
        var scope = TenantContext.current();
        return transaction.execute(tx -> {
            var batch = jdbc.query("""
                    select kind, file_id, file_name, status, created_by from import_batches where id = ? for update
                    """, (rs, i) -> new Object[] {rs.getString(1), rs.getObject(2, UUID.class), rs.getString(3),
                            rs.getString(4), rs.getObject(5, UUID.class)}, batchId).stream().findFirst()
                    .orElseThrow(() -> new ImportException("import.missing"));
            var kind = kind((String) batch[0]);
            TenantContext.require(kind.permission());
            if (!batch[4].equals(scope.userId())) {
                throw new ImportException("import.missing");
            }
            if (!"CHECKED".equals(batch[3])) {
                throw new ImportException("import.already-applied");
            }
            var content = files.read((UUID) batch[1]).orElseThrow(() -> new ImportException("import.missing"));
            var outcome = inspect(kind, content.bytes());
            if (outcome.errors() > 0) {
                throw new ImportException("import.changed");
            }
            var result = kind.apply(outcome.data(), outcome.all().stream().filter(ImportKind.Issue::note).toList());
            jdbc.update("""
                    update import_batches set status = 'APPLIED', applied_at = ?, added_count = ?, skipped_count = ?,
                        row_count = ?, error_count = 0, note_count = ?, issues = ?::jsonb where id = ?
                    """, Timestamp.from(clock.instant()), result.added(), result.skipped(), outcome.rows(),
                    outcome.notes(), JSON.writeValueAsString(outcome.kept()), batchId);
            audit.record("CREATE", "Import", batchId, "Imported " + kind.label().toLowerCase() + " from "
                    + batch[2] + ": " + result.added() + " added, " + result.skipped() + " skipped");
            return new BatchView(batchId, kind.code(), (String) batch[2], "APPLIED", outcome.rows(), 0,
                    outcome.notes(), false, outcome.kept().stream().map(Imports::view).toList(), result.added(),
                    result.skipped());
        });
    }

    // ----- inside -----

    private record Outcome(List<ImportKind.Row> data, List<ImportKind.Issue> all, int rows, int errors, int notes) {
        List<ImportKind.Issue> kept() {
            return all.stream().limit(MAX_ISSUES).toList();
        }
    }

    private Outcome inspect(ImportKind kind, byte[] bytes) {
        var sheet = SheetReader.read(bytes, kind.columns());
        var issues = new ArrayList<ImportKind.Issue>();
        var rows = new ArrayList<ImportKind.Row>();
        for (var line : sheet.lines()) {
            var row = new ImportKind.Row(line.number(), line.values());
            rows.add(row);
            for (var column : kind.columns()) {
                if (line.formulaColumns().contains(column.name())) {
                    issues.add(new ImportKind.Issue(row.number(), column.name(), "formula", false));
                    continue;
                }
                var value = row.get(column.name());
                if (column.required() && value.isBlank()) {
                    issues.add(new ImportKind.Issue(row.number(), column.name(), "required", false));
                } else if (value.length() > column.maxLength()) {
                    issues.add(new ImportKind.Issue(row.number(), column.name(), "too-long", false));
                }
            }
        }
        // Rules of the kind run only on rows that passed the basics, so they can trust what they read.
        var basicsBad = issues.stream().map(ImportKind.Issue::row).collect(java.util.stream.Collectors.toSet());
        var good = rows.stream().filter(r -> !basicsBad.contains(r.number())).toList();
        kind.check(good, new ImportKind.Issues(issues));
        issues.sort(Comparator.comparingInt(ImportKind.Issue::row).thenComparing(ImportKind.Issue::column,
                Comparator.nullsFirst(Comparator.naturalOrder())));
        var errors = (int) issues.stream().filter(i -> !i.note()).count();
        return new Outcome(rows, issues, rows.size(), errors, issues.size() - errors);
    }

    private ImportKind kind(String code) {
        var kind = kinds.get(code);
        if (kind == null || !switchedOn(kind)) {
            throw new ImportException("import.unknown");
        }
        return kind;
    }

    private boolean switchedOn(ImportKind kind) {
        return kind.module() == null || modules.enabledFor(TenantContext.current().tenantId()).contains(kind.module());
    }

    private static IssueView view(ImportKind.Issue issue) {
        return new IssueView(issue.row(), issue.column(), issue.code(), issue.note());
    }
}
