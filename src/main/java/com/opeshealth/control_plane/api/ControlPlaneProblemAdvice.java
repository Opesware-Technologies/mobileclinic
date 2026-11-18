package com.opeshealth.control_plane.api;

import com.opeshealth.control_plane.application.ControlPlaneException;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** RFC 9457 mapping for the control plane only (never leaks SQL or stack traces). */
@RestControllerAdvice(assignableTypes = {ControlPlaneController.class, TenantFlagAdminController.class, PlatformPricingController.class, PlatformApprovalController.class, SubscriptionPaymentController.class})
public class ControlPlaneProblemAdvice {
    @ExceptionHandler(ControlPlaneException.class)
    ProblemDetail handle(ControlPlaneException e) {
        HttpStatus s = switch (e.kind()) {
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case FORBIDDEN -> HttpStatus.FORBIDDEN;
            case CONFLICT, SEPARATION_OF_DUTIES -> HttpStatus.CONFLICT;
            case INVALID -> HttpStatus.BAD_REQUEST;
            case PRICE_BAND -> HttpStatus.UNPROCESSABLE_ENTITY;
            case NOT_CONFIGURED -> HttpStatus.UNPROCESSABLE_ENTITY;   // a required setting is missing; never defaulted (no 5xx, as specialties NOT_CONFIGURED)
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
