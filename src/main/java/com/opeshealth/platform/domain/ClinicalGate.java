package com.opeshealth.platform.domain;

import java.util.Optional;

/**
 * Per-tenant clinical logic gates (W1, owner answers Q-C1..Q-C7). Every gate is OFF until a named person signs and an admin turns it ON with a sign-off
 * reference and a policy version. The gate list is fixed; a gate defines no clinical value.
 */
public enum ClinicalGate {
    TRIAGE_SCORING("triage_scoring", "BR-001"),
    DECISION_SUPPORT_ALERTS("decision_support_alerts", "BR-002"),
    NEWS2_SCORING("news2_scoring", "BR-003"),
    DOSING_SUGGESTIONS("dosing_suggestions", "BR-008"),
    PAEDIATRIC_AUTO_DOSE("paediatric_auto_dose", "BR-009");

    private final String key;
    private final String rule;

    ClinicalGate(String key, String rule) { this.key = key; this.rule = rule; }

    public String key() { return key; }
    public String rule() { return rule; }

    public static Optional<ClinicalGate> fromKey(String key) {
        for (ClinicalGate g : values()) if (g.key.equals(key)) return Optional.of(g);
        return Optional.empty();
    }
}
