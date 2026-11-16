package com.opeshealth.governance.infrastructure;

import com.opeshealth.governance.application.policy.PolicyRepository;
import com.opeshealth.governance.domain.policy.Policy.*;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

/** JDBC adapter of the policy tables. RLS comes from the surrounding tenant transaction; the tenant is also in every predicate. */
public class JdbcPolicyRepository implements PolicyRepository {
    private static final String COLS = "id, title, body, owner_id, review_interval_days, doc_version, status, published_at, published_by, next_review_date, created_by, created_at, updated_at, version";
    private final JdbcTemplate jdbc;

    public JdbcPolicyRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Instant ts(ResultSet rs, String c) throws SQLException { Timestamp t = rs.getTimestamp(c); return t == null ? null : t.toInstant(); }
    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }

    private static Document doc(ResultSet rs, int n) throws SQLException {
        Date d = rs.getDate("next_review_date");
        return new Document(rs.getString("id"), rs.getString("title"), rs.getString("body"), rs.getString("owner_id"), rs.getInt("review_interval_days"), rs.getInt("doc_version"), Status.fromDb(rs.getString("status")),
                ts(rs, "published_at"), rs.getString("published_by"), d == null ? null : d.toLocalDate(), rs.getString("created_by"), ts(rs, "created_at"), ts(rs, "updated_at"), rs.getLong("version"));
    }

    @Override
    public void insert(String t, Document d) {
        jdbc.update("insert into governance.policy_document (tenant_id, id, title, body, owner_id, review_interval_days, doc_version, status, published_at, published_by, next_review_date, created_by, created_at, updated_at, version) "
                + "values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, d.id(), d.title(), d.body(), d.ownerId(), d.reviewIntervalDays(), d.docVersion(), d.status().db(), ts(d.publishedAt()), d.publishedBy(),
                d.nextReviewDate() == null ? null : Date.valueOf(d.nextReviewDate()), d.createdBy(), ts(d.createdAt()), ts(d.updatedAt()), d.version());
    }

    @Override
    public Optional<Document> find(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + COLS + " from governance.policy_document where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcPolicyRepository::doc, t, id).stream().findFirst();
    }

    @Override
    public boolean update(String t, Document n, long expected) {
        return jdbc.update("update governance.policy_document set title=?, body=?, owner_id=?, review_interval_days=?, doc_version=?, status=?, published_at=?, published_by=?, next_review_date=?, updated_at=?, version=version+1 "
                + "where tenant_id=? and id=? and version=?", n.title(), n.body(), n.ownerId(), n.reviewIntervalDays(), n.docVersion(), n.status().db(), ts(n.publishedAt()), n.publishedBy(),
                n.nextReviewDate() == null ? null : Date.valueOf(n.nextReviewDate()), ts(n.updatedAt()), t, n.id(), expected) == 1;
    }

    @Override
    public Page page(String t, Status status, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from governance.policy_document where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        if (cursor != null && !cursor.isBlank()) {
            try {
                String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
                args.add(Timestamp.from(Instant.parse(c[0])));
                args.add(c[1]);
            } catch (RuntimeException e) {
                throw new Failure(Failure.Kind.INVALID, "invalid cursor");
            }
            sql.append(" and (created_at, id) < (?, ?)");
        }
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Document> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcPolicyRepository::doc, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            Document last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.createdAt() + "|" + last.id()).getBytes());
        }
        return new Page(rows, next);
    }

    @Override
    public List<Document> reviewDue(String t, LocalDate asOf, int limit) {
        return jdbc.query("select " + COLS + " from governance.policy_document where tenant_id = ? and status = 'published' and next_review_date <= ? order by next_review_date, id limit ?", JdbcPolicyRepository::doc,
                t, Date.valueOf(asOf), limit);
    }

    @Override
    public boolean insertReceipt(String t, Receipt r) {
        return jdbc.update("insert into governance.policy_read_receipt (tenant_id, policy_id, doc_version, staff_id, acknowledged_at) values (?,?,?,?,?) on conflict do nothing",
                t, r.policyId(), r.docVersion(), r.staffId(), ts(r.acknowledgedAt())) == 1;
    }

    @Override
    public List<Receipt> receipts(String t, String policyId, int v, int limit) {
        return jdbc.query("select policy_id, doc_version, staff_id, acknowledged_at from governance.policy_read_receipt where tenant_id = ? and policy_id = ? and doc_version = ? order by acknowledged_at, staff_id limit ?",
                (rs, n) -> new Receipt(rs.getString("policy_id"), rs.getInt("doc_version"), rs.getString("staff_id"), ts(rs, "acknowledged_at")), t, policyId, v, limit);
    }

    @Override
    public int countReceipts(String t, String policyId, int v) {
        Integer c = jdbc.queryForObject("select count(*) from governance.policy_read_receipt where tenant_id = ? and policy_id = ? and doc_version = ?", Integer.class, t, policyId, v);
        return c == null ? 0 : c;
    }
}
