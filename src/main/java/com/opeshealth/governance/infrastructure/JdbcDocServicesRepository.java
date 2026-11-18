package com.opeshealth.governance.infrastructure;

import com.opeshealth.governance.application.docservices.DocServicesRepository;
import com.opeshealth.governance.domain.docservices.DocServices.*;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

/** JDBC adapter of the issued-document tables. RLS comes from the surrounding tenant transaction; the tenant is also in every predicate. */
public class JdbcDocServicesRepository implements DocServicesRepository {
    private static final String COLS = "id, facility_id, kind, template_ref, rendered_text, content_sha256, verification_code, status, issued_by, issued_at, revoked_by, revoked_at, revocation_reason, version";
    private final JdbcTemplate jdbc;

    public JdbcDocServicesRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Instant ts(ResultSet rs, String c) throws SQLException { Timestamp t = rs.getTimestamp(c); return t == null ? null : t.toInstant(); }

    private static Issued row(ResultSet rs, int n) throws SQLException {
        return new Issued(rs.getString("id"), rs.getString("facility_id"), rs.getString("kind"), rs.getString("template_ref"), rs.getString("rendered_text"), rs.getString("content_sha256"),
                rs.getString("verification_code"), Status.fromDb(rs.getString("status")), rs.getString("issued_by"), ts(rs, "issued_at"), rs.getString("revoked_by"), ts(rs, "revoked_at"),
                rs.getString("revocation_reason"), rs.getLong("version"));
    }

    @Override
    public void insert(String t, Issued d) {
        jdbc.update("insert into governance.issued_document (tenant_id, id, facility_id, kind, template_ref, rendered_text, content_sha256, verification_code, status, issued_by, issued_at, version) values (?,?,?,?,?,?,?,?,?,?,?,?)",
                t, d.id(), d.facilityId(), d.kind(), d.templateRef(), d.renderedText(), d.contentSha256(), d.verificationCode(), d.status().db(), d.issuedBy(), Timestamp.from(d.issuedAt()), d.version());
    }

    @Override
    public Optional<Issued> find(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + COLS + " from governance.issued_document where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcDocServicesRepository::row, t, id).stream().findFirst();
    }

    @Override
    public Optional<Issued> findByCode(String t, String code) {
        return jdbc.query("select " + COLS + " from governance.issued_document where tenant_id = ? and verification_code = ?", JdbcDocServicesRepository::row, t, code).stream().findFirst();
    }

    @Override
    public boolean revoke(String t, String id, String by, Instant at, String reason, long expected) {
        return jdbc.update("update governance.issued_document set status = 'revoked', revoked_by = ?, revoked_at = ?, revocation_reason = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                by, Timestamp.from(at), reason, t, id, expected) == 1;
    }

    @Override
    public Page page(String t, Set<String> facilities, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from governance.issued_document where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (!facilities.contains(TenantContext.ALL_FACILITIES)) {
            if (facilities.isEmpty()) sql.append(" and false");
            else { sql.append(" and facility_id in (").append(String.join(",", Collections.nCopies(facilities.size(), "?"))).append(")"); args.addAll(facilities); }
        }
        if (cursor != null && !cursor.isBlank()) {
            try {
                String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
                args.add(Timestamp.from(Instant.parse(c[0])));
                args.add(c[1]);
            } catch (RuntimeException e) {
                throw new Failure(Failure.Kind.INVALID, "invalid cursor");
            }
            sql.append(" and (issued_at, id) < (?, ?)");
        }
        sql.append(" order by issued_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Issued> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcDocServicesRepository::row, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            Issued last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.issuedAt() + "|" + last.id()).getBytes());
        }
        return new Page(rows, next);
    }

    @Override
    public void log(String t, String id, String documentId, Outcome o, String by, Instant at) {
        jdbc.update("insert into governance.document_verification_log (tenant_id, id, document_id, outcome, verified_by, verified_at) values (?,?,?,?,?,?)", t, id, documentId, o.db(), by, Timestamp.from(at));
    }
}
