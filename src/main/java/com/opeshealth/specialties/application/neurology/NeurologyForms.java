package com.opeshealth.specialties.application.neurology;

import com.opeshealth.specialties.application.clinicforms.ClinicFormSpec;
import java.util.Map;
import java.util.Set;

/**
 * Module 31 neurology, sleep medicine and genetics (blueprint 2.20). Placeholder roles (D37): write = clinician; read = admin|clinician.
 * No scale total (Epworth, ISI, NIHSS) is computed: item answers are stored as entered (D537).
 */
public final class NeurologyForms {
    public static final ClinicFormSpec SPEC = new ClinicFormSpec("neurology", "api.neurology", "specialties.neurology_form", "neurology_form",
            Set.of("eeg_interpretation", "emg_nerve_conduction", "polysomnography_cpap_titration", "epworth_sleepiness_scale", "insomnia_severity_index", "nihss", "seizure_chart", "family_pedigree_chart", "genetic_counselling_wgs_consent"),
            Set.of(), Set.of("clinician"), Set.of("admin", "clinician"), Map.of());

    private NeurologyForms() {}
}
