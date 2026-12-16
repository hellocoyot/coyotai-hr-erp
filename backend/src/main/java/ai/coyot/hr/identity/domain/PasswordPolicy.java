package ai.coyot.hr.identity.domain;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;

public class PasswordPolicy {

    public static final int MIN_LENGTH = 8;
    public static final int MAX_LENGTH = 128;

    public enum Problem {
        TOO_SHORT, TOO_LONG, COMMON, CONTAINS_PERSONAL_WORD
    }

    private final Set<String> common;
    private final String productName;

    public PasswordPolicy(Set<String> commonLowerCase, String productName) {
        this.common = commonLowerCase;
        this.productName = productName.toLowerCase(Locale.ROOT);
    }

    public Optional<Problem> check(String password, String email) {
        int length = password.codePointCount(0, password.length());
        if (length < MIN_LENGTH) {
            return Optional.of(Problem.TOO_SHORT);
        }
        if (length > MAX_LENGTH) {
            return Optional.of(Problem.TOO_LONG);
        }
        var lower = password.toLowerCase(Locale.ROOT);
        if (common.contains(lower)) {
            return Optional.of(Problem.COMMON);
        }
        var emailName = email.substring(0, Math.max(0, email.indexOf('@'))).toLowerCase(Locale.ROOT);
        if (lower.contains(productName) || (emailName.length() >= 3 && lower.contains(emailName))) {
            return Optional.of(Problem.CONTAINS_PERSONAL_WORD);
        }
        return Optional.empty();
    }
}
