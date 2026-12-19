package ai.coyot.hr.letters.application;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Fills {{fields}} of a letter's wording. Pure text work, no database. */
final class LetterMerge {

    static final int MOST_CHARACTERS = 20_000;
    private static final Pattern FIELD = Pattern.compile("\\{\\{\\s*([A-Za-z]+\\.[A-Za-z]+)\\s*}}");

    private LetterMerge() {
    }

    /** The fields used in the wording, in order, without repeats. */
    static List<String> fieldsIn(String body) {
        var found = new ArrayList<String>();
        var matcher = FIELD.matcher(body);
        while (matcher.find()) {
            if (!found.contains(matcher.group(1))) {
                found.add(matcher.group(1));
            }
        }
        return found;
    }

    /** Refuses wording with a field that does not exist or with a stray {{ or }}. */
    static void validate(String body, Set<String> allowed) {
        if (body == null || body.isBlank() || body.length() > MOST_CHARACTERS) {
            throw new LetterException("letter.body");
        }
        for (var field : fieldsIn(body)) {
            if (!allowed.contains(field)) {
                throw new LetterException("letter.field", field);
            }
        }
        var rest = FIELD.matcher(body).replaceAll("");
        if (rest.contains("{{") || rest.contains("}}")) {
            throw new LetterException("letter.braces");
        }
    }

    /**
     * Replaces each field by its value. A line that uses fields which are all empty is left out (so an optional
     * "Pay: {{extra.pay}}" line disappears when no pay was typed). Never more than one blank line in a row.
     */
    static String merge(String body, Map<String, String> values) {
        var out = new ArrayList<String>();
        for (var line : body.replace("\r\n", "\n").split("\n", -1)) {
            var matcher = FIELD.matcher(line);
            var any = false;
            var allEmpty = true;
            var result = new StringBuilder();
            while (matcher.find()) {
                any = true;
                var value = values.getOrDefault(matcher.group(1), "");
                if (!value.isBlank()) {
                    allEmpty = false;
                }
                matcher.appendReplacement(result, java.util.regex.Matcher.quoteReplacement(value));
            }
            matcher.appendTail(result);
            if (any && allEmpty) {
                continue;
            }
            var text = result.toString();
            if (text.isBlank() && !out.isEmpty() && out.get(out.size() - 1).isBlank()) {
                continue;
            }
            out.add(text);
        }
        return String.join("\n", out).strip();
    }

    /** The characters the built-in PDF fonts can print (English and Western European text). */
    static boolean printable(String text) {
        for (var i = 0; i < text.length(); i++) {
            var c = text.charAt(i);
            var ok = c == '\n' || c == '\t' || (c >= 0x20 && c <= 0x7E) || (c >= 0xA0 && c <= 0xFF)
                    || "\u2018\u2019\u201C\u201D\u2013\u2014\u2022\u2026\u20AC\u2122".indexOf(c) >= 0;
            if (!ok) {
                return false;
            }
        }
        return true;
    }
}
