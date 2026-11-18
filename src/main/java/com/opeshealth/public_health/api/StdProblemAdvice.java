package com.opeshealth.public_health.api;

import com.opeshealth.public_health.application.StdException;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** RFC 9457 mapping for the published-standard registers (never leaks SQL, stack traces or field values). */
@RestControllerAdvice(basePackageClasses = StdControllers.class)
public class StdProblemAdvice {
    @ExceptionHandler(StdException.class)
    ProblemDetail handle(StdException e) {
        HttpStatus s = switch (e.kind()) {
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case FORBIDDEN, FACILITY_FORBIDDEN -> HttpStatus.FORBIDDEN;
            case IDEMPOTENCY_CONFLICT, VERSION_CONFLICT -> HttpStatus.CONFLICT;
            case PRECONDITION_FAILED -> HttpStatus.PRECONDITION_FAILED;
            case INVALID -> HttpStatus.BAD_REQUEST;
            case NOT_CONFIGURED -> HttpStatus.UNPROCESSABLE_ENTITY;   // clinic reference data not imported: never defaulted
        };
        ProblemDetail p = ProblemDetail.forStatusAndDetail(s, e.getMessage());
        p.setType(URI.create("https://opeshealth.example/problems/" + e.kind().name().toLowerCase().replace('_', '-')));
        p.setTitle(e.kind().name());
        return p;
    }
}
