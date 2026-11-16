package com.opeshealth.patient_access.infrastructure;

import com.opeshealth.patient_access.application.InsuranceRepository;
import com.opeshealth.patient_access.domain.InsurancePolicy;
import com.opeshealth.patient_access.domain.InsurancePolicy.CoverageLevel;
import com.opeshealth.patient_access.domain.InsurancePolicy.Provider;
import com.opeshealth.patient_access.domain.InsurancePolicy.Status;
import com.opeshealth.patient_access.domain.InsuranceVerification;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcInsuranceRepository implements InsuranceRepository {
    private static final String COLS = "id, facility_id, patient_id, provider, policy_number, group_number, expiry_date, coverage_level, status, last_verified_at, version";
    private final JdbcTemplate jdbc;

    public JdbcInsuranceRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void insertPolicy(String tenantId, InsurancePolicy p) {
        jdbc.update("insert into patient_access.insurance_policy (tenant_id, id, facility_id, patient_id, provider, policy_number, group_number, expiry_date, "
                        + "coverage_level, status, last_verified_at, version) values (?,?,?,?,?,?,?,?,?,?,?,?)",
                tenantId, p.id(), p.facilityId(), p.patientId(), p.provider().label(), p.policyNumber(), p.groupNumber(), java.sql.Date.valueOf(p.expiryDate()),
                p.coverageLevel().label(), p.status().db(), p.lastVerifiedAt() == null ? null : Timestamp.from(p.lastVerifiedAt()), p.version());
    }

    @Override
    public boolean policyExists(String tenantId, String patientId, String providerLabel, String policyNumber) {
        Integer n = jdbc.queryForObject("select count(*) from patient_access.insurance_policy where tenant_id = ? and patient_id = ? and provider = ? and policy_number = ?",
                Integer.class, tenantId, patientId, providerLabel, policyNumber);
        return n != null && n > 0;
    }

    @Override
    public boolean verificationExists(String tenantId, String id) {
        Integer n = jdbc.queryForObject("select count(*) from patient_access.insurance_verification where tenant_id = ? and id = ?", Integer.class, tenantId, id);
        return n != null && n > 0;
    }

    @Override
    public Optional<InsurancePolicy> findPolicy(String tenantId, String id) {
        return jdbc.query("select " + COLS + " from patient_access.insurance_policy where tenant_id = ? and id = ?", (rs, i) -> map(rs), tenantId, id).stream().findFirst();
    }

    @Override
    public List<InsurancePolicy> policiesOfPatient(String tenantId, String patientId) {
        return jdbc.query("select " + COLS + " from patient_access.insurance_policy where tenant_id = ? and patient_id = ? order by created_at desc, id",
                (rs, i) -> map(rs), tenantId, patientId);
    }

    @Override
    public com.opeshealth.patient_access.application.Paged<InsurancePolicy> policiesOfPatient(String tenantId, String patientId, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + ", created_at from patient_access.insurance_policy where tenant_id = ? and patient_id = ?");
        java.util.List<Object> args = new java.util.ArrayList<>(List.of(tenantId, patientId));
        if (cursor != null && !cursor.isBlank()) {
            String[] c = new String(java.util.Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            sql.append(" and (created_at, id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0])));
            args.add(c[1]);
        }
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<java.util.Map.Entry<InsurancePolicy, Instant>> rows = new java.util.ArrayList<>(jdbc.query(sql.toString(),
                (rs, i) -> java.util.Map.entry(map(rs), rs.getTimestamp("created_at").toInstant()), args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new java.util.ArrayList<>(rows.subList(0, limit));
            var last = rows.get(rows.size() - 1);
            next = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString((last.getValue() + "|" + last.getKey().id()).getBytes());
        }
        return new com.opeshealth.patient_access.application.Paged<>(rows.stream().map(java.util.Map.Entry::getKey).toList(), next);
    }

    @Override
    public com.opeshealth.patient_access.application.Paged<InsurancePolicy> policiesOfFacility(String tenantId, String facilityId, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + ", created_at from patient_access.insurance_policy where tenant_id = ?");
        java.util.List<Object> args = new java.util.ArrayList<>(List.of(tenantId));
        if (facilityId != null && !facilityId.isBlank()) { sql.append(" and facility_id = ?"); args.add(facilityId); }
        if (cursor != null && !cursor.isBlank()) {
            String[] c = new String(java.util.Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            sql.append(" and (created_at, id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0])));
            args.add(c[1]);
        }
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<java.util.Map.Entry<InsurancePolicy, Instant>> rows = new java.util.ArrayList<>(jdbc.query(sql.toString(),
                (rs, i) -> java.util.Map.entry(map(rs), rs.getTimestamp("created_at").toInstant()), args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new java.util.ArrayList<>(rows.subList(0, limit));
            var last = rows.get(rows.size() - 1);
            next = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString((last.getValue() + "|" + last.getKey().id()).getBytes());
        }
        return new com.opeshealth.patient_access.application.Paged<>(rows.stream().map(java.util.Map.Entry::getKey).toList(), next);
    }

    @Override
    public com.opeshealth.patient_access.application.Paged<InsuranceVerification> verificationsOfPolicy(String tenantId, String policyId, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select id, policy_id, verified_at, status, message, verified_by, is_offline_override from patient_access.insurance_verification "
                + "where tenant_id = ? and policy_id = ?");
        java.util.List<Object> args = new java.util.ArrayList<>(List.of(tenantId, policyId));
        if (cursor != null && !cursor.isBlank()) {
            String[] c = new String(java.util.Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            sql.append(" and (verified_at, id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0])));
            args.add(c[1]);
        }
        sql.append(" order by verified_at desc, id desc limit ?");
        args.add(limit + 1);
        List<InsuranceVerification> rows = new java.util.ArrayList<>(jdbc.query(sql.toString(),
                (rs, i) -> new InsuranceVerification(rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant(), InsuranceVerification.Result.fromDb(rs.getString(4)),
                        rs.getString(5), rs.getString(6), rs.getBoolean(7)), args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new java.util.ArrayList<>(rows.subList(0, limit));
            var last = rows.get(rows.size() - 1);
            next = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString((last.verifiedAt() + "|" + last.id()).getBytes());
        }
        return new com.opeshealth.patient_access.application.Paged<>(rows, next);
    }

    @Override
    public void markVerified(String tenantId, String policyId, Status status, Instant verifiedAt) {
        jdbc.update("update patient_access.insurance_policy set status = ?, last_verified_at = ?, version = version + 1, updated_at = now() where tenant_id = ? and id = ?",
                status.db(), Timestamp.from(verifiedAt), tenantId, policyId);
    }

    @Override
    public void insertVerification(String tenantId, String facilityId, InsuranceVerification v) {
        jdbc.update("insert into patient_access.insurance_verification (tenant_id, id, facility_id, policy_id, verified_at, status, message, verified_by, is_offline_override) "
                + "values (?,?,?,?,?,?,?,?,?)", tenantId, v.id(), facilityId, v.policyId(), Timestamp.from(v.verifiedAt()), v.status().db(), v.message(), v.verifiedBy(), v.offlineOverride());
    }

    @Override
    public List<InsuranceVerification> verificationsOfPolicy(String tenantId, String policyId) {
        return jdbc.query("select id, policy_id, verified_at, status, message, verified_by, is_offline_override from patient_access.insurance_verification "
                        + "where tenant_id = ? and policy_id = ? order by verified_at desc, id",
                (rs, i) -> new InsuranceVerification(rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant(), InsuranceVerification.Result.fromDb(rs.getString(4)),
                        rs.getString(5), rs.getString(6), rs.getBoolean(7)), tenantId, policyId);
    }

    private static InsurancePolicy map(ResultSet rs) throws SQLException {
        Timestamp lv = rs.getTimestamp("last_verified_at");
        return new InsurancePolicy(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), Provider.fromLabel(rs.getString("provider")),
                rs.getString("policy_number"), rs.getString("group_number"), rs.getDate("expiry_date").toLocalDate(), CoverageLevel.fromLabel(rs.getString("coverage_level")),
                Status.fromDb(rs.getString("status")), lv == null ? null : lv.toInstant(), rs.getLong("version"));
    }
}
