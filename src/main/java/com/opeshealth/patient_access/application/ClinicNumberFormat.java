package com.opeshealth.patient_access.application;

import java.time.Clock;
import java.time.Year;

/**
 * Display clinic number: {@code <prefix>-<year>-0<n>} (TypeScript: {@code 'MC-2026-0' + (patients.length + 85)}, BR-004).
 * Prefix and first value are CONFIGURABLE PLACEHOLDERS (docs/CLINICAL_REVIEW_TODO.md); defaults reproduce the legacy format.
 * The legacy year was hard-coded to 2026; here it comes from the clock.
 */
public record ClinicNumberFormat(String prefix, long start, Clock clock) {
    public static ClinicNumberFormat legacy(Clock clock) { return new ClinicNumberFormat("MC", 85, clock); }

    public String format(long n) {
        return prefix + "-" + Year.now(clock).getValue() + "-0" + n;
    }
}
