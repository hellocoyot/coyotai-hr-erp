package ai.coyot.hr.attendance.api;

import ai.coyot.hr.attendance.application.AttendanceException;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Turns a correctable attendance problem into an RFC 9457 answer with a code the screen translates. */
@RestControllerAdvice(basePackages = "ai.coyot.hr.attendance.api")
class AttendanceExceptionHandler {

    private static final Set<String> CONFLICTS = Set.of("record.changed");

    @ExceptionHandler
    ProblemDetail handle(AttendanceException error) {
        var problem = ProblemDetail.forStatus(CONFLICTS.contains(error.code()) ? HttpStatus.CONFLICT
                : "lock.admin-only".equals(error.code()) ? HttpStatus.FORBIDDEN : HttpStatus.BAD_REQUEST);
        problem.setProperty("code", error.code());
        if (!error.items().isEmpty()) {
            problem.setProperty("items", error.items());
        }
        return problem;
    }
}
