package com.company.hrerp.shared.exception;

import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.http.converter.HttpMessageNotReadableException;

@RestControllerAdvice
public class ApiErrors {
    @ExceptionHandler(ApiException.class)
    ProblemDetail application(ApiException e) { return problem(e.status(), e.code(), e.getMessage()); }

    @ExceptionHandler({MethodArgumentNotValidException.class, MethodArgumentTypeMismatchException.class,
            HttpMessageNotReadableException.class})
    ProblemDetail invalid(Exception e) {
        return problem(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Check the submitted fields and identifiers.");
    }

    @ExceptionHandler({DataIntegrityViolationException.class, ObjectOptimisticLockingFailureException.class})
    ProblemDetail conflict(Exception e) {
        return problem(HttpStatus.CONFLICT, "DATA_CONFLICT", "The record changed or conflicts with an existing record.");
    }
    @ExceptionHandler(org.springframework.dao.QueryTimeoutException.class)
    ProblemDetail timeout(Exception e) {
        return problem(HttpStatus.SERVICE_UNAVAILABLE,"QUERY_TIMEOUT","The operation took too long. Narrow the filters or try again.");
    }

    private ProblemDetail problem(HttpStatus status, String code, String detail) {
        var result = ProblemDetail.forStatusAndDetail(status, detail);
        result.setProperty("code", code);
        result.setProperty("correlationId", MDC.get("correlationId"));
        return result;
    }
}
