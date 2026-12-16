package ai.coyot.hr.identity.api;

import ai.coyot.hr.identity.application.AccountException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class AccountErrorHandler {

    @ExceptionHandler
    ProblemDetail handle(AccountException error) {
        var status = error.code().equals("user.exists") ? HttpStatus.CONFLICT : HttpStatus.BAD_REQUEST;
        var problem = ProblemDetail.forStatus(status);
        problem.setProperty("code", error.code());
        return problem;
    }
}
