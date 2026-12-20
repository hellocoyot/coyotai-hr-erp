package ai.coyot.hr.attendance.application;

/** A request the user can correct. The code is translated by the screen. */
public class AttendanceException extends RuntimeException {

    private final String code;

    public AttendanceException(String code) {
        super(code);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
