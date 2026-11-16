package com.opeshealth.outpatient_clinical.api;

import com.opeshealth.outpatient_clinical.application.OutpatientException;
import com.opeshealth.outpatient_clinical.domain.ClinicalValidationException;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** RFC 9457 mapping for this module's errors (never leaks SQL or stack traces). */
@RestControllerAdvice(basePackageClasses = OutpatientApi.class)
public class OutpatientProblemAdvice {

    @ExceptionHandler(OutpatientException.class)
    ProblemDetail handle(OutpatientException e) {
        HttpStatus s = switch (e.kind()) {
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case FORBIDDEN, FACILITY_FORBIDDEN -> HttpStatus.FORBIDDEN;
            case IDEMPOTENCY_CONFLICT, CONFLICT -> HttpStatus.CONFLICT;
            case PRECONDITION_FAILED -> HttpStatus.PRECONDITION_FAILED;
            case INVALID -> HttpStatus.BAD_REQUEST;
        };
        ProblemDetail p = ProblemDetail.forStatusAndDetail(s, e.getMessage());
        p.setType(URI.create("https://opeshealth.example/problems/" + e.kind().name().toLowerCase().replace('_', '-')));
        p.setTitle(e.kind().name());
        return p;
    }

    @ExceptionHandler({ClinicalValidationException.class, IllegalArgumentException.class})
    ProblemDetail invalid(RuntimeException e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e instanceof ClinicalValidationException ? e.getMessage() : "invalid request value");
        p.setTitle("INVALID");
        return p;
    }
}
