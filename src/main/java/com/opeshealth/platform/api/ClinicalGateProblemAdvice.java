package com.opeshealth.platform.api;

import com.opeshealth.platform.application.ClinicalGateService.GateException;
import com.opeshealth.platform.application.FeatureNotEnabledException;
import com.opeshealth.platform.application.RulePolicyException;
import java.net.URI;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** RFC 9457 mapping of the clinical gates. A gate that is OFF is a problem (code FEATURE_NOT_ENABLED), never a silent default value; applies to every module. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ClinicalGateProblemAdvice {

    @ExceptionHandler(FeatureNotEnabledException.class)
    ProblemDetail notEnabled(FeatureNotEnabledException e) {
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

    @ExceptionHandler(RulePolicyException.class)
    ProblemDetail rulePolicy(RulePolicyException e) {
        HttpStatus s = switch (e.kind()) {
            case FORBIDDEN -> HttpStatus.FORBIDDEN;
            case SEPARATION_OF_DUTIES -> HttpStatus.CONFLICT;
            case INVALID -> HttpStatus.BAD_REQUEST;
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case VERSION_CONFLICT -> HttpStatus.PRECONDITION_FAILED;
            case IDEMPOTENCY_CONFLICT -> HttpStatus.CONFLICT;
        };
        ProblemDetail p = ProblemDetail.forStatusAndDetail(s, e.getMessage());
        p.setType(URI.create("https://opeshealth.example/problems/" + e.kind().name().toLowerCase().replace('_', '-')));
        p.setTitle(e.kind().name());
        return p;
    }
}
