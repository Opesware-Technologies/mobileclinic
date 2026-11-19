package com.opeshealth.platform.api;

import com.opeshealth.platform.application.DocumentStoreException;
import com.opeshealth.platform.application.EntitlementExceededException;
import com.opeshealth.platform.application.TenantContextMissingException;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** RFC 9457 problem-details mapping. Never leaks SQL or stack traces. */
@RestControllerAdvice
public class ProblemAdvice {

    @ExceptionHandler(DocumentStoreException.class)
    ProblemDetail store(DocumentStoreException e) {
        HttpStatus s = switch (e.kind()) {
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case VERSION_CONFLICT -> HttpStatus.PRECONDITION_FAILED;
            case FACILITY_FORBIDDEN -> HttpStatus.FORBIDDEN;
            case IDEMPOTENCY_CONFLICT -> HttpStatus.CONFLICT;
            case INVALID -> HttpStatus.BAD_REQUEST;
        };
        ProblemDetail p = ProblemDetail.forStatusAndDetail(s, e.getMessage());
        p.setType(URI.create("https://opeshealth.example/problems/" + e.kind().name().toLowerCase().replace('_', '-')));
        p.setTitle(e.kind().name());
        return p;
    }

    /** D291: a unique-constraint violation that no service translated is a conflict, never a 500; the SQL text is not echoed. */
    @ExceptionHandler(org.springframework.dao.DuplicateKeyException.class)
    ProblemDetail duplicate(org.springframework.dao.DuplicateKeyException e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "a record with the same unique value already exists");
        p.setType(URI.create("https://opeshealth.example/problems/conflict"));
        p.setTitle("CONFLICT");
        return p;
    }

    @ExceptionHandler(RoleNotPermittedException.class)
    ProblemDetail role(RoleNotPermittedException e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "role not permitted");
        p.setType(URI.create("https://opeshealth.example/problems/forbidden"));
        p.setTitle("FORBIDDEN");
        return p;
    }

    @ExceptionHandler(TenantContextMissingException.class)
    ProblemDetail noTenant(TenantContextMissingException e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "no verified tenant context");
        p.setTitle("TENANT_CONTEXT_MISSING");
        return p;
    }

    /** Plan limit reached (beds, active staff users): 409 with machine-readable resource/limit/current. Only raised when the owner configured a limit. */
    @ExceptionHandler(EntitlementExceededException.class)
    ProblemDetail entitlement(EntitlementExceededException e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        p.setType(URI.create("https://opeshealth.example/problems/entitlement-limit-exceeded"));
        p.setTitle("ENTITLEMENT_LIMIT_EXCEEDED");
        p.setProperty("resource", e.resource());
        p.setProperty("limit", e.limit());
        p.setProperty("current", e.current());
        return p;
    }

    /** Shared rate-limit component (S-07/S-08): 429 with Retry-After; the body never says which key or limit fired. */
    @ExceptionHandler(com.opeshealth.platform.application.ratelimit.RateLimitedException.class)
    org.springframework.http.ResponseEntity<ProblemDetail> rateLimited(com.opeshealth.platform.application.ratelimit.RateLimitedException e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, "Too many requests. Try again later.");
        p.setType(URI.create("https://opeshealth.example/problems/rate-limited"));
        p.setTitle("Too Many Requests");
        return org.springframework.http.ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After", Long.toString(e.retryAfterSeconds())).body(p);
    }
}
