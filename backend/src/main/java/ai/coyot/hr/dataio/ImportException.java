package ai.coyot.hr.dataio;

/** A whole import file was refused (not one row). The code picks the translated message. */
public class ImportException extends RuntimeException {

    private final String code;
    private final String detail;

    public ImportException(String code) {
        this(code, null);
    }

    public ImportException(String code, String detail) {
        super(code);
        this.code = code;
        this.detail = detail;
    }

    public String code() {
        return code;
    }

    /** For example the names of the missing columns. */
    public String detail() {
        return detail;
    }
}
