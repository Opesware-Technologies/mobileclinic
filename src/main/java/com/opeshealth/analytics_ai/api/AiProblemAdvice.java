package com.opeshealth.analytics_ai.api;

import com.opeshealth.analytics_ai.application.AiAccessException;
import com.opeshealth.analytics_ai.application.AiNerScrubService.AiDisabledException;
import com.opeshealth.analytics_ai.application.AiNotConfiguredException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** RFC 9457 mapping for the AI endpoints (403 for a forbidden role or a tenant that has not enabled AI; never leaks internals). */
@RestControllerAdvice(basePackageClasses = AiNerScrubController.class)
public class AiProblemAdvice {
    @ExceptionHandler({AiAccessException.class, AiDisabledException.class})
    ProblemDetail forbidden(RuntimeException e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, e.getMessage());
        p.setTitle("FORBIDDEN");
        return p;
    }

    @ExceptionHandler(AiNotConfiguredException.class)
    ProblemDetail notConfigured(AiNotConfiguredException e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
        p.setTitle("AI_NOT_CONFIGURED");
        return p;
    }
}
