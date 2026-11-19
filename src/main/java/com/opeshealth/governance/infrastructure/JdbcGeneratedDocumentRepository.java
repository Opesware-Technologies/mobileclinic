package com.opeshealth.governance.infrastructure;

import com.opeshealth.governance.application.GeneratedDocumentRepository;
import com.opeshealth.governance.application.GovernanceRepository.Page;
import com.opeshealth.governance.domain.GeneratedDocuments.Document;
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

/** JDBC adapter of generated documents; runs inside the tenant-scoped transaction (RLS). */
public class JdbcGeneratedDocumentRepository implements GeneratedDocumentRepository {
    private static final String COLS = "id, facility_id, template_type, title, patient_id, patient_name, national_health_id, facility_name, clinician_name, min_sante_id, issued_date, "
            + "content_data::text as content_data, verification_code, created_at, created_by, voided_at, voided_by, void_reason, version, content_sha256";

    private final JdbcTemplate jdbc;

    public JdbcGeneratedDocumentRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void insert(String t, Document d) {
        jdbc.update("insert into governance.generated_document (tenant_id, id, facility_id, template_type, title, patient_id, patient_name, national_health_id, facility_name, "
                + "clinician_name, min_sante_id, issued_date, content_data, verification_code, created_at, created_by, version) values (?,?,?,?,?,?,?,?,?,?,?,?,cast(? as jsonb),?,?,?,?)",
                t, d.id(), d.facilityId(), d.templateType(), d.title(), d.patientId(), d.patientName(), d.nationalHealthId(), d.facilityName(), d.clinicianName(), d.minSanteId(),
                d.issuedDate(), d.contentData(), d.verificationCode(), Timestamp.from(d.createdAt()), d.createdBy(), d.version());
    }

    @Override
    public Optional<Document> find(String t, String id) {
        return jdbc.query("select " + COLS + " from governance.generated_document where tenant_id = ? and id = ?", (rs, n) -> map(rs), t, id).stream().findFirst();
    }

    @Override
    public Page<Document> list(String t, String patientId, boolean includeVoided, Set<String> scope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from governance.generated_document where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (patientId != null && !patientId.isBlank()) { sql.append(" and patient_id = ?"); args.add(patientId); }
        if (!includeVoided) sql.append(" and voided_at is null");
        if (!scope.contains(TenantContext.ALL_FACILITIES)) {
            if (scope.isEmpty()) sql.append(" and facility_id is null");
            else { sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))"); args.addAll(scope); }
        }
        if (cursor != null && !cursor.isBlank()) {
            String[] c;
            try {
                c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
                args.add(Timestamp.from(Instant.parse(c[0])));
            } catch (RuntimeException e) {
                throw new com.opeshealth.governance.application.GovernanceException(com.opeshealth.governance.application.GovernanceException.Kind.INVALID, "invalid cursor");
            }
            sql.append(" and (created_at, id) < (?, ?)");
            args.add(c.length > 1 ? c[1] : "");
        }
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Document> rows = new ArrayList<>(jdbc.query(sql.toString(), (rs, n) -> map(rs), args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            Document last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.createdAt() + "|" + last.id()).getBytes());
        }
        return new Page<>(rows, next);
    }

    /** Public verification through the SECURITY DEFINER function (no tenant context, no patient data). */
    @Override
    public Optional<Verification> verify(String code) {
        return jdbc.query("select * from governance.verify_generated_document(?)", (rs, n) -> new Verification(rs.getString("template_type"), rs.getString("issued_date"),
                rs.getTimestamp("created_at").toInstant(), rs.getBoolean("voided"), rs.getString("facility_name"), rs.getString("organisation_name"), rs.getString("content_sha256"),
                rs.getBoolean("digest_ok")), code).stream().findFirst();
    }

    @Override
    public boolean voidDocument(String t, String id, Instant at, String actor, String reason, long expectedVersion) {
        return jdbc.update("update governance.generated_document set voided_at = ?, voided_by = ?, void_reason = ?, version = version + 1 "
                + "where tenant_id = ? and id = ? and version = ? and voided_at is null", Timestamp.from(at), actor, reason, t, id, expectedVersion) == 1;
    }

    private static Document map(ResultSet rs) throws SQLException {
        Timestamp v = rs.getTimestamp("voided_at");
        return new Document(rs.getString("id"), rs.getString("facility_id"), rs.getString("template_type"), rs.getString("title"), rs.getString("patient_id"),
                rs.getString("patient_name"), rs.getString("national_health_id"), rs.getString("facility_name"), rs.getString("clinician_name"), rs.getString("min_sante_id"),
                rs.getString("issued_date"), rs.getString("content_data"), rs.getString("verification_code"), rs.getTimestamp("created_at").toInstant(), rs.getString("created_by"),
                v == null ? null : v.toInstant(), rs.getString("voided_by"), rs.getString("void_reason"), rs.getLong("version"), rs.getString("content_sha256"));
    }
}
