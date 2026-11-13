package com.opeshealth.outpatient_clinical.domain;

/**
 * Vital signs as captured at triage (TypeScript {@code VitalSigns}). A {@code null} value means "not recorded".
 *
 * <p>FAITHFUL-PORT NOTE: the TypeScript rules test values for JavaScript truthiness, so {@code 0} behaves like "not recorded"
 * ({@link #has(Double)}). That is reproduced exactly and listed for clinical review (a recorded 0 is physiologically implausible
 * for these measurements but is silently ignored).
 */
public record Vitals(Double systolicBp, Double heartRate, Double respiratoryRate, Double temperatureC, Double spO2Percent, Double bloodGlucoseMgDl) {

    /** JavaScript truthiness for a number: not null, not 0, not NaN. */
    public static boolean has(Double v) {
        return v != null && v != 0.0 && !v.isNaN();
    }
}
