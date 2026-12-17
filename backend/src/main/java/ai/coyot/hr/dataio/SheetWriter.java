package ai.coyot.hr.dataio;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

/**
 * Writes lists as Excel (.xlsx) or CSV files. Text that starts with = + - @ (or a tab or line break) gets a quote
 * mark in front, so a spreadsheet program can never run it as a formula.
 */
public final class SheetWriter {

    private SheetWriter() {
    }

    /** Text safe to open in a spreadsheet. */
    public static String safe(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        var first = text.charAt(0);
        return first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r'
                || first == '\n' ? "'" + text : text;
    }

    /** One Excel sheet. Numbers stay numbers; everything else is written as safe text. */
    public static byte[] xlsx(String sheetName, List<String> headers, List<List<Object>> rows) {
        try (var book = new SXSSFWorkbook(100); var out = new ByteArrayOutputStream()) {
            var sheet = book.createSheet(sheetName.replaceAll("[\\\\/*?:\\[\\]]", " "));
            Font bold = book.createFont();
            bold.setBold(true);
            CellStyle head = book.createCellStyle();
            head.setFont(bold);
            var top = sheet.createRow(0);
            for (var c = 0; c < headers.size(); c++) {
                var cell = top.createCell(c);
                cell.setCellValue(safe(headers.get(c)));
                cell.setCellStyle(head);
            }
            sheet.createFreezePane(0, 1);
            var r = 1;
            for (var row : rows) {
                var line = sheet.createRow(r++);
                for (var c = 0; c < row.size(); c++) {
                    var value = row.get(c);
                    if (value == null) {
                        continue;
                    }
                    var cell = line.createCell(c);
                    if (value instanceof Number n && !(value instanceof BigDecimal)) {
                        cell.setCellValue(n.doubleValue());
                    } else if (value instanceof BigDecimal d) {
                        cell.setCellValue(d.doubleValue());
                    } else if (value instanceof Boolean b) {
                        cell.setCellValue(b ? "Yes" : "No");
                    } else {
                        cell.setCellValue(safe(text(value)));
                    }
                }
            }
            for (var c = 0; c < headers.size(); c++) {
                sheet.setColumnWidth(c, 24 * 256);
            }
            book.write(out);
            book.dispose();
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** CSV with a byte-order mark (so Excel reads accents correctly), comma separated, one line per row. */
    public static byte[] csv(List<String> headers, List<List<Object>> rows) {
        var out = new StringBuilder("﻿");
        line(out, headers.stream().map(h -> (Object) h).toList());
        rows.forEach(row -> line(out, row));
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void line(StringBuilder out, List<Object> cells) {
        for (var i = 0; i < cells.size(); i++) {
            if (i > 0) {
                out.append(',');
            }
            var value = cells.get(i);
            var text = value instanceof Number || value instanceof BigDecimal ? String.valueOf(value)
                    : safe(value == null ? "" : text(value));
            if (text.contains(",") || text.contains("\"") || text.contains("\n") || text.contains("\r")) {
                text = "\"" + text.replace("\"", "\"\"") + "\"";
            }
            out.append(text);
        }
        out.append("\r\n");
    }

    private static String text(Object value) {
        if (value instanceof Boolean b) {
            return b ? "Yes" : "No";
        }
        if (value instanceof Instant || value instanceof LocalDate || value instanceof OffsetDateTime) {
            return value.toString();
        }
        return String.valueOf(value);
    }
}
