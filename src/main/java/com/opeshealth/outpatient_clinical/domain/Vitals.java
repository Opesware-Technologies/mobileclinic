package com.opeshealth.outpatient_clinical.domain;

/**
 * Vital signs as captured at triage (TypeScript {@code VitalSigns}). A {@code null} value means "not recorded".
 *
 * <p>W1 (D1006): zero and "not recorded" are different. The TypeScript truthiness behaviour (0 ignored) is deliberately NOT kept; the rule thresholds are applied to a recorded 0.
 */
public record Vitals(Double systolicBp, Double heartRate, Double respiratoryRate, Double temperatureC, Double spO2Percent, Double bloodGlucoseMgDl) {

    /** A value is recorded when it is not null and not NaN. A recorded 0 IS recorded (W1, D1006); the TypeScript truthiness quirk that ignored it is not kept. */
    public static boolean has(Double v) {
        return v != null && !v.isNaN();
    }
}
