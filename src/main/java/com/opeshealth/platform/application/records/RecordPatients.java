package com.opeshealth.platform.application.records;

import com.opeshealth.platform.domain.TenantContext;
import java.util.Optional;

/** Resolves a patient through the owning module's PatientDirectory port onto patient_access (never its tables). */
@FunctionalInterface
public interface RecordPatients {
    record Located(String id, String facilityId) {}

    Optional<Located> find(TenantContext ctx, String patientId);
}
