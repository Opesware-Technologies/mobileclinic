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
    public Optional<InsurancePolicy> findPolicy(String tenantId, String id) {
        return jdbc.query("select " + COLS + " from patient_access.insurance_policy where tenant_id = ? and id = ?", (rs, i) -> map(rs), tenantId, id).stream().findFirst();
    }

    @Override
    public List<InsurancePolicy> policiesOfPatient(String tenantId, String patientId) {
        return jdbc.query("select " + COLS + " from patient_access.insurance_policy where tenant_id = ? and patient_id = ? order by created_at desc, id",
                (rs, i) -> map(rs), tenantId, patientId);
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
