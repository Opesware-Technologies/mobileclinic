package com.opeshealth.governance.api;

import com.opeshealth.governance.application.GeneratedDocumentService;
import com.opeshealth.governance.application.GeneratedDocumentService.PublicVerification;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * PUBLIC (unauthenticated, SecurityConfig {@link #PATH}) verification of a printed document code, the target of the QR code on every printed document
 * (https://medicabria.com/verify/&lt;code&gt;). It answers status valid / void / unknown, the document type, issue date, issuing facility and organisation, and
 * whether the stored SHA-256 digest still matches the stored document. It never returns patient, clinician or content data. Unknown, malformed and
 * ambiguous codes all answer the same 200 "unknown" body. Rate limited per client address (default 30 lookups per minute, then 429 with Retry-After).
 */
@RestController
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PublicDocumentVerificationController {
    public static final String PATH = "/api/v1/public/documents/verify/{code}";

    public record Result(String status, String documentType, String issueDate, String issuingFacility, String organisation, Boolean digestMatch) {}

    private final GeneratedDocumentService service;
    private final VerifyRateLimiter limiter;
    private final int trustedProxyHops;

    public PublicDocumentVerificationController(GeneratedDocumentService service, org.springframework.beans.factory.ObjectProvider<Clock> clock,
            @Value("${opes.public-verify.max-per-minute:30}") int maxPerMinute, @Value("${opes.security.auth-rate-limit.trusted-proxy-hops:0}") int trustedProxyHops) {
        this.service = service;
        this.limiter = new VerifyRateLimiter(clock.getIfAvailable(Clock::systemUTC), maxPerMinute, Duration.ofMinutes(1), 10_000);
        this.trustedProxyHops = Math.max(0, trustedProxyHops);
    }

    @GetMapping(path = PATH, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> verify(@PathVariable String code, @RequestParam(required = false) String digest, HttpServletRequest req) {
        String key = "verify:" + clientAddress(req);
        long wait = limiter.acquire(key);
        if (wait > 0) {
            ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, "Too many verification requests. Try again later.");
            p.setTitle("Too Many Requests");
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After", Long.toString(wait)).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(p);
        }
        String d = digest != null && digest.matches("[0-9a-fA-F]{64}") ? digest : null;
        PublicVerification v = code != null && code.length() <= 40 ? service.verifyPublic(code, d) : PublicVerification.unknown();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new Result(v.status(), v.documentType(), v.issueDate(), v.issuingFacility(), v.organisation(), v.digestMatch()));
    }

    private String clientAddress(HttpServletRequest req) {
        String peer = req.getRemoteAddr() == null ? "unknown" : req.getRemoteAddr();
        if (trustedProxyHops == 0) return peer;
        String xff = req.getHeader("X-Forwarded-For");
        if (xff == null || xff.isBlank()) return peer;
        String[] parts = xff.split(",");
        String v = parts[Math.max(0, parts.length - trustedProxyHops)].trim();
        return v.isEmpty() || v.length() > 64 ? peer : v;
    }
}
