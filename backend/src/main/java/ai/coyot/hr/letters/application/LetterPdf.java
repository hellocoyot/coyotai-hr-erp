package ai.coyot.hr.letters.application;

import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import javax.imageio.ImageIO;

/** Turns a merged letter into an A4 PDF: letterhead on top, the wording, then the signature block. */
final class LetterPdf {

    /** What the page needs besides the wording. Pictures may be null. */
    record Page(String companyName, String letterheadLines, byte[] logo, String signerName, String signerTitle,
            byte[] signature, byte[] stamp) {
    }

    private LetterPdf() {
    }

    static byte[] render(Page page, String mergedText) {
        var html = html(page, mergedText);
        try (var out = new ByteArrayOutputStream()) {
            var builder = new PdfRendererBuilder();
            builder.useFastMode();
            builder.withHtmlContent(html, null);
            builder.toStream(out);
            builder.run();
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("The letter could not be made into a PDF", e);
        }
    }

    static String html(Page page, String text) {
        var h = new StringBuilder();
        h.append("""
                <html xmlns="http://www.w3.org/1999/xhtml"><head><meta charset="UTF-8"/><style>
                @page { size: A4; margin: 18mm 20mm 20mm 20mm; }
                body { font-family: sans-serif; font-size: 10.5pt; line-height: 1.45; color: #111; }
                .head { border-bottom: 1.5px solid #444; padding-bottom: 6px; margin-bottom: 18px; }
                .head table { width: 100%; }
                .name { font-size: 15pt; font-weight: 700; margin: 0; }
                .lines { font-size: 9pt; color: #444; margin: 2px 0 0 0; }
                h1 { font-weight: 700; text-align: center; font-size: 13pt; margin: 8px 0 14px 0; }
                p { margin: 0 0 9px 0; }
                .sign { margin-top: 26px; }
                .sign td { vertical-align: bottom; padding-right: 26px; }
                .sign img { max-height: 22mm; max-width: 55mm; }
                .signer { font-weight: 700; margin: 2px 0 0 0; }
                </style></head><body>
                """);
        h.append("<div class=\"head\"><table><tr>");
        var logo = image(page.logo());
        if (logo != null) {
            h.append("<td style=\"width:24mm\"><img style=\"max-height:20mm;max-width:22mm\" src=\"").append(logo)
                    .append("\"/></td>");
        }
        h.append("<td><p class=\"name\">").append(escape(page.companyName())).append("</p>");
        if (page.letterheadLines() != null && !page.letterheadLines().isBlank()) {
            var lines = new StringBuilder();
            for (var line : page.letterheadLines().strip().split("\\R")) {
                if (!line.isBlank()) {
                    lines.append(lines.isEmpty() ? "" : "<br/>").append(escape(line.strip()));
                }
            }
            h.append("<p class=\"lines\">").append(lines).append("</p>");
        }
        h.append("</td></tr></table></div>");
        for (var block : text.split("\n\\s*\n")) {
            var lines = block.strip().split("\n");
            if (lines.length == 1 && lines[0].startsWith("# ")) {
                h.append("<h1>").append(escape(lines[0].substring(2).strip())).append("</h1>");
                continue;
            }
            var paragraph = new StringBuilder();
            for (var line : lines) {
                if (line.startsWith("# ")) {
                    line = line.substring(2);
                }
                paragraph.append(paragraph.isEmpty() ? "" : "<br/>").append(escape(line));
            }
            h.append("<p>").append(paragraph).append("</p>");
        }
        h.append("<table class=\"sign\"><tr><td>");
        var signature = image(page.signature());
        if (signature != null) {
            h.append("<img src=\"").append(signature).append("\"/><br/>");
        } else {
            h.append("<br/><br/><br/>");
        }
        if (page.signerName() != null && !page.signerName().isBlank()) {
            h.append("<p class=\"signer\">").append(escape(page.signerName())).append("</p>");
        } else {
            h.append("<p class=\"signer\">Authorised signatory</p>");
        }
        if (page.signerTitle() != null && !page.signerTitle().isBlank()) {
            h.append("<p>").append(escape(page.signerTitle())).append("<br/>").append(escape(page.companyName()))
                    .append("</p>");
        } else {
            h.append("<p>").append(escape(page.companyName())).append("</p>");
        }
        h.append("</td>");
        var stamp = image(page.stamp());
        if (stamp != null) {
            h.append("<td><img src=\"").append(stamp).append("\"/></td>");
        }
        h.append("</tr></table></body></html>");
        return h.toString();
    }

    /** A picture as an inline address, or null when it is missing or the renderer cannot read it (such as WebP). */
    private static String image(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        try {
            if (ImageIO.read(new ByteArrayInputStream(bytes)) == null) {
                return null;
            }
        } catch (IOException e) {
            return null;
        }
        var png = bytes.length > 3 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G';
        return "data:image/" + (png ? "png" : "jpeg") + ";base64," + Base64.getEncoder().encodeToString(bytes);
    }

    static String escape(String text) {
        var out = new StringBuilder();
        for (var c : text.toCharArray()) {
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&#39;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }
}
