package ai.coyot.hr.employee.application;

import org.springframework.security.access.AccessDeniedException;

/**
 * Someone tried to use an HR permission on their own record. On their own record everyone except a Company admin
 * acts as an ordinary employee, so the change must be made by someone else. The code is translated by the screen.
 */
public class OwnRecordException extends AccessDeniedException {

    public static final String CODE = "own.record";

    public OwnRecordException() {
        super("You cannot use an HR permission on your own record");
    }
}
