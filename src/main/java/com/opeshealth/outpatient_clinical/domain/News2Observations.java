package com.opeshealth.outpatient_clinical.domain;

import java.util.Set;

/**
 * The NEWS2 inputs a nurse records at triage beside the measured vitals (C-10): consciousness on the ACVPU scale (C = new confusion), whether the patient is on
 * supplemental oxygen (with the device and flow when on oxygen), the SpO2 scale the clinician chose (never defaulted) and the pregnancy status as recorded (never inferred).
 * Any of them may be null: NEWS2 is then not computed and the reason is stored, a missing value is never assumed normal.
 */
public record News2Observations(String consciousness, Boolean onSupplementalO2, String o2Device, Double o2FlowLPerMin, String spo2Scale, String pregnancyStatus) {
    public static final Set<String> CONSCIOUSNESS = Set.of("A", "C", "V", "P", "U");
    public static final Set<String> O2_DEVICES = Set.of("nasal_cannula", "simple_mask", "venturi_mask", "non_rebreather", "high_flow", "other");
    public static final Set<String> SPO2_SCALES = Set.of("SCALE_1", "SCALE_2");
    public static final Set<String> PREGNANCY = Set.of("PREGNANT", "NOT_PREGNANT");

    public News2Observations {
        if (consciousness != null && !CONSCIOUSNESS.contains(consciousness)) throw new ClinicalValidationException("consciousness must be one of A, C, V, P, U (ACVPU)");
        if (o2Device != null && !O2_DEVICES.contains(o2Device)) throw new ClinicalValidationException("o2Device must be one of " + O2_DEVICES);
        if (o2FlowLPerMin != null && (o2FlowLPerMin.isNaN() || o2FlowLPerMin.isInfinite() || o2FlowLPerMin < 0 || o2FlowLPerMin > 100))
            throw new ClinicalValidationException("o2FlowLPerMin must be between 0 and 100");
        if (!Boolean.TRUE.equals(onSupplementalO2) && (o2Device != null || o2FlowLPerMin != null))
            throw new ClinicalValidationException("o2Device and o2FlowLPerMin are recorded only when onSupplementalO2 is true");
        if (spo2Scale != null && !SPO2_SCALES.contains(spo2Scale)) throw new ClinicalValidationException("spo2Scale must be SCALE_1 or SCALE_2");
        if (pregnancyStatus != null && !PREGNANCY.contains(pregnancyStatus)) throw new ClinicalValidationException("pregnancyStatus must be PREGNANT or NOT_PREGNANT");
    }
}
