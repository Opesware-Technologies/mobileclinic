package com.opeshealth.patient_engagement.application.messaging;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Port over the Health Chat disclosure log (patient_engagement.chat_disclosure, append-only). Every method runs inside the caller's tenant-scoped transaction.
 * One row per recipient per shared item ({@code itemType = conversation_context}, {@code itemId = null} when a patient chat carries no quoted item).
 */
public interface ChatDisclosures {
    String CONTEXT = "conversation_context";

    record Disclosure(String id, String facilityId, String conversationId, String messageId, String discloserActor, String discloserRole, String recipientActor,
                      String recipientRole, String patientId, String itemType, String itemId, String purposeCode, String purposeText, Instant sharedAt, Instant deliveredAt,
                      Instant firstViewedAt, Instant acknowledgedAt, String resolutionStatus, Instant resolvedAt, String resolvedBy, String resolutionNote) {}

    record Purpose(String code, String label, boolean requiresText, boolean active, int position) {}

    /** Report filter; every field optional. {@code from} inclusive, {@code to} exclusive. */
    record Filter(Instant from, Instant to, String discloserActor, String recipientActor, String practitioner, String patientId, String purposeCode, String status, java.util.Set<String> facilityScope) {}

    record Page(List<Disclosure> items, String nextCursor) {}

    void insert(String tenantId, Disclosure d);

    /** Open (or any) disclosures of one message. */
    List<Disclosure> forMessage(String tenantId, String messageId);

    int markDelivered(String tenantId, List<String> messageIds, String recipient, Instant at);

    int markViewed(String tenantId, String conversationId, String messageId, String recipient, Instant at);

    int markAcknowledged(String tenantId, String messageId, String recipient, Instant at);

    /** Through patient_engagement.chat_disclosure_resolve; {@code recipient} null = every recipient of the message. */
    int resolve(String tenantId, String messageId, String recipient, String status, String by, String note, Instant at);

    Page page(String tenantId, Filter f, String cursor, int limit);

    /** Tenant purpose list, ordered; empty = not configured (the built-in list applies). */
    List<Purpose> purposes(String tenantId);

    int purposesVersion(String tenantId);

    void replacePurposes(String tenantId, List<Purpose> purposes, int newVersion, String by, Instant at);

    record Position(Instant at, String id) {}

    Optional<Position> cursor(String tenantId);

    void saveCursor(String tenantId, Position p, Instant now);

    /**
     * Completed worklist items that came from chat messages, after {@code after} (platform outbox: outpatient_clinical.clinician_inbox_task.completed
     * with source chat_message, or worklist.item.completed with chatMessageIds). {@code status} is resolved (DONE) or not_needed (CANCELLED).
     */
    record Completion(Instant at, String eventId, List<String> messageIds, String actorId, String status) {}

    List<Completion> completionsAfter(String tenantId, Position after, int limit);
}
