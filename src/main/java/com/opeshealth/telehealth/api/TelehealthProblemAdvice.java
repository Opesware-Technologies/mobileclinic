package com.opeshealth.telehealth.api;

import com.opeshealth.telehealth.application.TelehealthExceptions;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** RFC 9457 mapping for module 47: 403 for a forbidden role or a bad join token, 409 for a session in the wrong state. Never leaks internals. */
@RestControllerAdvice(basePackageClasses = TelehealthController.class)
public class TelehealthProblemAdvice {
    @ExceptionHandler(TelehealthExceptions.Forbidden.class)
    ProblemDetail forbidden(TelehealthExceptions.Forbidden e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, e.getMessage());
        p.setType(URI.create("https://opeshealth.example/problems/forbidden"));
        p.setTitle("FORBIDDEN");
        return p;
    }

    @ExceptionHandler(TelehealthExceptions.State.class)
    ProblemDetail state(TelehealthExceptions.State e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        p.setType(URI.create("https://opeshealth.example/problems/invalid-state"));
        p.setTitle("INVALID_STATE");
        return p;
    }
}
