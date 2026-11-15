package com.opeshealth.specialties.application.cardiology;

import com.opeshealth.specialties.application.clinicforms.ClinicFormSpec;
import java.util.Map;
import java.util.Set;

/**
 * Module 30 cardiology and pulmonology clinic follow-up (blueprint 2.16, clinic parts only). Placeholder roles (D37): write = clinician; read = admin|clinician.
 * ECG/Holter, echo/stress, spirometry and catheterisation are procedures/functional tests of module 15 and are NOT accepted here. No INR target range or dose rule exists (D537).
 */
public final class CardiologyForms {
    public static final ClinicFormSpec SPEC = new ClinicFormSpec("cardiology", "api.cardiology", "specialties.cardiology_form", "cardiology_form",
            Set.of("anticoagulation_inr_monitoring", "cardiac_rehabilitation_session"),
            Set.of(), Set.of("clinician"), Set.of("admin", "clinician"), Map.of());

    private CardiologyForms() {}
}
