package com.opeshealth.specialties.application.behavioural;

import com.opeshealth.specialties.application.clinicforms.ClinicFormSpec;
import java.util.Map;
import java.util.Set;

/**
 * Module 32 behavioural health and psychiatry (blueprint 2.21). Placeholder roles (D37): write = clinician; read = admin|clinician.
 * CONFIDENTIAL (D539, HIV precedent D38): reads exclude platform staff; segregated psychotherapy notes are readable by clinicians only and are left out of lists for other roles. No rating-scale total (PHQ-9, GAD-7, MMSE) or risk level is computed (D537).
 */
public final class BehaviouralHealthForms {
    public static final ClinicFormSpec SPEC = new ClinicFormSpec("behavioural_health", "api.behavioural_health", "specialties.behavioural_health_form", "behavioural_health_form",
            Set.of("psychiatric_intake_evaluation", "standardised_rating_scale", "suicide_risk_assessment", "group_therapy_attendance_note", "segregated_psychotherapy_note", "involuntary_admission_detention", "mental_state_examination", "safety_plan"),
            Set.of(), Set.of("clinician"), Set.of("admin", "clinician"), Map.of("segregated_psychotherapy_note", Set.of("clinician")));

    private BehaviouralHealthForms() {}
}
