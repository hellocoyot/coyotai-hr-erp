package ai.coyot.hr.access.application;

/** A request the user can correct. The code is translated by the screen. */
public class AccessException extends RuntimeException {

    private final String code;

    public AccessException(String code) {
        super(code);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
