package ai.coyot.hr.letters.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Known answers for filling a letter's wording. No database. */
class LetterMergeTest {

    static final Set<String> ALLOWED = Set.of("employee.name", "job.title", "extra.pay");

    @Test
    void fieldsAreFoundOnceEachInOrderWhateverTheSpacing() {
        assertThat(LetterMerge.fieldsIn("Dear {{employee.name}}, {{ job.title }} and {{employee.name}} again"))
                .containsExactly("employee.name", "job.title");
        assertThat(LetterMerge.fieldsIn("no fields here")).isEmpty();
    }

    @Test
    void wordingWithAnUnknownFieldOrStrayBracesIsRefused() {
        LetterMerge.validate("Dear {{employee.name}}", ALLOWED);
        assertThatThrownBy(() -> LetterMerge.validate("Pay {{employee.salary}}", ALLOWED))
                .isInstanceOfSatisfying(LetterException.class, e -> {
                    assertThat(e.code()).isEqualTo("letter.field");
                    assertThat(e.field()).isEqualTo("employee.salary");
                });
        assertThatThrownBy(() -> LetterMerge.validate("Dear {{employee.name}} and {{ oops", ALLOWED))
                .isInstanceOfSatisfying(LetterException.class, e -> assertThat(e.code()).isEqualTo("letter.braces"));
        assertThatThrownBy(() -> LetterMerge.validate("  ", ALLOWED)).isInstanceOf(LetterException.class);
        assertThatThrownBy(() -> LetterMerge.validate("x".repeat(LetterMerge.MOST_CHARACTERS + 1), ALLOWED))
                .isInstanceOf(LetterException.class);
    }

    @Test
    void valuesAreFilledInAndAValueWithBracesOrDollarsIsKeptAsText() {
        var text = LetterMerge.merge("Dear {{employee.name}},\nRole: {{job.title}}",
                Map.of("employee.name", "A. $1 {{x}}", "job.title", "Nurse"));
        assertThat(text).isEqualTo("Dear A. $1 {{x}},\nRole: Nurse");
    }

    @Test
    void aLineWhoseFieldsAreAllEmptyIsLeftOutAndBlankLinesDoNotPileUp() {
        var body = "Hello {{employee.name}}\n\nPay: {{extra.pay}}\n\nBye";
        assertThat(LetterMerge.merge(body, Map.of("employee.name", "Asha", "extra.pay", "")))
                .isEqualTo("Hello Asha\n\nBye");
        assertThat(LetterMerge.merge(body, Map.of("employee.name", "Asha", "extra.pay", "INR 50,000")))
                .isEqualTo("Hello Asha\n\nPay: INR 50,000\n\nBye");
        // A line with text and one empty field stays (only lines made of empty fields go).
        assertThat(LetterMerge.merge("Hello {{employee.name}} {{extra.pay}}", Map.of("employee.name", "Asha")))
                .isEqualTo("Hello Asha");
    }

    @Test
    void onlyCharactersTheBuiltInFontsCanPrintAreAllowed() {
        assertThat(LetterMerge.printable("Plain text, café, “quotes”, – dash, €5\nnew line")).isTrue();
        assertThat(LetterMerge.printable("മലയാളം")).isFalse();
        assertThat(LetterMerge.printable("مرحبا")).isFalse();
    }
}
