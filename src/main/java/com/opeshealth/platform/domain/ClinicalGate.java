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
    PAEDIATRIC_AUTO_DOSE("paediatric_auto_dose", "BR-009"),
    // W4 trial-scope gates (D1100-D1104): features switched OFF for the trial; same sign-off reference + policy version + audit as the clinical gates above
    PREGNANCY_PROGRAMME("pregnancy_programme", "W4"),
    HIV_PROGRAMME("hiv_programme", "W4"),
    REMOTE_CONSULTATIONS("remote_consultations", "W4"),
    MESSAGING("messaging", "W4"),
    PARTNER_API_ACCESS("partner_api_access", "W4"),
    PATIENT_PORTAL_REAL_DATA("patient_portal_real_data", "W4"),
    PAYROLL("payroll", "W4"),
    RESEARCH_DATA("research_data", "W4"),
    E_SIGNATURE("e_signature", "W4"),
    CLINICAL_FORMS("clinical_forms", "W4"),
    CLINICAL_TERMINOLOGY("clinical_terminology", "W4"),
    WORKFLOW_RULES("workflow_rules", "W4"),
    // Published-standards pack (docs/CERTIFICATION_REGISTER.md): rules come from cited publications, certification status pending, so each gate stays OFF until signed
    CLINICAL_SCORES("clinical_scores", "STD-SCORES"),
    MEDICATION_SAFETY("medication_safety", "STD-MEDSAFE"),
    BLOOD_COMPATIBILITY("blood_compatibility", "STD-AABB");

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
