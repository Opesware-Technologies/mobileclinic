package com.opeshealth.platform.domain;

import java.util.Optional;

/**
 * Per-tenant record-control gates (W3, owner answers Q-C11..Q-C14). Every gate is OFF until a named person signs and an admin turns it ON with a sign-off
 * reference and a policy version. The gate list is fixed; a gate defines no clinical value. "rule" is the owner question id.
 */
public enum W3Gate {
    LAB_RELEASE_WORKFLOW("lab_release_workflow", "Q-C11"),
    RADIOLOGY_SIGNED_REPORTS("radiology_signed_reports", "Q-C12"),
    INPATIENT_BED_CONTROLS("inpatient_bed_controls", "Q-C13"),
    CONSULTATION_RECORD_CONTROLS("consultation_record_controls", "Q-C14");

    private final String key;
    private final String rule;

    W3Gate(String key, String rule) { this.key = key; this.rule = rule; }

    public String key() { return key; }
    public String rule() { return rule; }

    public static Optional<W3Gate> fromKey(String key) {
        for (W3Gate g : values()) if (g.key.equals(key)) return Optional.of(g);
        return Optional.empty();
    }
}
