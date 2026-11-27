package com.opeshealth.platform.infrastructure.mail;

import com.opeshealth.platform.application.mail.EmailLogRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** platform.email_log (V60820) under forced RLS; the writer scope is bound for one (new) transaction only (SET LOCAL semantics). */
public class JdbcEmailLogRepository implements EmailLogRepository {
    private static final String LIST_COLS = "id, created_at, kind, recipient, cc, bcc, reply_to, subject, null as html_body, null as text_body, language, related_ref, status, attempts, last_error, sent_at";
    private static final String ALL_COLS = "id, created_at, kind, recipient, cc, bcc, reply_to, subject, html_body, text_body, language, related_ref, status, attempts, last_error, sent_at";
    private final JdbcTemplate jdbc;
    private final TransactionTemplate writer;

    public JdbcEmailLogRepository(JdbcTemplate jdbc, PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.writer = new TransactionTemplate(transactions);
        this.writer.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);   // never joins (or rolls back with) an account transaction
    }

    private void asWriter(Runnable work) {
        writer.executeWithoutResult(s -> {
            jdbc.queryForObject("select set_config('app.email_log', 'writer', true)", String.class);
            work.run();
        });
    }

    private static Instant ts(ResultSet rs, String c) throws SQLException { Timestamp v = rs.getTimestamp(c); return v == null ? null : v.toInstant(); }

    private static Entry map(ResultSet rs) throws SQLException {
        return new Entry(rs.getString("id"), ts(rs, "created_at"), rs.getString("kind"), rs.getString("recipient"), rs.getString("cc"), rs.getString("bcc"),
                rs.getString("reply_to"), rs.getString("subject"), rs.getString("html_body"), rs.getString("text_body"), rs.getString("language"), rs.getString("related_ref"),
                rs.getString("status"), rs.getInt("attempts"), rs.getString("last_error"), ts(rs, "sent_at"));
    }

    @Override
    public void insert(Entry e) {
        asWriter(() -> jdbc.update("insert into platform.email_log (id, created_at, kind, recipient, cc, bcc, reply_to, subject, html_body, text_body, language, related_ref, status, attempts) "
                        + "values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0)",
                e.id(), Timestamp.from(e.createdAt()), e.kind(), e.recipient(), e.cc(), e.bcc(), e.replyTo(), e.subject(), e.htmlBody(), e.textBody(), e.language(), e.relatedRef(), e.status()));
    }

    @Override
    public void recordOutcome(String id, String status, int attempts, String lastError, Instant sentAt) {
        asWriter(() -> jdbc.update("update platform.email_log set status = ?, attempts = ?, last_error = ?, sent_at = ? where id = ?",
                status, Math.min(attempts, 20), lastError, sentAt == null ? null : Timestamp.from(sentAt), id));
    }

    @Override
    public void bindPlatformActor(String actorId) { jdbc.queryForObject("select set_config('app.platform_actor', ?, true)", String.class, actorId); }

    @Override
    public List<Entry> list(String kind, String status, String q, int offset, int limit) {
        StringBuilder sql = new StringBuilder("select " + LIST_COLS + " from platform.email_log where true");
        List<Object> args = new ArrayList<>();
        if (kind != null) { sql.append(" and kind = ?"); args.add(kind); }
        if (status != null) { sql.append(" and status = ?"); args.add(status); }
        if (q != null) {
            String like = "%" + q.toLowerCase(java.util.Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            sql.append(" and (lower(recipient) like ? or lower(subject) like ? or lower(coalesce(related_ref, '')) like ?)");
            args.add(like); args.add(like); args.add(like);
        }
        sql.append(" order by created_at desc, id desc limit ? offset ?");
        args.add(limit); args.add(offset);
        return jdbc.query(sql.toString(), (rs, n) -> map(rs), args.toArray());
    }

    @Override
    public Optional<Entry> find(String id) {
        return jdbc.query("select " + ALL_COLS + " from platform.email_log where id = ?", (rs, n) -> map(rs), id).stream().findFirst();
    }
}
