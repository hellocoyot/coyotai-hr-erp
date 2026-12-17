package ai.coyot.hr.dataio;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.util.IOUtils;

/**
 * Reads the first sheet of an .xlsx file as text. Formulas are never run (a formula cell is reported instead),
 * and the file is refused if it unpacks to something much bigger than it looks (a "zip bomb").
 */
final class SheetReader {

    static final int MAX_ROWS = 5_000;

    /** One data row: its number in the sheet (the header is row 1) and what each column holds. */
    record Line(int number, Map<String, String> values, List<String> formulaColumns) {
    }

    record Sheet(List<Line> lines) {
    }

    static {
        // The file is at most 5 MB; refuse anything that unpacks to more than 60 MB or packs tighter than 1:100.
        ZipSecureFile.setMinInflateRatio(0.01);
        ZipSecureFile.setMaxEntrySize(60L * 1024 * 1024);
        ZipSecureFile.setMaxTextSize(20L * 1024 * 1024);
        IOUtils.setByteArrayMaxOverride(60 * 1024 * 1024);
    }

    private SheetReader() {
    }

    /**
     * @param definitions the columns the import expects. The needed ones must be in row 1 (any order, any
     *                    capitals); the others may be left out. Other columns in the file are ignored.
     */
    static Sheet read(byte[] file, List<ImportKind.Column> definitions) {
        var columns = definitions.stream().map(ImportKind.Column::name).toList();
        try (var book = WorkbookFactory.create(new ByteArrayInputStream(file))) {
            if (book.getNumberOfSheets() == 0) {
                throw new ImportException("import.empty");
            }
            var sheet = book.getSheetAt(0);
            if (sheet.getLastRowNum() > MAX_ROWS) {
                throw new ImportException("import.too-many-rows");
            }
            var header = sheet.getRow(0);
            if (header == null) {
                throw new ImportException("import.headers", definitions.stream().filter(ImportKind.Column::required)
                        .map(ImportKind.Column::name).collect(java.util.stream.Collectors.joining(", ")));
            }
            var at = new HashMap<String, Integer>();
            for (var cell : header) {
                var name = text(cell, null);
                if (name != null && !name.isBlank()) {
                    at.putIfAbsent(name.strip().toLowerCase(), cell.getColumnIndex());
                }
            }
            var missing = definitions.stream().filter(ImportKind.Column::required).map(ImportKind.Column::name)
                    .filter(c -> !at.containsKey(c.toLowerCase())).toList();
            if (!missing.isEmpty()) {
                throw new ImportException("import.headers", String.join(", ", missing));
            }
            var lines = new ArrayList<Line>();
            for (var r = 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                var values = new LinkedHashMap<String, String>();
                var formulas = new ArrayList<String>();
                var any = false;
                for (var column : columns) {
                    var position = at.get(column.toLowerCase());
                    var cell = position == null ? null : row.getCell(position);
                    if (cell != null && cell.getCellType() == CellType.FORMULA) {
                        formulas.add(column);
                        values.put(column, "");
                        any = true;
                        continue;
                    }
                    var value = text(cell, formulas);
                    values.put(column, value == null ? "" : value);
                    any |= value != null && !value.isBlank();
                }
                if (any) {
                    lines.add(new Line(r + 1, values, formulas));
                }
            }
            if (lines.isEmpty()) {
                throw new ImportException("import.empty");
            }
            return new Sheet(lines);
        } catch (ImportException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            // Not an Excel file, damaged, password-protected, or a zip bomb.
            throw new ImportException("import.unreadable");
        }
    }

    /** What a cell holds, as plain trimmed text. Null for an empty cell. */
    private static String text(Cell cell, List<String> formulas) {
        if (cell == null) {
            return null;
        }
        return switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue().strip();
            case NUMERIC -> {
                if (DateUtil.isCellDateFormatted(cell)) {
                    yield cell.getLocalDateTimeCellValue().toLocalDate().toString();
                }
                yield BigDecimal.valueOf(cell.getNumericCellValue()).stripTrailingZeros().toPlainString();
            }
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case BLANK -> null;
            default -> null;
        };
    }
}
