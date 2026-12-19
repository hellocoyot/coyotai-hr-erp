package ai.coyot.hr.letters.application;

/** A request the user can correct. The code is translated by the screen; {@code field} names what to fix. */
public class LetterException extends RuntimeException {

    private final String code;
    private final String field;

    public LetterException(String code) {
        this(code, null);
    }

    public LetterException(String code, String field) {
        super(code);
        this.code = code;
        this.field = field;
    }

    public String code() {
        return code;
    }

    public String field() {
        return field;
    }
}
