package ai.coyot.hr.attendance.application;

import java.util.List;

/** A request the user can correct. The code is translated by the screen; items name what is in the way. */
public class AttendanceException extends RuntimeException {

    private final String code;
    private final transient List<String> items;

    public AttendanceException(String code) {
        this(code, List.of());
    }

    public AttendanceException(String code, List<String> items) {
        super(code);
        this.code = code;
        this.items = items;
    }

    public String code() {
        return code;
    }

    public List<String> items() {
        return items;
    }
}
