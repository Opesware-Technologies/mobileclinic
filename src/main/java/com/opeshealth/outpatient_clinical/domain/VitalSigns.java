package com.opeshealth.outpatient_clinical.domain;

/** Vital signs as recorded (TypeScript {@code VitalSigns}); {@code null} = not recorded. Values must be non-negative; clinical ranges are rules, not constraints. */
public record VitalSigns(Double systolicBp, Double diastolicBp, Double heartRate, Double respiratoryRate, Double temperatureC, Double spO2Percent,
                         Double bloodGlucoseMgDl, Double weightKg) {

    public VitalSigns {
        for (Double v : new Double[] {systolicBp, diastolicBp, heartRate, respiratoryRate, temperatureC, spO2Percent, bloodGlucoseMgDl, weightKg}) {
            if (v != null && (v < 0 || v.isNaN() || v.isInfinite())) throw new ClinicalValidationException("vital signs must be non-negative numbers");
        }
    }

    public static VitalSigns none() { return new VitalSigns(null, null, null, null, null, null, null, null); }

    public boolean isEmpty() {
        return systolicBp == null && diastolicBp == null && heartRate == null && respiratoryRate == null && temperatureC == null && spO2Percent == null
                && bloodGlucoseMgDl == null && weightKg == null;
    }

    /** The inputs the clinical rules read (BR-001/BR-002). */
    public Vitals forRules() { return new Vitals(systolicBp, heartRate, respiratoryRate, temperatureC, spO2Percent, bloodGlucoseMgDl); }
}
