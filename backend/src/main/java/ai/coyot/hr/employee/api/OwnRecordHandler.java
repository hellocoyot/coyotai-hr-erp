package ai.coyot.hr.employee.api;

import ai.coyot.hr.employee.application.OwnRecordException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** For every controller: an HR action on the person's own record is refused with a code the screen can explain. */
@RestControllerAdvice
class OwnRecordHandler {

    @ExceptionHandler
    ProblemDetail handle(OwnRecordException error) {
        var problem = ProblemDetail.forStatus(HttpStatus.FORBIDDEN);
        problem.setProperty("code", OwnRecordException.CODE);
        return problem;
    }
}
