package com.opeshealth.workforce.api.achievements;

import com.opeshealth.platform.application.ratelimit.RateLimiter;
import com.opeshealth.workforce.application.achievements.AchievementRepository.PublicShare;
import com.opeshealth.workforce.application.achievements.AchievementService;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * PUBLIC (unauthenticated, SecurityConfig {@link #PATH}) verification of a staff achievement share card, the target of its QR code
 * (https://medicabria.com/verify/achievement/&lt;code&gt;). Answers status valid / revoked / unknown (revoked carries no fields) and ONLY the snapshot fields printed on the card:
 * display name, role and department labels, optional staff number and organisation name, the period, aggregate counts by metric key and the
 * thank-you message. No patient data, no record ids, no tenant or actor ids. Unknown, malformed and forged codes all answer the same 200 "unknown"
 * body. Rate limited per client address (default 30 lookups per minute, then 429 with Retry-After). Kept out of the OpenAPI spec like the document
 * verification route (no spec operation is public).
 */
@RestController
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PublicAchievementVerificationController {
    public static final String PATH = "/api/v1/public/achievements/verify/{code}";

    public record Count(String key, long count) {}
    public record Message(String en, String fr) {}
    public record Result(String status, String displayName, Boolean nameVerified, String roleLabel, String department, String staffNumber, String organisationName,
                         String period, String periodFrom, String periodTo, String zone, List<Count> metrics, Message message, String issuedAt) {
        static Result unknown() { return new Result("unknown", null, null, null, null, null, null, null, null, null, null, null, null, null); }
    }

    private final AchievementService service;
    private final RateLimiter limiter;
    private final int trustedProxyHops;

    public PublicAchievementVerificationController(AchievementService service, ObjectProvider<Clock> clock, @Value("${opes.public-verify.max-per-minute:30}") int maxPerMinute,
                                                   @Value("${opes.security.auth-rate-limit.trusted-proxy-hops:0}") int trustedProxyHops) {
        this.service = service;
        this.limiter = new RateLimiter("achievement-verify", RateLimiter.Config.of(Math.max(1, maxPerMinute), 60), clock.getIfAvailable(Clock::systemUTC));
        this.trustedProxyHops = Math.max(0, trustedProxyHops);
    }

    @GetMapping(path = PATH, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> verify(@PathVariable String code, HttpServletRequest req) {
        long wait = limiter.tryAcquire("achievement-verify:" + clientAddress(req));
        if (wait > 0) {
            ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, "Too many verification requests. Try again later.");
            p.setTitle("Too Many Requests");
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After", Long.toString(wait)).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(p);
        }
        Result r = service.verifyPublic(code).map(PublicAchievementVerificationController::result).orElseGet(Result::unknown);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(r);
    }

    /** A revoked card answers "revoked" and nothing else: its owner withdrew it. */
    static Result result(PublicShare s) {
        if (s.revoked()) return new Result("revoked", null, null, null, null, null, null, null, null, null, null, null, null, null);
        return new Result("valid", s.displayName(), s.nameVerified(), s.roleLabel(), s.department(), s.staffNumber(), s.organisationName(), s.period(),
                s.periodFrom().toString(), s.periodTo().toString(), s.zone(), s.metrics().stream().map(m -> new Count(m.key(), m.count())).toList(),
                new Message(s.messageEn(), s.messageFr()), s.createdAt().toString());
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
