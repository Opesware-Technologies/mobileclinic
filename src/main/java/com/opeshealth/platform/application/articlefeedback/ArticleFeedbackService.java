package com.opeshealth.platform.application.articlefeedback;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.articlefeedback.ArticleFeedbackException.Kind;
import com.opeshealth.platform.application.articlefeedback.ArticleFeedbackRepository.Comment;
import com.opeshealth.platform.application.articlefeedback.ArticleFeedbackRepository.Counts;
import com.opeshealth.platform.application.ratelimit.RateLimitedException;
import com.opeshealth.platform.application.ratelimit.RateLimiter;
import com.opeshealth.platform.domain.TenantContext;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Public reader feedback on the static articles (https://medicabria.com/news/&lt;slug&gt;): star ratings and moderated comments, plus the operator
 * moderation queue. The public side is the only unauthenticated WRITE of the platform, so every input is treated as hostile:
 * <ul>
 *   <li>slug {@code ^[a-z0-9-]{3,80}$} (unknown slugs are allowed: the articles are static files); every field validated, plain text only, no more than
 *       {@value #MAX_LINKS} links in a body, no link in a name, no control characters; the {@code website} honeypot must be empty (a filled one is
 *       answered exactly like a success and stored nowhere);</li>
 *   <li>a reader is a salted SHA-256 (HMAC-SHA256 keyed by {@code opes.article-feedback.hash-salt}) of client address + user agent + slug; the raw
 *       address is never stored; one rating per reader per article (a re-rating replaces it);</li>
 *   <li>rate limits per reader hash, per client address (keyed by its salted hash, in memory only) and global, with the shared {@link RateLimiter}
 *       (429 + Retry-After through {@link RateLimitedException});</li>
 *   <li>comments start PENDING and are public only once an operator (saas_admin / platform_admin) approves them; every decision is audited.</li>
 * </ul>
 */
public class ArticleFeedbackService {
    public static final Set<String> MODERATOR_ROLES = Set.of("saas_admin", "platform_admin");
    public static final Pattern SLUG = Pattern.compile("^[a-z0-9-]{3,80}$");
    public static final int MAX_PAGE_SIZE = 50;
    public static final int MAX_PAGE = 200;
    public static final int MAX_LINKS = 2;
    public static final String PENDING = "PENDING", APPROVED = "APPROVED", REJECTED = "REJECTED";
    private static final Set<String> STATUSES = Set.of(PENDING, APPROVED, REJECTED);
    private static final Pattern LINK = Pattern.compile("(?i)(https?://|ftp://|www\\.)");
    private static final Pattern EMAIL = Pattern.compile("^[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]{1,64}@[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)+$");
    private static final Pattern ID = Pattern.compile("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$");

    /** Per-hour limits (reads: per minute). Every value must be positive. */
    public record Limits(int commentsPerReader, int commentsPerAddress, int commentsGlobal, int ratingsPerReader, int ratingsPerAddress, int ratingsGlobal, int readsPerAddressPerMinute) {
        public static Limits defaults() { return new Limits(5, 10, 300, 20, 60, 3000, 120); }
    }

    /** Who is asking, as the controller saw it. Never stored: only its salted hash is. */
    public record Reader(String address, String userAgent) {}

    public record CommentInput(String name, String email, String body, String website) {}
    public record Rating(BigDecimal average, long count, Map<String, Long> distribution) {}
    public record PublicComment(String id, String name, String body, Instant createdAt) {}
    public record Feedback(Rating rating, List<PublicComment> comments, int page, int size, boolean hasMore) {}
    public record ModerationItem(String id, String slug, String name, String body, String status, Instant createdAt, String decidedBy, Instant decidedAt, long version) {}
    public record ModerationPage(List<ModerationItem> items, String nextCursor) {}

    private final ArticleFeedbackRepository repo;
    private final TenantScopedTransactions tx;
    private final AuditRecorder audit;
    private final Clock clock;
    private final byte[] salt;
    private final RateLimiter commentsPerReader, commentsPerAddress, commentsGlobal, ratingsPerReader, ratingsPerAddress, ratingsGlobal, reads;

    public ArticleFeedbackService(ArticleFeedbackRepository repo, TenantScopedTransactions tx, AuditRecorder audit, Clock clock, String salt, Limits limits) {
        this.repo = Objects.requireNonNull(repo);
        this.tx = Objects.requireNonNull(tx);
        this.audit = Objects.requireNonNull(audit);
        this.clock = Objects.requireNonNull(clock);
        if (salt == null || salt.length() < 16) throw new IllegalArgumentException("opes.article-feedback.hash-salt must be at least 16 characters");
        this.salt = salt.getBytes(StandardCharsets.UTF_8);
        Limits l = Objects.requireNonNull(limits);
        this.commentsPerReader = limiter("article-comment-reader", l.commentsPerReader(), 3600);
        this.commentsPerAddress = limiter("article-comment-address", l.commentsPerAddress(), 3600);
        this.commentsGlobal = limiter("article-comment-global", l.commentsGlobal(), 3600);
        this.ratingsPerReader = limiter("article-rating-reader", l.ratingsPerReader(), 3600);
        this.ratingsPerAddress = limiter("article-rating-address", l.ratingsPerAddress(), 3600);
        this.ratingsGlobal = limiter("article-rating-global", l.ratingsGlobal(), 3600);
        this.reads = limiter("article-feedback-read", l.readsPerAddressPerMinute(), 60);
    }

    private RateLimiter limiter(String name, int capacity, long window) { return new RateLimiter(name, RateLimiter.Config.of(Math.max(1, capacity), window), clock); }

    // ------------------------------------------------------------------------------------------------------------------------------- public

    public Feedback feedback(String slug, Integer page, Integer size, Reader reader) {
        String s = slug(slug);
        int p = page == null ? 0 : page;
        int n = size == null ? 20 : size;
        if (p < 0 || p > MAX_PAGE) throw new ArticleFeedbackException(Kind.INVALID, "page must be between 0 and " + MAX_PAGE);
        if (n < 1 || n > MAX_PAGE_SIZE) throw new ArticleFeedbackException(Kind.INVALID, "size must be between 1 and " + MAX_PAGE_SIZE);
        reads.acquireOrThrow(addressKey(reader));
        var page0 = repo.publicPage(s, p * n, n + 1);
        boolean more = page0.approved().size() > n;
        List<PublicComment> comments = page0.approved().stream().limit(n).map(c -> new PublicComment(c.id(), c.name(), c.body(), c.createdAt())).toList();
        return new Feedback(rating(page0.counts()), comments, p, n, more);
    }

    /** One rating per reader per article; a second rating replaces the first. Answers the article's rating after the change. */
    public Rating rate(String slug, Integer stars, Reader reader) {
        String s = slug(slug);
        if (stars == null || stars < 1 || stars > 5) throw new ArticleFeedbackException(Kind.INVALID, "stars must be an integer from 1 to 5");
        String hash = readerHash(s, reader);
        ratingsPerAddress.acquireOrThrow(addressKey(reader));
        ratingsPerReader.acquireOrThrow(hash);
        ratingsGlobal.acquireOrThrow("global");
        return rating(repo.rate(s, hash, stars, now()));
    }

    /** Stores a PENDING comment (public only after approval). A filled honeypot is answered like a success and stores nothing. */
    public void comment(String slug, CommentInput in, Reader reader) {
        String s = slug(slug);
        if (in == null) throw new ArticleFeedbackException(Kind.INVALID, "request body is required");
        if (in.website() != null && !in.website().isEmpty()) return;   // honeypot: bots fill every field; same 202, nothing stored, no limiter token spent
        String name = name(in.name());
        String email = email(in.email());
        String body = body(in.body());
        String hash = readerHash(s, reader);
        commentsPerAddress.acquireOrThrow(addressKey(reader));
        commentsPerReader.acquireOrThrow(hash);
        commentsGlobal.acquireOrThrow("global");
        repo.submit(UUID.randomUUID().toString(), s, name, email, body, hash, now());
    }

    // ------------------------------------------------------------------------------------------------------------------------------- operator

    public void requireModerator(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(MODERATOR_ROLES::contains)) throw new ArticleFeedbackException(Kind.FORBIDDEN, "role not permitted");
    }

    public ModerationPage list(TenantContext ctx, String status, String slug, String cursor, int limit) {
        requireModerator(ctx);
        String st = status == null || status.isBlank() ? PENDING : status.strip().toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(st)) throw new ArticleFeedbackException(Kind.INVALID, "status must be PENDING, APPROVED or REJECTED");
        String sl = slug == null || slug.isBlank() ? null : slug(slug);
        int offset = 0;
        if (cursor != null && !cursor.isBlank()) {
            try { offset = Integer.parseInt(cursor); } catch (NumberFormatException e) { throw new ArticleFeedbackException(Kind.INVALID, "invalid cursor"); }
            if (offset < 0 || offset > 100_000) throw new ArticleFeedbackException(Kind.INVALID, "invalid cursor");
        }
        int n = Math.max(1, Math.min(limit, 200));
        final int from = offset;
        List<Comment> rows = tx.execute(ctx, () -> { repo.bindPlatformActor(ctx.actorId()); return repo.list(st, sl, from, n + 1); });
        String next = rows.size() > n ? Integer.toString(from + n) : null;
        return new ModerationPage(rows.stream().limit(n).map(ArticleFeedbackService::item).toList(), next);
    }

    public ModerationItem approve(TenantContext ctx, String id) { return decide(ctx, id, APPROVED, "APPROVE_ARTICLE_COMMENT"); }

    /** Also takes down an already approved comment. */
    public ModerationItem reject(TenantContext ctx, String id) { return decide(ctx, id, REJECTED, "REJECT_ARTICLE_COMMENT"); }

    private ModerationItem decide(TenantContext ctx, String id, String to, String action) {
        requireModerator(ctx);
        if (id == null || !ID.matcher(id).matches()) throw new ArticleFeedbackException(Kind.NOT_FOUND, "comment not found");
        return tx.execute(ctx, () -> {
            repo.bindPlatformActor(ctx.actorId());
            Comment c = repo.lock(id).orElseThrow(() -> new ArticleFeedbackException(Kind.NOT_FOUND, "comment not found"));
            if (c.status().equals(to)) throw new ArticleFeedbackException(Kind.CONFLICT, "comment is already " + to);
            Instant at = now();
            if (!repo.decide(id, to, ctx.actorId(), at, c.version())) throw new ArticleFeedbackException(Kind.CONFLICT, "comment changed concurrently; reload and retry");
            audit.record(ctx, null, action, id, "Article comment " + to.toLowerCase(Locale.ROOT) + " on /news/" + c.slug() + " (was " + c.status().toLowerCase(Locale.ROOT) + ")");
            return new ModerationItem(c.id(), c.slug(), c.name(), c.body(), to, c.createdAt(), ctx.actorId(), at, c.version() + 1);
        });
    }

    private static ModerationItem item(Comment c) {
        return new ModerationItem(c.id(), c.slug(), c.name(), c.body(), c.status(), c.createdAt(), c.decidedBy(), c.decidedAt(), c.version());
    }

    // ------------------------------------------------------------------------------------------------------------------------------- validation

    static String slug(String s) {
        if (s == null || !SLUG.matcher(s).matches()) throw new ArticleFeedbackException(Kind.INVALID, "slug must match ^[a-z0-9-]{3,80}$");
        return s;
    }

    static String name(String raw) {
        if (raw == null) throw new ArticleFeedbackException(Kind.INVALID, "name is required");
        String n = raw.strip();
        int len = n.codePointCount(0, n.length());
        if (len < 1 || len > 80) throw new ArticleFeedbackException(Kind.INVALID, "name must be 1 to 80 characters");
        if (n.codePoints().anyMatch(ArticleFeedbackService::forbiddenInName)) throw new ArticleFeedbackException(Kind.INVALID, "name contains characters that are not allowed");
        if (LINK.matcher(n).find()) throw new ArticleFeedbackException(Kind.INVALID, "name must not contain a link");
        return n;
    }

    static String email(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String e = raw.strip();
        if (e.length() > 254 || !EMAIL.matcher(e).matches()) throw new ArticleFeedbackException(Kind.INVALID, "email is not a valid address");
        return e;
    }

    static String body(String raw) {
        if (raw == null) throw new ArticleFeedbackException(Kind.INVALID, "body is required");
        String b = raw.replace("\r\n", "\n").replace('\r', '\n').strip();
        int len = b.codePointCount(0, b.length());
        if (len < 2 || len > 2000) throw new ArticleFeedbackException(Kind.INVALID, "body must be 2 to 2000 characters");
        if (b.codePoints().anyMatch(ArticleFeedbackService::forbiddenInBody)) throw new ArticleFeedbackException(Kind.INVALID, "body contains characters that are not allowed");
        Matcher m = LINK.matcher(b);
        int links = 0;
        while (m.find()) links++;
        if (links > MAX_LINKS) throw new ArticleFeedbackException(Kind.INVALID, "body must not contain more than " + MAX_LINKS + " links");
        return b;
    }

    /** Control, format (bidi overrides, zero-width), private-use and unassigned code points. */
    private static boolean forbiddenInBody(int cp) {
        if (cp == '\n' || cp == '\t') return false;
        int t = Character.getType(cp);
        return t == Character.CONTROL || t == Character.FORMAT || t == Character.PRIVATE_USE || t == Character.SURROGATE || t == Character.UNASSIGNED
                || t == Character.LINE_SEPARATOR || t == Character.PARAGRAPH_SEPARATOR;
    }

    private static boolean forbiddenInName(int cp) { return cp == '\n' || cp == '\t' || forbiddenInBody(cp); }

    // ------------------------------------------------------------------------------------------------------------------------------- helpers

    static Rating rating(Counts c) {
        long total = c.total();
        BigDecimal avg = total == 0 ? BigDecimal.ZERO.setScale(2) : BigDecimal.valueOf(c.sum()).divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
        Map<String, Long> d = new LinkedHashMap<>();
        for (int i = 0; i < 5; i++) d.put(Integer.toString(i + 1), c.byStars()[i]);
        return new Rating(avg, total, d);
    }

    /** Salted SHA-256 (HMAC-SHA256 keyed by the salt) of client address + user agent + slug; lower-case hex, 64 characters. */
    String readerHash(String slug, Reader r) {
        return hmac("reader\u0000" + address(r) + "\u0000" + userAgent(r) + "\u0000" + slug);
    }

    /** Limiter key for one client address across articles (in memory only, never stored). */
    String addressKey(Reader r) { return hmac("address\u0000" + address(r)); }

    private static String address(Reader r) { return r == null || r.address() == null ? "" : r.address(); }

    private static String userAgent(Reader r) {
        String ua = r == null || r.userAgent() == null ? "" : r.userAgent();
        return ua.length() > 512 ? ua.substring(0, 512) : ua;
    }

    private String hmac(String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(salt, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 unavailable", e);
        }
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
}
