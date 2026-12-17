package ai.coyot.hr.tenancy.application;

/** A request about a company that can be corrected. The code is translated by the screen. */
public class CompanyException extends RuntimeException {

    private final String code;

    public CompanyException(String code) {
        super(code);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
