package com.opeshealth.specialties.application.nephrology;

import com.opeshealth.specialties.application.clinicforms.ClinicFormSpec;
import java.util.Map;
import java.util.Set;

/**
 * Module 29 nephrology, urology and dialysis (blueprint 2.18; transplant forms as plain records only). Placeholder roles (D37): write = clinician; read = admin|clinician.
 * The water quality log is facility-level (no patient). No water-quality limit, dry-weight rule, machine setting or compatibility rule is computed (D537).
 */
public final class NephrologyForms {
    public static final ClinicFormSpec SPEC = new ClinicFormSpec("nephrology", "api.nephrology", "specialties.nephrology_form", "nephrology_form",
            Set.of("dialysis_session_flow_sheet", "vascular_access_log", "dialysis_water_quality_log", "uroflowmetry_post_void_residual", "urinary_catheter_cauti_bundle", "kidney_transplant_compatibility_checklist", "post_transplant_follow_up"),
            Set.of("dialysis_water_quality_log"), Set.of("clinician"), Set.of("admin", "clinician"), Map.of());

    private NephrologyForms() {}
}
