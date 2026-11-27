package com.opeshealth.platform.api;

import com.opeshealth.platform.application.websiteintake.WebsiteIntakeException;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** RFC 9457 mapping for the website-intake endpoints only (public and operator). Rate limits are answered by ProblemAdvice (429 + Retry-After). */
@RestControllerAdvice(assignableTypes = {PublicWebsiteIntakeController.class, PlatformWebsiteInquiriesController.class})
public class WebsiteIntakeProblemAdvice {
    @ExceptionHandler(WebsiteIntakeException.class)
    ProblemDetail handle(WebsiteIntakeException e) {
        HttpStatus s = switch (e.kind()) {
            case INVALID -> HttpStatus.BAD_REQUEST;
            case FORBIDDEN -> HttpStatus.FORBIDDEN;
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case CONFLICT -> HttpStatus.CONFLICT;
        };
        ProblemDetail p = ProblemDetail.forStatusAndDetail(s, e.getMessage());
        p.setType(URI.create("https://opeshealth.example/problems/" + e.kind().name().toLowerCase().replace('_', '-')));
        p.setTitle(e.kind().name());
        return p;
    }
}
