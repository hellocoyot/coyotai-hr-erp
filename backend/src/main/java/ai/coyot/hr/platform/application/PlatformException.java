package ai.coyot.hr.platform.application;

/** A platform request the admin can correct. The code is translated by the screen. */
public class PlatformException extends RuntimeException {

    private final String code;

    public PlatformException(String code) {
        super(code);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
