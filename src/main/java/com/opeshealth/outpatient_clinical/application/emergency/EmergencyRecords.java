package com.opeshealth.outpatient_clinical.application.emergency;

import com.opeshealth.platform.application.records.ClinicalRecordSpec;
import java.util.List;
import java.util.Set;

/**
 * Emergency Department records (module 20) (Pass 11a, D517). Blueprint 2.4 (ED parts) and section 13.2. The blueprint names the forms but lists no fields, so each form is a generic record
 * (kind + JSON-object answers validated for shape only). Feature flag {@code api.emergency} (default OFF). Roles are D37 placeholders.
 * Triage acuity is NOT reimplemented: the triage step reuses module 5 (outpatient_clinical TriageService/encounters). An ED visit follows the Part 3 flow arrival -> triage -> bay -> treatment -> disposition (discharge|admit|theatre|transfer|death, with time). Pre-hospital ePCR belongs to module 67 and is not here.
 */
public final class EmergencyRecords {
    private EmergencyRecords() {}

    public static final String FLAG = "api.emergency";

    /** Emergency department form records (2.4, ED parts; triage form excluded: module 5). */
    public static final ClinicalRecordSpec FORM_RECORDS = new ClinicalRecordSpec("outpatient_clinical.emergency_form_record", "emergency_form_record", "outpatient_clinical.emergency_form_record",
            Set.of("trauma_resuscitation_flow_sheet", "sepsis_screening", "code_blue_cpr_record", "rapid_response_call", "restraint_seclusion_log", "elopement_risk_incident", "mci_triage_tag", "ambulance_handover"),
            true, false, false,
            List.of(), Set.of(),
            Set.of("admin", "clinician"), Set.of("clinician"), null);
    /** Emergency department visit (arrival to disposition), forward-only flow from blueprint Part 3 module 20 / 13.2. */
    public static final ClinicalRecordSpec VISITS = new ClinicalRecordSpec("outpatient_clinical.emergency_visit", "emergency_visit", "outpatient_clinical.emergency_visit",
            Set.of("emergency_visit"),
            true, false, false,
            List.of("arrival", "triage", "bay", "treatment", "disposition"), Set.of("discharge", "admit", "theatre", "transfer", "death"),
            Set.of("admin", "clinician", "triage_nurse"), Set.of("clinician"), "CREATE_ENCOUNTER");   // nurse audit: the triage nurse reads the ED tracking board (list and one visit); create and transition stay clinician
}
