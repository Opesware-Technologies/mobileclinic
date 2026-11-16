package com.opeshealth.orders_medication.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/** eMAR value types (module 19). Pure domain: no framework or I/O. */
public final class Emar {
    private Emar() {}

    /** Reason codes for hold / refuse / omit (clinic-visible fixed vocabulary; free text goes in the note). */
    public static final Set<String> REASONS = Set.of("clinical_hold", "patient_npo", "adverse_reaction_suspected", "patient_refused", "drug_unavailable", "patient_off_unit", "other");
    public static final Set<String> NOT_GIVEN = Set.of("held", "refused", "omitted");
    /** Defaults when a clinic has not configured windows: CMS 42 CFR 482.23(c) / ISMP timing guidelines: 60 min, time-critical 30 min. */
    public static final int DEFAULT_WINDOW_MIN = 60;
    public static final int DEFAULT_TIME_CRITICAL_WINDOW_MIN = 30;

    /** ISMP List of High-Alert Medications in Acute Care Settings (2024), drug CLASS level. Importable into the clinic's data; the clinic may add or remove entries. */
    public static final String ISMP_SOURCE = "ISMP List of High-Alert Medications in Acute Care Settings (2024)";
    public static final List<String> ISMP_CLASSES = List.of("adrenergic agonists, IV", "adrenergic antagonists, IV", "anesthetic agents, general, inhaled and IV", "antiarrhythmics, IV", "antithrombotic agents",
            "cardioplegic solutions", "chemotherapeutic agents, parenteral and oral", "dextrose, hypertonic (>=20%)", "dialysis solutions", "epidural or intrathecal medications", "inotropic medications, IV",
            "insulin, subcutaneous and IV", "liposomal forms of drugs", "moderate sedation agents, IV", "moderate sedation agents, oral, for children", "narcotics/opioids", "neuromuscular blocking agents",
            "parenteral nutrition preparations", "radiocontrast agents, IV", "sodium chloride for injection, hypertonic (>0.9%)", "sterile water for injection, inhalation and irrigation (>=100 mL)",
            "sulfonylurea hypoglycemics, oral", "magnesium sulfate injection", "potassium chloride for injection concentrate", "potassium phosphates injection", "oxytocin, IV", "methotrexate, oral, non-oncologic use",
            "promethazine, IV", "vasopressin, IV or intraosseous", "colchicine injection", "epinephrine, subcutaneous", "nitroprusside sodium for injection", "heparin", "warfarin");

    public record Config(long version, int windowMinutes, int timeCriticalWindowMinutes, boolean configured, String updatedBy, Instant updatedAt) {}

    public record HighAlert(String drugKey, String label, String source, String createdBy, Instant createdAt) {}

    public record Order(String id, String facilityId, String patientId, String drugCode, String drugName, String drugClass, BigDecimal doseValue, String doseUnit, String route, boolean timeCritical, String orderedBy, Instant createdAt) {}

    public record Administration(String id, String orderId, String facilityId, String patientId, Instant scheduledAt, String status, String reasonCode, String reasonNote,
                                 Instant administeredAt, String administeredBy, String secondChecker, Boolean withinWindow, String lateReason) {}
}
