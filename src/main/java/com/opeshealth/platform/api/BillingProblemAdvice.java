package com.opeshealth.platform.api;

import com.opeshealth.platform.application.BillingReadOnlyException;
import java.net.URI;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** RFC 9457 mapping of the read-only billing standing (code BILLING_READ_ONLY); applies to every module. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class BillingProblemAdvice {
    @ExceptionHandler(BillingReadOnlyException.class)
    ProblemDetail readOnly(BillingReadOnlyException e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, e.getMessage());
        p.setType(URI.create("https://opeshealth.example/problems/billing-read-only"));
        p.setTitle("BILLING_READ_ONLY");
        p.setProperty("code", "BILLING_READ_ONLY");
        return p;
    }
}
