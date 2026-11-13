package com.opeshealth.patient_access.api;

import com.opeshealth.patient_access.application.PatientAccessException;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** RFC 9457 mapping for this module's errors (never leaks SQL or stack traces). */
@RestControllerAdvice(basePackageClasses = PatientAccessApi.class)
public class PatientAccessProblemAdvice {

    @ExceptionHandler(PatientAccessException.class)
    ProblemDetail handle(PatientAccessException e) {
        HttpStatus s = switch (e.kind()) {
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case VERSION_CONFLICT -> HttpStatus.PRECONDITION_FAILED;
            case FORBIDDEN, FACILITY_FORBIDDEN -> HttpStatus.FORBIDDEN;
            case IDEMPOTENCY_CONFLICT -> HttpStatus.CONFLICT;
            case INVALID -> HttpStatus.BAD_REQUEST;
        };
        ProblemDetail p = ProblemDetail.forStatusAndDetail(s, e.getMessage());
        p.setType(URI.create("https://opeshealth.example/problems/" + e.kind().name().toLowerCase().replace('_', '-')));
        p.setTitle(e.kind().name());
        return p;
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail badArgument(IllegalArgumentException e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "invalid request value");
        p.setTitle("INVALID");
        return p;
    }
}
