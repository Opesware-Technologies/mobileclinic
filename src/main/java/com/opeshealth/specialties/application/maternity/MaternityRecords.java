package com.opeshealth.specialties.application.maternity;

import com.opeshealth.platform.application.records.ClinicalRecordSpec;
import java.util.List;
import java.util.Set;

/**
 * Maternity, Obstetrics & Gynaecology (module 23), blueprint 2.8 (BUILDING). Typed pregnancy records stay in pregnancy-records (V7100). Partograph alert lines, ANC schedule and risk thresholds are NOT computed: answers are stored as entered. A PMTCT pair record may link the infant (linkedPatientId).
 * Feature flag {@code api.specialties} (existing, default OFF per tenant). Roles are D37 placeholders (read admin|clinician, write clinician) listed in docs/CLINICAL_REVIEW_TODO.md.
 */
public final class MaternityRecords {
    private MaternityRecords() {}

    public static final String FLAG = "api.specialties";

    public static final ClinicalRecordSpec FORM_RECORDS = new ClinicalRecordSpec("specialties.maternity_form_record", "maternity_form_record", "specialties.maternity_form_record",
            Set.of("anc_card", "birth_preparedness_plan", "partograph", "labour_delivery_record", "caesarean_checklist", "postnatal_care_mother", "pmtct_pair_register", "family_planning_log", "cervical_screening", "maternal_death_notification"),
            true, false, true,
            List.of(), Set.of(),
            Set.of("admin", "clinician"), Set.of("clinician"), null);
}
