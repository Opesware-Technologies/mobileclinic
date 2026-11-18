package com.opeshealth.governance.infrastructure;

import com.opeshealth.governance.application.SignatureRepository;
import com.opeshealth.governance.domain.Signatures;
import com.opeshealth.governance.domain.Signatures.*;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** JdbcTemplate adapter; every statement filters by tenant explicitly AND runs under forced RLS. */
public class JdbcSignatureRepository implements SignatureRepository {
    private static final String COLS = "seq, id, document_type, document_ref, document_hash, signer_id, signer_roles, intent_text, signature_level, signed_at, prev_hash, record_hash";
    private static final RowMapper<ESignature> MAP = (rs, i) -> new ESignature(rs.getLong("seq"), rs.getString("id"), rs.getString("document_type"), rs.getString("document_ref"), rs.getString("document_hash"),
            rs.getString("signer_id"), rs.getString("signer_roles"), rs.getString("intent_text"), rs.getString("signature_level"), rs.getTimestamp("signed_at").toInstant(), rs.getString("prev_hash"), rs.getString("record_hash"));
    private static final RowMapper<Attestation> AMAP = (rs, i) -> new Attestation(rs.getLong("seq"), rs.getString("id"), rs.getString("reviewer_id"), rs.getString("decision"), rs.getString("comment"),
            rs.getString("report_hash"), rs.getInt("subject_count"), rs.getInt("assignment_count"), rs.getTimestamp("attested_at").toInstant());
    private final JdbcTemplate jdbc;

    public JdbcSignatureRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public String lockAndHead(String t) {
        jdbc.queryForObject("select pg_advisory_xact_lock(hashtext(?))", Object.class, "esign|" + t);
        return jdbc.query("select record_hash from governance.e_signature where tenant_id = ? order by seq desc limit 1", (rs, i) -> rs.getString(1), t).stream().findFirst().orElse(Signatures.GENESIS);
    }

    @Override
    public void insert(String t, ESignature s) {
        jdbc.update("insert into governance.e_signature (tenant_id, id, document_type, document_ref, document_hash, signer_id, signer_roles, intent_text, consent_electronic, signature_level, signed_at, prev_hash, record_hash) values (?,?,?,?,?,?,?,?,true,?,?,?,?)",
                t, s.id(), s.documentType(), s.documentRef(), s.documentHash(), s.signerId(), s.signerRoles(), s.intentText(), s.signatureLevel(), Timestamp.from(s.signedAt()), s.prevHash(), s.recordHash());
    }

    @Override
    public Optional<ESignature> find(String t, String id) {
        return jdbc.query("select " + COLS + " from governance.e_signature where tenant_id = ? and id = ?", MAP, t, id).stream().findFirst();
    }

    @Override
    public Optional<ESignature> previous(String t, long seq) {
        return jdbc.query("select " + COLS + " from governance.e_signature where tenant_id = ? and seq < ? order by seq desc limit 1", MAP, t, seq).stream().findFirst();
    }

    @Override
    public List<ESignature> page(String t, String documentRef, Long before, int limit) {
        return jdbc.query("select " + COLS + " from governance.e_signature where tenant_id = ? and (?::text is null or document_ref = ?) and (?::bigint is null or seq < ?) order by seq desc limit ?",
                MAP, t, documentRef, documentRef, before, before, limit);
    }

    @Override
    public List<ESignature> all(String t) {
        return jdbc.query("select " + COLS + " from governance.e_signature where tenant_id = ? order by seq", MAP, t);
    }

    @Override
    public List<AccessSubject> currentAssignments(String t) {
        record Row(String subject, String role, String roleName, Timestamp at, String by) {}
        List<Row> rows = jdbc.query("""
                select e.subject_id, e.role_key, r.name, e.occurred_at, e.actor_id from (
                    select distinct on (subject_id, role_key) subject_id, role_key, action, occurred_at, actor_id
                    from platform.role_assignment_events where tenant_id = ? order by subject_id, role_key, seq desc) e
                join platform.roles r on r.tenant_id = ? and r.role_key = e.role_key
                where e.action = 'grant' order by e.subject_id, e.role_key""", (rs, i) -> new Row(rs.getString(1), rs.getString(2), rs.getString(3), rs.getTimestamp(4), rs.getString(5)), t, t);
        Map<String, List<String>> perms = new LinkedHashMap<>();
        jdbc.query("select role_key, permission_code from platform.role_permissions where tenant_id = ? and allowed order by role_key, permission_code", rs -> { perms.computeIfAbsent(rs.getString(1), k -> new ArrayList<>()).add(rs.getString(2)); }, t);
        List<AccessSubject> out = new ArrayList<>();
        for (Row r : rows) out.add(new AccessSubject(r.subject(), r.role(), r.roleName(), r.at().toInstant(), r.by(), perms.getOrDefault(r.role(), List.of())));
        return out;
    }

    @Override
    public void insertAttestation(String t, Attestation a) {
        jdbc.update("insert into governance.access_review_attestation (tenant_id, id, reviewer_id, decision, comment, report_hash, subject_count, assignment_count, attested_at) values (?,?,?,?,?,?,?,?,?)",
                t, a.id(), a.reviewerId(), a.decision(), a.comment(), a.reportHash(), a.subjectCount(), a.assignmentCount(), Timestamp.from(a.attestedAt()));
    }

    @Override
    public List<Attestation> attestations(String t, Long before, int limit) {
        return jdbc.query("select * from governance.access_review_attestation where tenant_id = ? and (?::bigint is null or seq < ?) order by seq desc limit ?", AMAP, t, before, before, limit);
    }

    @Override
    public Optional<Attestation> attestation(String t, String id) {
        return jdbc.query("select * from governance.access_review_attestation where tenant_id = ? and id = ?", AMAP, t, id).stream().findFirst();
    }
}
