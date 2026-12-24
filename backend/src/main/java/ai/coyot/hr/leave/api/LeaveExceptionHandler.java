package ai.coyot.hr.leave.api;

import ai.coyot.hr.leave.application.LeaveException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Turns a correctable leave problem into an RFC 9457 answer with a code the screen translates. */
@RestControllerAdvice(basePackages = "ai.coyot.hr.leave.api")
class LeaveExceptionHandler {

    @ExceptionHandler
    ProblemDetail handle(LeaveException error) {
        var problem = ProblemDetail.forStatus("record.changed".equals(error.code()) ? HttpStatus.CONFLICT
                : HttpStatus.BAD_REQUEST);
        problem.setProperty("code", error.code());
        if (!error.items().isEmpty()) {
            problem.setProperty("items", error.items());
        }
        return problem;
    }
}
