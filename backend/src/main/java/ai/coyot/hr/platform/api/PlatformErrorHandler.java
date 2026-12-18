package ai.coyot.hr.platform.api;

import ai.coyot.hr.platform.application.PlatformException;
import ai.coyot.hr.tenancy.application.CompanyException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Turns correctable platform mistakes into an error code the screen translates. */
@RestControllerAdvice
class PlatformErrorHandler {

    private static final List<String> CONFLICT = List.of("name.taken", "record.changed", "company.closed",
            "plan.off", "support.longest");
    private static final List<String> FORBIDDEN = List.of("support.off");
    private static final List<String> MISSING = List.of("company.missing", "plan.missing", "support.none", "job.missing");

    @ExceptionHandler
    ProblemDetail platform(PlatformException error) {
        return problem(error.code());
    }

    @ExceptionHandler
    ProblemDetail job(ai.coyot.hr.jobs.JobException error) {
        return problem(error.code());
    }

    @ExceptionHandler
    ProblemDetail company(CompanyException error) {
        return problem(error.code());
    }

    private static ProblemDetail problem(String code) {
        var status = CONFLICT.contains(code) ? HttpStatus.CONFLICT
                : FORBIDDEN.contains(code) ? HttpStatus.FORBIDDEN
                : MISSING.contains(code) ? HttpStatus.NOT_FOUND : HttpStatus.BAD_REQUEST;
        var problem = ProblemDetail.forStatus(status);
        problem.setProperty("code", code);
        return problem;
    }
}
