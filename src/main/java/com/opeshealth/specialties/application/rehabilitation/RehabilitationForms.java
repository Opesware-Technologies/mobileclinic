package com.opeshealth.specialties.application.rehabilitation;

import com.opeshealth.specialties.application.clinicforms.ClinicFormSpec;
import java.util.Map;
import java.util.Set;

/**
 * Module 33, rehabilitation and physiotherapy (blueprint 2.25, rehab/physio forms only; the nutrition forms belong to module 34). Placeholder
 * roles (D37): write = clinician; read = admin|clinician. No scoring (ROM, strength, FIM) is computed: answers are stored as entered (D537).
 */
public final class RehabilitationForms {
    public static final ClinicFormSpec SPEC = new ClinicFormSpec("rehabilitation", "api.rehabilitation", "specialties.rehabilitation_form", "rehabilitation_form",
            Set.of("rom_muscle_strength_chart", "functional_independence_measure", "rehabilitation_progress", "limb_measurement_casting",
                    "prosthetic_fitting_delivery_signoff", "speech_language_assessment", "occupational_therapy_assessment"),
            Set.of(), Set.of("clinician"), Set.of("admin", "clinician"), Map.of());

    private RehabilitationForms() {}
}
