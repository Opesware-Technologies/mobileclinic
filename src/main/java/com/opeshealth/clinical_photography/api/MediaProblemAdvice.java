package com.opeshealth.clinical_photography.api;

import com.opeshealth.clinical_photography.application.MediaExceptions;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** RFC 9457 mapping for module 100: 403 role, 409 state or failed integrity check, 503 no storage configured. Never leaks internals. */
@RestControllerAdvice(basePackageClasses = ClinicalPhotographyController.class)
public class MediaProblemAdvice {
    private static ProblemDetail p(HttpStatus s, String title, String detail, String slug) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(s, detail);
        p.setType(URI.create("https://opeshealth.example/problems/" + slug));
        p.setTitle(title);
        return p;
    }

    @ExceptionHandler(MediaExceptions.Forbidden.class) ProblemDetail forbidden(MediaExceptions.Forbidden e) { return p(HttpStatus.FORBIDDEN, "FORBIDDEN", e.getMessage(), "forbidden"); }

    @ExceptionHandler(MediaExceptions.State.class) ProblemDetail state(MediaExceptions.State e) { return p(HttpStatus.CONFLICT, "INVALID_STATE", e.getMessage(), "invalid-state"); }

    @ExceptionHandler(MediaExceptions.StorageUnavailable.class) ProblemDetail off(MediaExceptions.StorageUnavailable e) { return p(HttpStatus.SERVICE_UNAVAILABLE, "STORAGE_UNAVAILABLE", e.getMessage(), "storage-unavailable"); }
}
