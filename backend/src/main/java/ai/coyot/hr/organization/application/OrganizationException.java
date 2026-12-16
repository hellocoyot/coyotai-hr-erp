package ai.coyot.hr.organization.application;

/** A request the user can correct. The code is translated by the screen. */
public class OrganizationException extends RuntimeException {

    private final String code;

    public OrganizationException(String code) {
        super(code);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
