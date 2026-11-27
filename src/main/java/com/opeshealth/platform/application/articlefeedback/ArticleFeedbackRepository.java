package com.opeshealth.platform.application.articlefeedback;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * platform.article_comment / platform.article_rating (V60720). The PUBLIC methods each run in their own transaction with the public scope bound
 * (app.article_feedback = 'public'); the OPERATOR methods join the caller's transaction, after {@link #bindPlatformActor}. The comment e-mail is
 * write-only: no method returns it (the application role has no SELECT on that column).
 */
public interface ArticleFeedbackRepository {
    record Comment(String id, String slug, String name, String body, String status, String readerHash, Instant createdAt, String decidedBy, Instant decidedAt, long version) {}

    /** Ratings per star value: index 0 = one star ... index 4 = five stars. */
    record Counts(long[] byStars) {
        public long total() { long t = 0; for (long c : byStars) t += c; return t; }
        public long sum() { long s = 0; for (int i = 0; i < byStars.length; i++) s += (i + 1L) * byStars[i]; return s; }
    }

    record PublicPage(Counts counts, List<Comment> approved) {}

    // ---- public scope (own transaction each) ----------------------------------------------------------------------------------------------------
    /** Rating counts and one page of APPROVED comments (newest first; {@code limit} rows from {@code offset}). */
    PublicPage publicPage(String slug, int offset, int limit);

    /** Inserts or replaces the reader's rating, then answers the article's counts, in one transaction. */
    Counts rate(String slug, String readerHash, int stars, Instant at);

    /** Inserts a PENDING comment; the e-mail may be null. */
    void submit(String id, String slug, String name, String email, String body, String readerHash, Instant at);

    // ---- operator scope (caller's transaction) --------------------------------------------------------------------------------------------------
    void bindPlatformActor(String actorId);

    List<Comment> list(String status, String slug, int offset, int limit);

    Optional<Comment> lock(String id);

    boolean decide(String id, String status, String actorId, Instant at, long expectedVersion);
}
