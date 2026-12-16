package ai.coyot.hr.identity.application;

/** A request the user can correct. The code is translated by the screen. */
public class AccountException extends RuntimeException {

    private final String code;

    public AccountException(String code) {
        super(code);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
