package com.opeshealth.outpatient_clinical.infrastructure;

import com.opeshealth.outpatient_clinical.application.PatientDirectory;
import com.opeshealth.outpatient_clinical.application.OutpatientException;
import com.opeshealth.patient_access.application.PatientAccessException;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.domain.TenantContext;
import java.util.Optional;

/** Adapter: uses ONLY the patient_access module's public application API (PatientService.summary), never its tables or domain. */
public class PatientAccessPatientDirectory implements PatientDirectory {
    private final PatientService patients;

    public PatientAccessPatientDirectory(PatientService patients) { this.patients = patients; }

    @Override
    public Optional<PatientSummary> find(TenantContext ctx, String patientId) {
        try {
            // summaryJoined is non-transactional: a refusal inside a sync batch must not mark the batch rollback-only
            // (every outpatient service already runs inside a tenant-bound transaction)
            return patients.summaryJoined(ctx, patientId);
        } catch (PatientAccessException e) {
            // translate the other module's errors into this module's vocabulary
            throw switch (e.kind()) {
                case FACILITY_FORBIDDEN -> new OutpatientException(OutpatientException.Kind.FACILITY_FORBIDDEN, "facility not allowed");
                case FORBIDDEN -> new OutpatientException(OutpatientException.Kind.FORBIDDEN, "role not permitted");
                default -> new OutpatientException(OutpatientException.Kind.INVALID, e.getMessage());
            };
        }
    }

    @Override
    public Optional<com.opeshealth.patient_access.application.PatientDemographics> demographics(TenantContext ctx, String patientId) {
        try {
            return patients.demographicsJoined(ctx, patientId);
        } catch (PatientAccessException e) {
            throw switch (e.kind()) {
                case FACILITY_FORBIDDEN -> new OutpatientException(OutpatientException.Kind.FACILITY_FORBIDDEN, "facility not allowed");
                case FORBIDDEN -> new OutpatientException(OutpatientException.Kind.FORBIDDEN, "role not permitted");
                default -> new OutpatientException(OutpatientException.Kind.INVALID, e.getMessage());
            };
        }
    }
}
