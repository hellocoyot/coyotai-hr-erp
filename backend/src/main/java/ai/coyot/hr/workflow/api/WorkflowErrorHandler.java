package ai.coyot.hr.workflow.api;

import ai.coyot.hr.workflow.WorkflowException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class WorkflowErrorHandler {

    @ExceptionHandler
    ProblemDetail handle(WorkflowException error) {
        var status = switch (error.code()) {
            case "approval.missing", "standin.missing" -> HttpStatus.NOT_FOUND;
            case "approval.not-allowed" -> HttpStatus.FORBIDDEN;
            case "approval.closed" -> HttpStatus.CONFLICT;
            default -> HttpStatus.BAD_REQUEST;
        };
        var problem = ProblemDetail.forStatus(status);
        problem.setProperty("code", error.code());
        return problem;
    }
}
