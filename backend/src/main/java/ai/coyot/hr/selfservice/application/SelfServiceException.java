package ai.coyot.hr.selfservice.application;

/** A request the person can correct. The code is translated by the screen. */
public class SelfServiceException extends RuntimeException {

    private final String code;

    public SelfServiceException(String code) {
        super(code);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
