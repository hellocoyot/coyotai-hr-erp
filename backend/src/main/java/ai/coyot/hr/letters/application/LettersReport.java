package ai.coyot.hr.letters.application;

import ai.coyot.hr.reports.ReportDefinition;
import ai.coyot.hr.reports.Reports;
import ai.coyot.hr.tenancy.application.Permission;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Every letter made, newest first, for Excel. */
@Component
class LettersReport implements ReportDefinition {

    private final LetterService letters;

    LettersReport(LetterService letters) {
        this.letters = letters;
    }

    @Override
    public String code() {
        return "letters";
    }

    @Override
    public String label() {
        return "Letters";
    }

    @Override
    public String module() {
        return "letters";
    }

    @Override
    public Permission permission() {
        return Permission.LETTERS_GENERATE;
    }

    @Override
    public List<Column> columns() {
        return List.of(
                new Column("reference", "Reference", Type.TEXT, true),
                new Column("kind", "Letter", Type.TEXT, true),
                new Column("employeeNumber", "Employee number", Type.TEXT, true),
                new Column("employee", "Employee", Type.TEXT, true),
                new Column("issuedOn", "Date", Type.DATE, true),
                new Column("templateVersion", "Wording version", Type.NUMBER, false),
                new Column("emailed", "Emailed", Type.YES_NO, false),
                new Column("madeBy", "Made by", Type.TEXT, true));
    }

    @Override
    public List<Filter> filters() {
        return List.of(new Filter("kind", "Letter", FilterType.SELECT, Arrays.stream(LetterKind.values())
                .map(k -> new Option(k.name(), k.documentType())).toList()));
    }

    @Override
    public List<Map<String, Object>> rows(Map<String, String> filters) {
        var kind = filters.get("kind") == null || filters.get("kind").isBlank() ? null
                : LetterKind.valueOf(filters.get("kind"));
        return letters.list(kind, null, 0, Reports.MAX_ROWS + 1).items().stream().map(l -> {
            var row = new LinkedHashMap<String, Object>();
            row.put("reference", l.reference());
            row.put("kind", l.kind().documentType());
            row.put("employeeNumber", l.employeeNumber());
            row.put("employee", l.employeeName());
            row.put("issuedOn", l.issuedOn());
            row.put("templateVersion", l.templateVersion());
            row.put("emailed", l.emailed());
            row.put("madeBy", l.madeBy());
            return (Map<String, Object>) row;
        }).toList();
    }
}
