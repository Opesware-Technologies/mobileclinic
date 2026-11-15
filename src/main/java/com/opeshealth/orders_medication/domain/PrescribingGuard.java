package com.opeshealth.orders_medication.domain;

/**
 * PLACEHOLDER port for prescribing safety checks (maximum dose, minimum weight, allergy, interaction, renal adjustment). The TypeScript app has NONE
 * (BR-008/BR-009), so this module defines no rule: the owner's clinical lead must specify them (docs/CLINICAL_REVIEW_TODO.md). It is deliberately NOT wired
 * into any ordering, dispensing or API path and blocks nothing.
 */
public interface PrescribingGuard {
    /** The ONLY outcome: no safety guard exists. There is deliberately no ALLOWED outcome, so nothing can present this placeholder as an active safety guard (W1, D1013). */
    enum Outcome { NOT_CONFIGURED }

    /** @param reason human-readable explanation; for {@link Outcome#NOT_CONFIGURED} the fixed text {@link #NO_GUARD_REASON} */
    record Verdict(Outcome outcome, String reason) {}

    String NO_GUARD_REASON = "NOT_CONFIGURED: no prescribing safety guard is active; a clinician and a pharmacist must check dose, weight, allergy and interactions";

    /** A requested dose of {@code mg} for a patient weighing {@code weightKg} of the item {@code medicationId}. Any argument may be null/NaN: the default ignores them. */
    Verdict check(String medicationId, Double weightKg, Double mg);

    /** Fail-open by design (until a clinical owner defines rules): never blocks, but LOGS every call so the gap is visible in operations. */
    static PrescribingGuard noGuard() { return new LoggingNoGuard(); }
}
