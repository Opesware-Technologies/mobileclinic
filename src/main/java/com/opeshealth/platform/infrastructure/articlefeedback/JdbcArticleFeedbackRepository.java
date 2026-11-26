package com.opeshealth.platform.infrastructure.articlefeedback;

import com.opeshealth.platform.application.articlefeedback.ArticleFeedbackRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * platform.article_comment / platform.article_rating (V60720) under forced RLS. Public methods bind {@code app.article_feedback = 'public'} for their
 * own transaction only (SET LOCAL semantics: it dies with the transaction, a pooled connection never keeps it). The e-mail column is never selected
 * (the application role has no SELECT on it).
 */
public class JdbcArticleFeedbackRepository implements ArticleFeedbackRepository {
    private static final String COLS = "id, slug, author_name, body, status, reader_hash, created_at, decided_by, decided_at, version";
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    public JdbcArticleFeedbackRepository(JdbcTemplate jdbc, PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(transactions);
    }

    private <T> T inPublicScope(Supplier<T> work) {
        return tx.execute(s -> {
            jdbc.queryForObject("select set_config('app.article_feedback', 'public', true)", String.class);
            return work.get();
        });
    }

    private static Instant ts(ResultSet rs, String c) throws SQLException { Timestamp v = rs.getTimestamp(c); return v == null ? null : v.toInstant(); }

    private static Comment map(ResultSet rs) throws SQLException {
        return new Comment(rs.getString("id"), rs.getString("slug"), rs.getString("author_name"), rs.getString("body"), rs.getString("status"), rs.getString("reader_hash"),
                ts(rs, "created_at"), rs.getString("decided_by"), ts(rs, "decided_at"), rs.getLong("version"));
    }

    private Counts counts(String slug) {
        long[] by = new long[5];
        jdbc.query("select stars, count(*) from platform.article_rating where slug = ? group by stars", rs -> {
            int s = rs.getInt(1);
            if (s >= 1 && s <= 5) by[s - 1] = rs.getLong(2);
        }, slug);
        return new Counts(by);
    }

    @Override
    public PublicPage publicPage(String slug, int offset, int limit) {
        return inPublicScope(() -> new PublicPage(counts(slug),
                jdbc.query("select " + COLS + " from platform.article_comment where slug = ? and status = 'APPROVED' order by created_at desc, id desc limit ? offset ?",
                        (rs, i) -> map(rs), slug, limit, offset)));
    }

    @Override
    public Counts rate(String slug, String readerHash, int stars, Instant at) {
        return inPublicScope(() -> {
            jdbc.update("insert into platform.article_rating (slug, reader_hash, stars, created_at, updated_at) values (?, ?, ?, ?, ?) "
                    + "on conflict (slug, reader_hash) do update set stars = excluded.stars, updated_at = excluded.updated_at", slug, readerHash, stars, Timestamp.from(at), Timestamp.from(at));
            return counts(slug);
        });
    }

    @Override
    public void submit(String id, String slug, String name, String email, String body, String readerHash, Instant at) {
        inPublicScope(() -> jdbc.update("insert into platform.article_comment (id, slug, author_name, email, body, status, reader_hash, created_at, version) values (?, ?, ?, ?, ?, 'PENDING', ?, ?, 1)",
                id, slug, name, email, body, readerHash, Timestamp.from(at)));
    }

    @Override
    public void bindPlatformActor(String actorId) { jdbc.queryForObject("select set_config('app.platform_actor', ?, true)", String.class, actorId); }

    @Override
    public List<Comment> list(String status, String slug, int offset, int limit) {
        if (slug == null)
            return jdbc.query("select " + COLS + " from platform.article_comment where status = ? order by created_at desc, id desc limit ? offset ?", (rs, i) -> map(rs), status, limit, offset);
        return jdbc.query("select " + COLS + " from platform.article_comment where status = ? and slug = ? order by created_at desc, id desc limit ? offset ?", (rs, i) -> map(rs), status, slug, limit, offset);
    }

    @Override
    public Optional<Comment> lock(String id) {
        return jdbc.query("select " + COLS + " from platform.article_comment where id = ? for update", (rs, i) -> map(rs), id).stream().findFirst();
    }

    @Override
    public boolean decide(String id, String status, String actorId, Instant at, long expectedVersion) {
        return jdbc.update("update platform.article_comment set status = ?, decided_by = ?, decided_at = ?, version = version + 1 where id = ? and version = ?",
                status, actorId, Timestamp.from(at), id, expectedVersion) == 1;
    }
}
