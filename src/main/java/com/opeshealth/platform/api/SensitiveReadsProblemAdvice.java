package com.opeshealth.platform.api;

import com.opeshealth.platform.application.SensitiveReadAudit.AuditException;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = SensitiveReadsController.class)
public class SensitiveReadsProblemAdvice {
    @ExceptionHandler(AuditException.class)
    ProblemDetail audit(AuditException e) {
        HttpStatus s = switch (e.kind()) { case FORBIDDEN -> HttpStatus.FORBIDDEN; case INVALID -> HttpStatus.BAD_REQUEST; case IDEMPOTENCY_CONFLICT -> HttpStatus.CONFLICT; };
        ProblemDetail p = ProblemDetail.forStatusAndDetail(s, e.getMessage());
        p.setType(URI.create("https://opeshealth.example/problems/" + e.kind().name().toLowerCase().replace('_', '-')));
        p.setTitle(e.kind().name());
        return p;
    }
}
