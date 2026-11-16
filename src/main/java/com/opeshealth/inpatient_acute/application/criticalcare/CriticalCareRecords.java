package com.opeshealth.inpatient_acute.application.criticalcare;

import com.opeshealth.platform.application.records.ClinicalRecordSpec;
import java.util.List;
import java.util.Set;

/**
 * Critical Care & Tele-ICU (module 21), blueprint 2.6 (BUILDING). SOFA, APACHE II, RASS and CAM-ICU are stored as entered by staff: NO score is computed and no escalation is triggered (clinical formulas are in docs/CLINICAL_REVIEW_TODO.md). The 24-hour ICU flowsheet stays typed (icu_flowsheet, V6250); NICU forms are module 24.
 * Feature flag {@code api.inpatient_acute} (existing, default OFF per tenant). Roles are D37 placeholders (read admin|clinician, write clinician) listed in docs/CLINICAL_REVIEW_TODO.md.
 */
public final class CriticalCareRecords {
    private CriticalCareRecords() {}

    public static final String FLAG = "api.inpatient_acute";

    public static final ClinicalRecordSpec FORM_RECORDS = new ClinicalRecordSpec("inpatient_acute.critical_care_form_record", "critical_care_form_record", "inpatient_acute.critical_care_form_record",
            Set.of("sofa_apache_score_sheet", "sedation_delirium_chart", "ventilator_weaning_flow_sheet", "abg_log", "central_arterial_line_record", "tele_icu_escalation_log", "icu_admission_discharge_criteria"),
            true, false, false,
            List.of(), Set.of(),
            Set.of("admin", "clinician"), Set.of("clinician"), null);
}
