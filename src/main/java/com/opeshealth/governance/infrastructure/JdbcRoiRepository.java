package com.opeshealth.governance.infrastructure;

import com.opeshealth.governance.application.roi.RoiRepository;
import com.opeshealth.governance.domain.roi.Roi.*;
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

/** JDBC adapter of the release-of-information tables. RLS comes from the surrounding tenant transaction; the tenant is also in every predicate. */
public class JdbcRoiRepository implements RoiRepository {
    private static final String COLS = "id, facility_id, patient_id, requester_name, requester_kind, purpose, status, authority_basis, authority_checked_by, authority_checked_at, decided_by, decided_at, "
            + "denial_reason, released_by, released_at, created_by, created_at, updated_at, version";
    private final JdbcTemplate jdbc;

    public JdbcRoiRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Instant ts(ResultSet rs, String c) throws SQLException { Timestamp t = rs.getTimestamp(c); return t == null ? null : t.toInstant(); }
    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }

    private static Request req(ResultSet rs, int n) throws SQLException {
        return new Request(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("requester_name"), RequesterKind.fromDb(rs.getString("requester_kind")), rs.getString("purpose"),
                Status.fromDb(rs.getString("status")), rs.getString("authority_basis"), rs.getString("authority_checked_by"), ts(rs, "authority_checked_at"), rs.getString("decided_by"), ts(rs, "decided_at"),
                rs.getString("denial_reason"), rs.getString("released_by"), ts(rs, "released_at"), rs.getString("created_by"), ts(rs, "created_at"), ts(rs, "updated_at"), rs.getLong("version"));
    }

    private static void facilityPredicate(StringBuilder sql, List<Object> args, Set<String> facilities) {
        if (facilities.contains(TenantContext.ALL_FACILITIES)) return;
        if (facilities.isEmpty()) { sql.append(" and false"); return; }
        sql.append(" and facility_id in (").append(String.join(",", Collections.nCopies(facilities.size(), "?"))).append(")");
        args.addAll(facilities);
    }

    @Override
    public void insert(String t, Request r) {
        jdbc.update("insert into governance.roi_request (tenant_id, id, facility_id, patient_id, requester_name, requester_kind, purpose, status, created_by, created_at, updated_at, version) values (?,?,?,?,?,?,?,?,?,?,?,?)",
                t, r.id(), r.facilityId(), r.patientId(), r.requesterName(), r.requesterKind().db(), r.purpose(), r.status().db(), r.createdBy(), ts(r.createdAt()), ts(r.updatedAt()), r.version());
    }

    @Override
    public Optional<Request> find(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + COLS + " from governance.roi_request where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcRoiRepository::req, t, id).stream().findFirst();
    }

    @Override
    public boolean update(String t, Request n, long expected) {
        return jdbc.update("update governance.roi_request set status=?, authority_basis=?, authority_checked_by=?, authority_checked_at=?, decided_by=?, decided_at=?, denial_reason=?, released_by=?, released_at=?, "
                + "updated_at=?, version=version+1 where tenant_id=? and id=? and version=?", n.status().db(), n.authorityBasis(), n.authorityCheckedBy(), ts(n.authorityCheckedAt()), n.decidedBy(), ts(n.decidedAt()),
                n.denialReason(), n.releasedBy(), ts(n.releasedAt()), ts(n.updatedAt()), t, n.id(), expected) == 1;
    }

    @Override
    public Page page(String t, Status status, Set<String> facilities, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from governance.roi_request where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        facilityPredicate(sql, args, facilities);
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
        List<Request> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcRoiRepository::req, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            Request last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.createdAt() + "|" + last.id()).getBytes());
        }
        return new Page(rows, next);
    }

    @Override
    public void insertRedaction(String t, Redaction r) {
        jdbc.update("insert into governance.roi_redaction (tenant_id, id, request_id, item_ref, reason, created_by, created_at) values (?,?,?,?,?,?,?)", t, r.id(), r.requestId(), r.itemRef(), r.reason(), r.createdBy(), ts(r.createdAt()));
    }

    @Override
    public List<Redaction> redactions(String t, String requestId) {
        return jdbc.query("select id, request_id, item_ref, reason, created_by, created_at from governance.roi_redaction where tenant_id = ? and request_id = ? order by created_at, id limit 500",
                (rs, n) -> new Redaction(rs.getString("id"), rs.getString("request_id"), rs.getString("item_ref"), rs.getString("reason"), rs.getString("created_by"), ts(rs, "created_at")), t, requestId);
    }

    @Override
    public void insertDisclosure(String t, Disclosure d) {
        jdbc.update("insert into governance.roi_disclosure (tenant_id, id, facility_id, patient_id, request_id, disclosed_at, recipient_name, recipient_address, description, purpose, disclosed_by) values (?,?,?,?,?,?,?,?,?,?,?)",
                t, d.id(), d.facilityId(), d.patientId(), d.requestId(), ts(d.disclosedAt()), d.recipientName(), d.recipientAddress(), d.description(), d.purpose(), d.disclosedBy());
    }

    @Override
    public List<Disclosure> disclosures(String t, String patientId, Instant from, Instant to, Set<String> facilities, int limit) {
        StringBuilder sql = new StringBuilder("select id, facility_id, patient_id, request_id, disclosed_at, recipient_name, recipient_address, description, purpose, disclosed_by from governance.roi_disclosure where tenant_id = ? and patient_id = ?");
        List<Object> args = new ArrayList<>(List.of(t, patientId));
        if (from != null) { sql.append(" and disclosed_at >= ?"); args.add(ts(from)); }
        if (to != null) { sql.append(" and disclosed_at < ?"); args.add(ts(to)); }
        facilityPredicate(sql, args, facilities);
        sql.append(" order by disclosed_at desc, id desc limit ?");
        args.add(limit);
        return jdbc.query(sql.toString(), (rs, n) -> new Disclosure(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("request_id"), ts(rs, "disclosed_at"),
                rs.getString("recipient_name"), rs.getString("recipient_address"), rs.getString("description"), rs.getString("purpose"), rs.getString("disclosed_by")), args.toArray());
    }
}
