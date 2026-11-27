package com.opeshealth.care_plans.api;

import com.opeshealth.care_plans.application.CarePlanException;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** RFC 9457 mapping of the care_plans module (never leaks internals). */
@RestControllerAdvice(basePackageClasses = CarePlansController.class)
public class CarePlanProblemAdvice {
    @ExceptionHandler(CarePlanException.class)
    ProblemDetail problem(CarePlanException e) {
        HttpStatus s = switch (e.kind()) {
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case FORBIDDEN, FACILITY_FORBIDDEN -> HttpStatus.FORBIDDEN;
            case INVALID -> HttpStatus.BAD_REQUEST;
            case IDEMPOTENCY_CONFLICT, VERSION_CONFLICT, STATE_CONFLICT, NOT_CONFIGURED -> HttpStatus.CONFLICT;
        };
        ProblemDetail p = ProblemDetail.forStatusAndDetail(s, e.getMessage());
        p.setType(URI.create("https://opeshealth.example/problems/" + e.kind().name().toLowerCase().replace('_', '-')));
        p.setTitle(e.kind().name());
        return p;
    }
}
