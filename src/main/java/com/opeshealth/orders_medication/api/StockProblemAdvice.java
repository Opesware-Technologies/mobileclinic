package com.opeshealth.orders_medication.api;

import com.opeshealth.orders_medication.application.StockException;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** RFC 9457 mapping for the module's errors (never leaks SQL or stack traces). */
@RestControllerAdvice(basePackageClasses = StockController.class)
public class StockProblemAdvice {
    @ExceptionHandler(StockException.class)
    ProblemDetail handle(StockException e) {
        HttpStatus s = switch (e.kind()) {
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case FORBIDDEN, FACILITY_FORBIDDEN -> HttpStatus.FORBIDDEN;
            case IDEMPOTENCY_CONFLICT, LOT_BLOCKED, VERSION_CONFLICT -> HttpStatus.CONFLICT;
            case FEFO_OVERRIDE_REQUIRED -> HttpStatus.FORBIDDEN;
            case RESOLUTION_REFUSED -> HttpStatus.UNPROCESSABLE_CONTENT;
            case COUNT_REQUIRED -> HttpStatus.CONFLICT;
            case INVALID -> HttpStatus.BAD_REQUEST;
            case NOT_CONFIGURED -> HttpStatus.UNPROCESSABLE_ENTITY;      // clinic data not set (UNSET): never defaulted
            case PRECONDITION_FAILED -> HttpStatus.PRECONDITION_FAILED;
            case CONFLICT -> HttpStatus.CONFLICT;
            case OVERRIDE_REQUIRED, WRONG_PRODUCT -> HttpStatus.UNPROCESSABLE_CONTENT;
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
