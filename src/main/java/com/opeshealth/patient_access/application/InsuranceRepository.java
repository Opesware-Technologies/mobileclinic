package com.opeshealth.patient_access.application;

import com.opeshealth.patient_access.domain.InsurancePolicy;
import com.opeshealth.patient_access.domain.InsuranceVerification;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Port; runs inside the service's tenant-scoped transaction. */
public interface InsuranceRepository {
    void insertPolicy(String tenantId, InsurancePolicy p);
    boolean policyExists(String tenantId, String patientId, String providerLabel, String policyNumber);
    boolean verificationExists(String tenantId, String id);
    Optional<InsurancePolicy> findPolicy(String tenantId, String id);
    List<InsurancePolicy> policiesOfPatient(String tenantId, String patientId);
    Paged<InsurancePolicy> policiesOfPatient(String tenantId, String patientId, String cursor, int limit);
    Paged<InsurancePolicy> policiesOfFacility(String tenantId, String facilityId, String cursor, int limit);
    /** Sets status and last_verified_at (nullable = unchanged) with a version bump. */
    void markVerified(String tenantId, String policyId, InsurancePolicy.Status status, Instant verifiedAt);
    void insertVerification(String tenantId, String facilityId, InsuranceVerification v);
    List<InsuranceVerification> verificationsOfPolicy(String tenantId, String policyId);
    Paged<InsuranceVerification> verificationsOfPolicy(String tenantId, String policyId, String cursor, int limit);
}
