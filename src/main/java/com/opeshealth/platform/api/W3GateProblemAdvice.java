package com.opeshealth.platform.api;

import com.opeshealth.platform.application.W3GateService.GateException;
import com.opeshealth.platform.application.W3FeatureNotEnabledException;
import java.net.URI;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** RFC 9457 mapping of the W3 record gates. A gate that is OFF is a problem (code FEATURE_NOT_ENABLED), never a silent default value; applies to every module. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class W3GateProblemAdvice {

    @ExceptionHandler(W3FeatureNotEnabledException.class)
    ProblemDetail notEnabled(W3FeatureNotEnabledException e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, e.getMessage());
        p.setType(URI.create("https://opeshealth.example/problems/feature-not-enabled"));
        p.setTitle("FEATURE_NOT_ENABLED");
        p.setProperty("code", "FEATURE_NOT_ENABLED");
        p.setProperty("gate", e.gate().key());
        return p;
    }

    @ExceptionHandler(GateException.class)
    ProblemDetail gate(GateException e) {
        HttpStatus s = switch (e.kind()) {
            case FORBIDDEN -> HttpStatus.FORBIDDEN;
            case INVALID -> HttpStatus.BAD_REQUEST;
            case VERSION_CONFLICT -> HttpStatus.PRECONDITION_FAILED;
            case IDEMPOTENCY_CONFLICT -> HttpStatus.CONFLICT;
        };
        ProblemDetail p = ProblemDetail.forStatusAndDetail(s, e.getMessage());
        p.setType(URI.create("https://opeshealth.example/problems/" + e.kind().name().toLowerCase().replace('_', '-')));
        p.setTitle(e.kind().name());
        return p;
    }
}
