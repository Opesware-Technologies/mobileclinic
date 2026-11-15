package com.opeshealth.hospital_operations.application;

import com.opeshealth.platform.domain.TenantContext;

/** Port to inpatient_acute's PUBLIC admission API (InpatientService.admit): the bed check-in does not duplicate any inpatient logic (D765). */
public interface AdmissionPort {
    record Admitted(String admissionId, String patientId, String wardId, String bedId) {}

    /** Admits the patient to the bed (bed becomes occupied, nothing else is decided here). Idempotent on {@code key} (the inpatient module's own idempotency). */
    Admitted admit(TenantContext ctx, String patientId, String bedId, String wardId, String provisionalDiagnosis, String key);
}
