package com.opeshealth.orders_medication.domain;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * G1 modules 8, 9 and 10 (D1330-D1345): typed records and clinic-authored catalogues. NOTHING here defines a dose, price, order-set content, interaction or threshold: catalogues start empty and
 * settings start UNSET. State and enum values are structural labels of the workflow only.
 */
public final class Ordering {
    private Ordering() {}

    public static final Set<String> ITEM_KINDS = Set.of("medication", "lab", "imaging", "procedure", "consult", "other");
    public static final Set<String> CHANNELS = Set.of("verbal", "telephone");
    public static final Set<String> RECON_CONTEXTS = Set.of("outpatient", "admission", "transfer", "discharge");
    public static final Set<String> RECON_SOURCES = Set.of("patient_reported", "prescription", "pharmacy_record", "other");
    public static final Set<String> RECON_DECISIONS = Set.of("unreviewed", "continue", "stop", "change");
    public static final Set<String> REFILL_KINDS = Set.of("refill", "renewal");
    public static final Set<String> CDS_KINDS = Set.of("drug_drug", "drug_allergy", "drug_condition", "critical_value", "preventive_reminder");
    public static final Set<String> SEVERITIES = Set.of("info", "warning", "critical");
    public static final Set<String> SETTING_KEYS = Set.of("verbal_order_cosign_hours", "refill_request_expiry_days");

    public record Item(String kind, String reference, String label, String note) {}

    /** status: draft | active | retired. */
    public record OrderSet(String id, String facilityId, String name, String description, String status, List<Item> items, int contentRev, String createdBy, String updatedBy, Instant createdAt,
                           Instant updatedAt, long version) {}

    /** state: recorded | cosigned | rejected. */
    public record VerbalOrder(String id, String facilityId, String patientId, String encounterId, String channel, String orderText, String prescriberId, String recordedBy, boolean readBack, String state,
                              String decidedBy, Instant decidedAt, String rejectReason, Instant createdAt, Instant updatedAt, long version) {}

    public record ReconLine(String medicationName, String dose, String frequency, String source, String decision, String note) {}

    /** state: draft | completed. */
    public record Reconciliation(String id, String facilityId, String patientId, String encounterId, String context, String state, List<ReconLine> lines, String completedBy, Instant completedAt,
                                 String createdBy, Instant createdAt, Instant updatedAt, long version) {}

    /** state: requested | approved | denied. */
    public record RefillRequest(String id, String facilityId, String patientId, String prescriptionOrderId, String medicationName, String kind, String note, String state, String requestedBy,
                                String decidedBy, Instant decidedAt, String denyReason, Instant createdAt, Instant updatedAt, long version) {}

    /** status: draft | active | retired. A null param value is UNSET. */
    public record CdsRule(String id, String facilityId, String kind, String name, String severity, String message, Map<String, String> params, String status, int contentRev, String createdBy,
                          String updatedBy, Instant createdAt, Instant updatedAt, long version) {}

    public record Setting(String key, int valueInt, String setBy, Instant updatedAt, long version) {}
}
