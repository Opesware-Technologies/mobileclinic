package com.opeshealth.platform.api;

import com.opeshealth.platform.application.access.ClinicalAccessDeniedException;
import java.net.URI;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** RFC 9457 mapping of the clinical access policy (break-glass): 403 in every module. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ClinicalAccessProblemAdvice {
    @ExceptionHandler(ClinicalAccessDeniedException.class)
    ProblemDetail denied(ClinicalAccessDeniedException e) {
        boolean bg = e.getMessage() != null && e.getMessage().contains("break-glass");
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, e.getMessage());
        p.setType(URI.create("https://opeshealth.example/problems/" + (bg ? "break-glass-required" : "forbidden")));
        p.setTitle(bg ? "BREAK_GLASS_REQUIRED" : "FORBIDDEN");
        if (bg) p.setProperty("code", "BREAK_GLASS_REQUIRED");
        return p;
    }
}
