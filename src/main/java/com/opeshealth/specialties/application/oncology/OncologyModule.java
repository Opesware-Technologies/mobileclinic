package com.opeshealth.specialties.application.oncology;

import com.opeshealth.specialties.application.forms.SpecialtyModule;
import java.util.Set;

/** Module 28 oncology, chemotherapy & radiation oncology (blueprint 2.19 and the radiation-oncology forms of 2.14). D529-D530. */
public final class OncologyModule {
    private OncologyModule() {}

    public static final String TNM_STAGING = "tnm_staging";
    public static final String TUMOUR_BOARD_CASE_SUMMARY = "tumour_board_case_summary";
    public static final String BSA_CHEMOTHERAPY_DOSING_ADMINISTRATION = "bsa_chemotherapy_dosing_administration";
    public static final String CHEMOTHERAPY_TOXICITY_GRADING_CTCAE = "chemotherapy_toxicity_grading_ctcae";
    public static final String CHEMOTHERAPY_SPILL_CLEANUP_CHECKLIST = "chemotherapy_spill_cleanup_checklist";
    public static final String RADIATION_THERAPY_DOSIMETRY_PLAN = "radiation_therapy_dosimetry_plan";
    public static final String RADIOTHERAPY_DAILY_TREATMENT_RECORD = "radiotherapy_daily_treatment_record";

    public static final SpecialtyModule SPEC = new SpecialtyModule("oncology", "specialties.oncology_form_record",
            Set.of(TNM_STAGING, TUMOUR_BOARD_CASE_SUMMARY, BSA_CHEMOTHERAPY_DOSING_ADMINISTRATION, CHEMOTHERAPY_TOXICITY_GRADING_CTCAE, CHEMOTHERAPY_SPILL_CLEANUP_CHECKLIST, RADIATION_THERAPY_DOSIMETRY_PLAN, RADIOTHERAPY_DAILY_TREATMENT_RECORD), Set.of(CHEMOTHERAPY_SPILL_CLEANUP_CHECKLIST), true);
}
