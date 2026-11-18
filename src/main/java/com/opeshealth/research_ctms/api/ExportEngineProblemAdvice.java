package com.opeshealth.research_ctms.api;

import com.opeshealth.research_ctms.application.ExportEngineException;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** RFC 9457 mapping of the export job engine's errors, with the stable machine {@code code} as an extension member. Never leaks SQL, stack traces or data. */
@RestControllerAdvice(assignableTypes = CategoryExportJobsController.class)
public class ExportEngineProblemAdvice {
    @ExceptionHandler(ExportEngineException.class)
    ProblemDetail handle(ExportEngineException e) {
        HttpStatus s = switch (e.kind()) {
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case FORBIDDEN -> HttpStatus.FORBIDDEN;
            case INVALID -> HttpStatus.BAD_REQUEST;
            case CONFLICT -> HttpStatus.CONFLICT;
            case PRECONDITION_FAILED -> HttpStatus.PRECONDITION_FAILED;
            case GONE -> HttpStatus.GONE;
        };
        ProblemDetail p = ProblemDetail.forStatusAndDetail(s, e.getMessage());
        p.setType(URI.create("https://opeshealth.example/problems/" + e.code().toLowerCase().replace('_', '-')));
        p.setTitle(e.code());
        p.setProperty("code", e.code());
        return p;
    }
}
