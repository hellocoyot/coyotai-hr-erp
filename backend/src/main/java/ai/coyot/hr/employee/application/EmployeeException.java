package ai.coyot.hr.employee.application;

/** A request the user can correct. The code is translated by the screen. */
public class EmployeeException extends RuntimeException {

    private final String code;

    public EmployeeException(String code) {
        super(code);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
