package com.opeshealth.inpatient_acute.application.nursing;

import com.opeshealth.platform.application.records.ClinicalRecordSpec;
import java.util.List;
import java.util.Set;

/**
 * Nursing Station & eMAR (module 19), blueprint 2.5 (BUILDING, no TypeScript). The blueprint names the forms but lists no fields, so each is a generic record (kind + JSON-object answers, shape only). Braden, Morse, GCS, pain, VTE and high-alert rules are NOT computed or enforced: answers are stored as entered. NEWS2 stays typed (News2Service), the 24-hour ICU sheet is module 21.
 * Feature flag {@code api.inpatient_acute} (existing, default OFF per tenant). Roles are D37 placeholders (read admin|clinician|triage_nurse, write clinician|triage_nurse; nurse audit) listed in docs/CLINICAL_REVIEW_TODO.md.
 */
public final class NursingRecords {
    private NursingRecords() {}

    public static final String FLAG = "api.inpatient_acute";

    public static final ClinicalRecordSpec FORM_RECORDS = new ClinicalRecordSpec("inpatient_acute.nursing_form_record", "nursing_form_record", "inpatient_acute.nursing_form_record",
            Set.of("inpatient_admission_assessment", "nursing_care_plan", "sbar_handover", "intake_output_chart", "blood_glucose_insulin_chart", "iv_infusion_cannula_chart", "patient_education_record", "discharge_planning_checklist", "inpatient_discharge_summary", "braden_scale", "morse_fall_risk", "neuro_observation_gcs", "pain_assessment", "vte_risk_assessment", "pressure_injury_wound", "medication_administration_record", "controlled_substance_count_log", "high_alert_double_check", "blood_transfusion_monitoring"),
            true, false, false,
            List.of(), Set.of(),
            Set.of("admin", "clinician", "triage_nurse", "ward_nurse"), Set.of("clinician", "triage_nurse", "ward_nurse"), null);   // feat/rbac-tightening: + ward_nurse;   // nurse audit: fluid balance, care plans, Braden, Morse etc. are nursing documentation, so the triage nurse reads and writes them
}
