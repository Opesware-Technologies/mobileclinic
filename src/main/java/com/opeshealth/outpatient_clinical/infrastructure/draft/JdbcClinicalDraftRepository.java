package com.opeshealth.outpatient_clinical.infrastructure.draft;

import com.opeshealth.outpatient_clinical.application.draft.ClinicalDraftRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcClinicalDraftRepository implements ClinicalDraftRepository {
    private static final String COLS = "kind, id, facility_id, patient_id, owner_actor, step, form::text as form, status, lease_link_id, lease_device, lease_label, lease_expires_at, "
            + "created_at, updated_at, version";
    private final JdbcTemplate jdbc;

    public JdbcClinicalDraftRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Instant at(ResultSet rs, String c) throws SQLException { Timestamp t = rs.getTimestamp(c); return t == null ? null : t.toInstant(); }
    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }

    private static Draft map(ResultSet rs, int n) throws SQLException {
        return new Draft(rs.getString("kind"), rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("owner_actor"), rs.getString("step"),
                rs.getString("form"), rs.getString("status"), rs.getString("lease_link_id"), rs.getString("lease_device"), rs.getString("lease_label"), at(rs, "lease_expires_at"),
                at(rs, "created_at"), at(rs, "updated_at"), rs.getLong("version"));
    }

    @Override
    public Optional<Draft> find(String t, String kind, String id) {
        return jdbc.query("select " + COLS + " from outpatient_clinical.clinical_draft where tenant_id = ? and kind = ? and id = ?", JdbcClinicalDraftRepository::map, t, kind, id)
                .stream().findFirst();
    }

    @Override
    public void insert(String t, Draft d) {
        jdbc.update("insert into outpatient_clinical.clinical_draft (tenant_id, kind, id, facility_id, patient_id, owner_actor, step, form, status, created_at, updated_at, version) "
                + "values (?,?,?,?,?,?,?,?::jsonb,?,?,?,?)", t, d.kind(), d.id(), d.facilityId(), d.patientId(), d.ownerActor(), d.step(), d.formJson(), d.status(), ts(d.createdAt()),
                ts(d.updatedAt()), d.version());
    }

    @Override
    public boolean updateContent(String t, Draft d, long expected) {
        return jdbc.update("update outpatient_clinical.clinical_draft set step = ?, form = ?::jsonb, status = ?, updated_at = ?, version = ? where tenant_id = ? and kind = ? and id = ? and version = ?",
                d.step(), d.formJson(), d.status(), ts(d.updatedAt()), d.version(), t, d.kind(), d.id(), expected) == 1;
    }

    @Override
    public void setLease(String t, String kind, String id, String linkId, String device, String label, Instant expiresAt) {
        jdbc.update("update outpatient_clinical.clinical_draft set lease_link_id = ?, lease_device = ?, lease_label = ?, lease_expires_at = ? where tenant_id = ? and kind = ? and id = ?",
                linkId == null ? null : UUID.fromString(linkId), device, label == null ? null : label.length() > 160 ? label.substring(0, 160) : label, ts(expiresAt), t, kind, id);
    }

    @Override
    public boolean recordedEncounterExists(String t, String id) {
        Integer n = jdbc.queryForObject("select count(*) from outpatient_clinical.encounter where tenant_id = ? and id = ?", Integer.class, t, id);
        return n != null && n > 0;
    }
}
