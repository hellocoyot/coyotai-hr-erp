package ai.coyot.hr.files.api;

import ai.coyot.hr.files.FileException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/** Turns a refused file into a problem response with a code the screens translate. */
@RestControllerAdvice
class FileErrorHandler {

    @ExceptionHandler
    ProblemDetail handle(FileException error) {
        var status = error.code().equals("file.too-large") ? HttpStatus.CONTENT_TOO_LARGE : HttpStatus.BAD_REQUEST;
        var problem = ProblemDetail.forStatus(status);
        problem.setProperty("code", error.code());
        return problem;
    }

    @ExceptionHandler
    ProblemDetail handle(MaxUploadSizeExceededException error) {
        var problem = ProblemDetail.forStatus(HttpStatus.CONTENT_TOO_LARGE);
        problem.setProperty("code", "file.too-large");
        return problem;
    }
}
