package com.opeshealth.specialties.api;

import com.opeshealth.specialties.application.SpecialtiesException;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** RFC 9457 mapping for this module's errors (never leaks SQL or stack traces). */
@RestControllerAdvice(basePackageClasses = SpecialtiesApi.class)
public class SpecialtiesProblemAdvice {

    @ExceptionHandler(SpecialtiesException.class)
    ProblemDetail handle(SpecialtiesException e) {
        HttpStatus s = switch (e.kind()) {
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case FORBIDDEN, FACILITY_FORBIDDEN -> HttpStatus.FORBIDDEN;
            case IDEMPOTENCY_CONFLICT -> HttpStatus.CONFLICT;
            case INVALID -> HttpStatus.BAD_REQUEST;
            case PRECONDITION_FAILED -> HttpStatus.PRECONDITION_FAILED;
            case NOT_CONFIGURED -> HttpStatus.UNPROCESSABLE_ENTITY;   // clinic reference data not imported: never defaulted
        };
        ProblemDetail p = ProblemDetail.forStatusAndDetail(s, e.getMessage());
        p.setType(URI.create("https://opeshealth.example/problems/" + e.kind().name().toLowerCase().replace('_', '-')));
        p.setTitle(e.kind().name());
        return p;
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail invalid(IllegalArgumentException e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "invalid request value");
        p.setTitle("INVALID");
        return p;
    }
}
