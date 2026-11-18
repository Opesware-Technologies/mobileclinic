package com.opeshealth.diagnostics.infrastructure;

import com.opeshealth.diagnostics.application.W3DiagnosticsRepository;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcW3DiagnosticsRepository implements W3DiagnosticsRepository {
    private final JdbcTemplate jdbc;

    public JdbcW3DiagnosticsRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }
    private static Instant inst(Timestamp t) { return t == null ? null : t.toInstant(); }

    // ---- site codes ----
    @Override public Optional<String> siteCode(String t, String facilityId) {
        return jdbc.query("select code from diagnostics.site_code where tenant_id = ? and facility_id = ?", (rs, i) -> rs.getString(1), t, facilityId == null ? "" : facilityId).stream().findFirst();
    }
    @Override public List<SiteCode> siteCodes(String t) {
        return jdbc.query("select facility_id, code, set_by, set_at from diagnostics.site_code where tenant_id = ? order by facility_id", (rs, i) -> new SiteCode(rs.getString(1), rs.getString(2), rs.getString(3), inst(rs.getTimestamp(4))), t);
    }
    @Override public boolean insertSiteCode(String t, SiteCode c) {
        return jdbc.update("insert into diagnostics.site_code (tenant_id, facility_id, code, set_by, set_at) values (?,?,?,?,?) on conflict do nothing", t, c.facilityId(), c.code(), c.setBy(), ts(c.setAt())) == 1;
    }
    @Override public boolean accessionTaken(String t, String a) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from diagnostics.lab_order where tenant_id = ? and accession_number = ?)", Boolean.class, t, a));
    }
    @Override public boolean studyNumberTaken(String t, String n) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from diagnostics.radiology_study where tenant_id = ? and study_number = ?)", Boolean.class, t, n));
    }

    // ---- signers ----
    private static Signer signer(ResultSet rs, int i) throws SQLException {
        return new Signer(rs.getString("id"), rs.getString("kind"), rs.getString("actor_id"), rs.getString("display_name"), rs.getString("licence_number"), rs.getString("added_by"), inst(rs.getTimestamp("added_at")),
                rs.getString("revoked_by"), inst(rs.getTimestamp("revoked_at")), rs.getString("revoke_reason"), rs.getLong("version"));
    }
    private static final String SIGNER = "id, kind, actor_id, display_name, licence_number, added_by, added_at, revoked_by, revoked_at, revoke_reason, version";
    @Override public void insertSigner(String t, Signer s) {
        jdbc.update("insert into diagnostics.authorised_signer (tenant_id, id, kind, actor_id, display_name, licence_number, added_by, added_at) values (?,?,?,?,?,?,?,?)",
                t, s.id(), s.kind(), s.actorId(), s.displayName(), s.licenceNumber(), s.addedBy(), ts(s.addedAt()));
    }
    @Override public Optional<Signer> findSigner(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + SIGNER + " from diagnostics.authorised_signer where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcW3DiagnosticsRepository::signer, t, id).stream().findFirst();
    }
    @Override public boolean activeSigner(String t, String kind, String actor) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from diagnostics.authorised_signer where tenant_id = ? and kind = ? and actor_id = ? and revoked_at is null)", Boolean.class, t, kind, actor));
    }
    @Override public Optional<String> activeSignerKind(String t, List<String> kinds, String actor) {
        for (String k : kinds) if (activeSigner(t, k, actor)) return Optional.of(k);
        return Optional.empty();
    }
    @Override public List<Signer> signers(String t, String kind, boolean activeOnly) {
        return jdbc.query("select " + SIGNER + " from diagnostics.authorised_signer where tenant_id = ?" + (kind == null ? "" : " and kind = '" + kind.replaceAll("[^a-z_]", "") + "'")
                + (activeOnly ? " and revoked_at is null" : "") + " order by added_at, id", JdbcW3DiagnosticsRepository::signer, t);
    }
    @Override public boolean revokeSigner(String t, String id, String by, Instant at, String reason, long v) {
        return jdbc.update("update diagnostics.authorised_signer set revoked_by = ?, revoked_at = ?, revoke_reason = ?, version = version + 1 where tenant_id = ? and id = ? and version = ? and revoked_at is null",
                by, ts(at), reason, t, id, v) == 1;
    }

    // ---- settings ----
    @Override public Optional<Setting> setting(String t) {
        return jdbc.query("select require_separate_verifier, updated_by, updated_at, version from diagnostics.lab_workflow_setting where tenant_id = ?",
                (rs, i) -> new Setting(rs.getBoolean(1), rs.getString(2), inst(rs.getTimestamp(3)), rs.getLong(4)), t).stream().findFirst();
    }
    @Override public boolean saveSetting(String t, boolean req, String by, Instant at, long expected) {
        if (expected == 0) return jdbc.update("insert into diagnostics.lab_workflow_setting (tenant_id, require_separate_verifier, updated_by, updated_at) values (?,?,?,?) on conflict do nothing", t, req, by, ts(at)) == 1;
        return jdbc.update("update diagnostics.lab_workflow_setting set require_separate_verifier = ?, updated_by = ?, updated_at = ?, version = version + 1 where tenant_id = ? and version = ?", req, by, ts(at), t, expected) == 1;
    }

    // ---- references ----
    private static Reference ref(ResultSet rs, int i) throws SQLException {
        return new Reference(rs.getString("id"), rs.getString("test_name"), rs.getString("parameter"), rs.getString("unit"), rs.getString("method"), rs.getString("sex"), (Integer) rs.getObject("age_min_years"),
                (Integer) rs.getObject("age_max_years"), rs.getBigDecimal("low_value"), rs.getBigDecimal("high_value"), rs.getBigDecimal("critical_low"), rs.getBigDecimal("critical_high"), rs.getString("created_by"),
                inst(rs.getTimestamp("created_at")), rs.getString("retired_by"), inst(rs.getTimestamp("retired_at")), rs.getString("retire_reason"), rs.getLong("version"));
    }
    private static final String REF = "id, test_name, parameter, unit, method, sex, age_min_years, age_max_years, low_value, high_value, critical_low, critical_high, created_by, created_at, retired_by, retired_at, retire_reason, version";
    @Override public void insertReference(String t, Reference r) {
        jdbc.update("insert into diagnostics.lab_test_reference (tenant_id, id, test_name, parameter, unit, method, sex, age_min_years, age_max_years, low_value, high_value, critical_low, critical_high, created_by, created_at) "
                + "values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, r.id(), r.testName(), r.parameter(), r.unit(), r.method(), r.sex(), r.ageMinYears(), r.ageMaxYears(), r.low(), r.high(), r.criticalLow(), r.criticalHigh(), r.createdBy(), ts(r.createdAt()));
    }
    @Override public Optional<Reference> findReference(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + REF + " from diagnostics.lab_test_reference where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcW3DiagnosticsRepository::ref, t, id).stream().findFirst();
    }
    @Override public List<Reference> references(String t, String testName, boolean activeOnly) {
        return jdbc.query("select " + REF + " from diagnostics.lab_test_reference where tenant_id = ?" + (testName == null ? "" : " and lower(test_name) = lower(?)") + (activeOnly ? " and retired_at is null" : "") + " order by lower(test_name), lower(parameter), created_at, id",
                JdbcW3DiagnosticsRepository::ref, testName == null ? new Object[] {t} : new Object[] {t, testName});
    }
    @Override public boolean retireReference(String t, String id, String by, Instant at, String reason, long v) {
        return jdbc.update("update diagnostics.lab_test_reference set retired_by = ?, retired_at = ?, retire_reason = ?, version = version + 1 where tenant_id = ? and id = ? and version = ? and retired_at is null", by, ts(at), reason, t, id, v) == 1;
    }
    @Override public List<Reference> activeReferences(String t, String testName, String parameter) {
        return jdbc.query("select " + REF + " from diagnostics.lab_test_reference where tenant_id = ? and lower(test_name) = lower(?) and lower(parameter) = lower(?) and retired_at is null order by created_at, id",
                JdbcW3DiagnosticsRepository::ref, t, testName, parameter);
    }

    // ---- versions and escalations ----
    @Override public void insertVersion(String t, String facilityId, ResultVersion v) {
        jdbc.update("insert into diagnostics.lab_result_version (tenant_id, lab_order_id, version_no, facility_id, kind, results, interpretation, reason, has_critical, signed_by_actor, signed_at) values (?,?,?,?,?,?::jsonb,?,?,?,?,?)",
                t, v.labOrderId(), v.versionNo(), facilityId, v.kind(), v.resultsJson(), v.interpretation(), v.reason(), v.hasCritical(), v.signedBy(), ts(v.signedAt()));
    }
    @Override public List<ResultVersion> versions(String t, String order) {
        return jdbc.query("select lab_order_id, version_no, kind, results::text, interpretation, reason, has_critical, signed_by_actor, signed_at from diagnostics.lab_result_version where tenant_id = ? and lab_order_id = ? order by version_no",
                (rs, i) -> new ResultVersion(rs.getString(1), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getBoolean(7), rs.getString(8), inst(rs.getTimestamp(9))), t, order);
    }
    @Override public int latestVersionNo(String t, String order) {
        Integer n = jdbc.queryForObject("select coalesce(max(version_no), 0) from diagnostics.lab_result_version where tenant_id = ? and lab_order_id = ?", Integer.class, t, order);
        return n == null ? 0 : n;
    }
    @Override public void insertEscalation(String t, String facilityId, Escalation e) {
        jdbc.update("insert into diagnostics.lab_critical_escalation (tenant_id, id, lab_order_id, facility_id, result_version_no, recorded_by_actor, called_person_name, called_person_role, method, called_at, read_back_confirmed, note, recorded_at) "
                + "values (?,?,?,?,?,?,?,?,?,?,?,?,?)", t, e.id(), e.labOrderId(), facilityId, e.resultVersionNo(), e.recordedBy(), e.calledPersonName(), e.calledPersonRole(), e.method(), ts(e.calledAt()), e.readBackConfirmed(), e.note(), ts(e.recordedAt()));
    }
    @Override public List<Escalation> escalations(String t, String order) {
        return jdbc.query("select id, lab_order_id, result_version_no, recorded_by_actor, called_person_name, called_person_role, method, called_at, read_back_confirmed, note, recorded_at from diagnostics.lab_critical_escalation where tenant_id = ? and lab_order_id = ? order by recorded_at, id",
                (rs, i) -> new Escalation(rs.getString(1), rs.getString(2), rs.getInt(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), inst(rs.getTimestamp(8)), rs.getBoolean(9), rs.getString(10), inst(rs.getTimestamp(11))), t, order);
    }

    // ---- radiology ----
    @Override public boolean markStudySigned(String t, String studyId, String actor, String kind, Instant at) {
        return jdbc.update("update diagnostics.radiology_study set signed_by_actor = ?, signer_kind = ?, signed_at = ? where tenant_id = ? and id = ? and signed_by_actor is null", actor, kind, ts(at), t, studyId) == 1;
    }
    @Override public Optional<SignedInfo> signedInfo(String t, String studyId) {
        return jdbc.query("select source, legacy_source, signed_by_actor, signer_kind, signed_at from diagnostics.radiology_study where tenant_id = ? and id = ?",
                (rs, i) -> new SignedInfo(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), inst(rs.getTimestamp(5))), t, studyId).stream().findFirst();
    }
}
