package com.opeshealth.patient_engagement.application.messaging;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Port for Health Chat file attachments; every method runs inside the caller's tenant-scoped transaction (forced RLS). Nothing is ever deleted. */
public interface ChatAttachmentRepository {
    /** Metadata only (bytes are read separately, after re-authorisation). {@code messageId} null = uploaded, not sent yet. */
    record Attachment(String id, String conversationId, String facilityId, String patientId, String uploaderActor, String uploaderName, String messageId, String kind,
                      String contentType, String fileName, int byteSize, String sha256, Integer width, Integer height, Instant uploadedAt) {}
    /** Tenant attachment policy; {@code version} 0 = never configured (defaults). */
    record Policy(int maxBytes, boolean imagesEnabled, boolean documentsEnabled, int maxPerMessage, boolean sharePatientData, boolean shareOther,
                  String updatedBy, Instant updatedAt, int version) {}

    void insert(String t, Attachment a, byte[] bytes, byte[] thumbnail);
    Optional<Attachment> find(String t, String id);
    Optional<byte[]> bytes(String t, String id);
    Optional<byte[]> thumbnail(String t, String id);
    /** Attachments of these messages, per message id, in upload order. */
    Map<String, List<Attachment>> byMessages(String t, List<String> messageIds);
    /** Binds unsent attachments to a message (only rows still unbound); returns the number bound. */
    int bind(String t, List<String> ids, String messageId, Instant at);
    Optional<Policy> policy(String t);
    void upsertPolicy(String t, Policy p);
}
