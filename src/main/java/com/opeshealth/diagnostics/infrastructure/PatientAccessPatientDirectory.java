package com.opeshealth.diagnostics.infrastructure;

import com.opeshealth.diagnostics.application.DiagnosticsException;
import com.opeshealth.diagnostics.application.PatientDirectory;
import com.opeshealth.patient_access.application.PatientAccessException;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.domain.TenantContext;
import java.util.Optional;

/** Adapter over the patient_access module's PUBLIC application API only (PatientService.summary). */
public class PatientAccessPatientDirectory implements PatientDirectory {
    private final PatientService patients;

    public PatientAccessPatientDirectory(PatientService patients) { this.patients = patients; }

    @Override
    public Optional<PatientSummary> find(TenantContext ctx, String patientId) {
        try {
            return patients.summary(ctx, patientId);
        } catch (PatientAccessException e) {
            throw switch (e.kind()) {
                case FACILITY_FORBIDDEN -> new DiagnosticsException(DiagnosticsException.Kind.FACILITY_FORBIDDEN, "facility not allowed");
                case FORBIDDEN -> new DiagnosticsException(DiagnosticsException.Kind.FORBIDDEN, "role not permitted");
                default -> new DiagnosticsException(DiagnosticsException.Kind.INVALID, e.getMessage());
            };
        }
    }
}
