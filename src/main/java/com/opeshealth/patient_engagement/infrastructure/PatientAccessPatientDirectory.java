package com.opeshealth.patient_engagement.infrastructure;

import com.opeshealth.patient_engagement.application.EngagementException;
import com.opeshealth.patient_engagement.application.PatientDirectory;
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
                case FACILITY_FORBIDDEN -> new EngagementException(EngagementException.Kind.FACILITY_FORBIDDEN, "facility not allowed");
                case FORBIDDEN -> new EngagementException(EngagementException.Kind.FORBIDDEN, "role not permitted");
                default -> new EngagementException(EngagementException.Kind.INVALID, e.getMessage());
            };
        }
    }
}
