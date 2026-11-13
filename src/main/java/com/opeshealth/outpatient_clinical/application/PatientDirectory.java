package com.opeshealth.outpatient_clinical.application;

import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.domain.TenantContext;
import java.util.Optional;

/** Port to the patient_access module's PUBLIC API (never its tables or domain): the patient a clinical record is about, if the caller may see them. */
public interface PatientDirectory {
    Optional<PatientSummary> find(TenantContext ctx, String patientId);
}
