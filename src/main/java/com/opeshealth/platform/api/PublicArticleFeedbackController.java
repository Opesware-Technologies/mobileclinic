package com.opeshealth.platform.api;

import com.opeshealth.platform.application.articlefeedback.ArticleFeedbackException;
import com.opeshealth.platform.application.articlefeedback.ArticleFeedbackException.Kind;
import com.opeshealth.platform.application.articlefeedback.ArticleFeedbackService;
import com.opeshealth.platform.application.articlefeedback.ArticleFeedbackService.Reader;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * PUBLIC (unauthenticated; SecurityConfig pins exactly these three method + path pairs) reader feedback for the static articles at
 * https://medicabria.com/news/&lt;slug&gt;, called with fetch() from the same origin. No patient data, no tenant data: platform-global tables only.
 * <ul>
 *   <li>{@code GET  /api/v1/public/articles/{slug}/feedback?page&size}: rating summary + APPROVED comments, newest first (size max 50). Never an e-mail.</li>
 *   <li>{@code POST /api/v1/public/articles/{slug}/ratings} {@code {"stars":1..5}}: one rating per reader per article, a re-rating replaces it.</li>
 *   <li>{@code POST /api/v1/public/articles/{slug}/comments} {@code {"name","email"?,"body","website"}}: 202, PENDING until a platform operator approves it.</li>
 * </ul>
 * Rate limited (429 + Retry-After). Bodies over {@value #MAX_BODY} characters are refused before parsing. Kept out of the OpenAPI spec like the other
 * public routes (no spec operation is public); the contract is documented here and in the pull request.
 */
@RestController
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PublicArticleFeedbackController {
    public static final String BASE = "/api/v1/public/articles/{slug}";
    public static final String FEEDBACK = BASE + "/feedback";
    public static final String RATINGS = BASE + "/ratings";
    public static final String COMMENTS = BASE + "/comments";
    static final int MAX_BODY = 16_384;
    static final String AWAITING = "Thank you. Your comment is awaiting moderation.";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    public record RatingView(BigDecimal average, long count, Map<String, Long> distribution) {}
    public record CommentView(String id, String name, String body, String createdAt) {}
    public record FeedbackView(RatingView rating, List<CommentView> comments, int page, int size, boolean hasMore) {}
    public record RateResult(int stars, RatingView rating) {}
    public record Accepted(String status, String message) {}

    private final ArticleFeedbackService service;
    private final int trustedProxyHops;

    public PublicArticleFeedbackController(ArticleFeedbackService service, @Value("${opes.security.auth-rate-limit.trusted-proxy-hops:0}") int trustedProxyHops) {
        this.service = service;
        this.trustedProxyHops = Math.max(0, trustedProxyHops);
    }

    static RatingView view(ArticleFeedbackService.Rating r) { return new RatingView(r.average(), r.count(), r.distribution()); }

    @GetMapping(path = FEEDBACK, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<FeedbackView> feedback(@PathVariable String slug, @RequestParam(required = false) String page, @RequestParam(required = false) String size, HttpServletRequest req) {
        var f = service.feedback(slug, integer(page, "page"), integer(size, "size"), reader(req));
        var body = new FeedbackView(view(f.rating()), f.comments().stream().map(c -> new CommentView(c.id(), c.name(), c.body(), c.createdAt().toString())).toList(),
                f.page(), f.size(), f.hasMore());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }

    @PostMapping(path = RATINGS, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<RateResult> rate(@PathVariable String slug, @RequestBody(required = false) String raw, HttpServletRequest req) {
        JsonNode b = object(raw);
        JsonNode s = b.get("stars");
        if (s == null || !s.isIntegralNumber() || !s.canConvertToInt()) throw new ArticleFeedbackException(Kind.INVALID, "stars must be an integer from 1 to 5");
        int stars = s.intValue();
        var r = service.rate(slug, stars, reader(req));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new RateResult(stars, view(r)));
    }

    @PostMapping(path = COMMENTS, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Accepted> comment(@PathVariable String slug, @RequestBody(required = false) String raw, HttpServletRequest req) {
        JsonNode b = object(raw);
        service.comment(slug, new ArticleFeedbackService.CommentInput(text(b, "name"), text(b, "email"), text(b, "body"), text(b, "website")), reader(req));
        return ResponseEntity.status(HttpStatus.ACCEPTED).cacheControl(CacheControl.noStore()).body(new Accepted(ArticleFeedbackService.PENDING, AWAITING));
    }

    private static Integer integer(String v, String f) {
        if (v == null || v.isBlank()) return null;
        if (v.length() > 6) throw new ArticleFeedbackException(Kind.INVALID, f + " must be a small integer");
        try { return Integer.valueOf(v.strip()); } catch (NumberFormatException e) { throw new ArticleFeedbackException(Kind.INVALID, f + " must be an integer"); }
    }

    private static JsonNode object(String raw) {
        if (raw == null || raw.isBlank()) throw new ArticleFeedbackException(Kind.INVALID, "request body is required");
        if (raw.length() > MAX_BODY) throw new ArticleFeedbackException(Kind.INVALID, "request body is too large");
        JsonNode b;
        try { b = JSON.readTree(raw); } catch (RuntimeException e) { throw new ArticleFeedbackException(Kind.INVALID, "request body is not valid JSON"); }
        if (b == null || !b.isObject()) throw new ArticleFeedbackException(Kind.INVALID, "request body must be a JSON object");
        return b;
    }

    /** A string field, or null when absent / JSON null; any other JSON type is refused. */
    private static String text(JsonNode b, String f) {
        JsonNode n = b.get(f);
        if (n == null || n.isNull()) return null;
        if (!n.isString()) throw new ArticleFeedbackException(Kind.INVALID, f + " must be a string");
        return n.asString();
    }

    private Reader reader(HttpServletRequest req) { return new Reader(clientAddress(req), req.getHeader("User-Agent")); }

    /** Same rule as the other public routes: the peer address, or the X-Forwarded-For entry written by the configured number of trusted proxies. */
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
