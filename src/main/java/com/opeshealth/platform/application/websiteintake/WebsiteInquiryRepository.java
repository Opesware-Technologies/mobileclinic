package com.opeshealth.platform.application.websiteintake;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * platform.website_inquiry (V60723). {@link #insert} runs in its own transaction with the public scope (app.website_intake = 'public');
 * {@link #recordNotification} in its own transaction with the mailer scope; the operator methods join the caller's transaction after
 * {@link #bindPlatformActor}.
 */
public interface WebsiteInquiryRepository {
    record Inquiry(String id, String referenceCode, String kind, String fullName, String email, String organization, String facilityType, String message,
                   Map<String, Object> details, String status, Instant createdAt, String handledBy, Instant handledAt, String notifyStatus, int notifyAttempts,
                   long version) {}

    /** Stores a NEW submission (notify PENDING). A reference-code collision surfaces as a DuplicateKeyException. */
    void insert(Inquiry inquiry, String submitterHash);

    /** Records the outcome of the e-mail notification (SENT / FAILED / SKIPPED) after the given number of attempts. */
    void recordNotification(String id, String notifyStatus, int attempts, Instant at);

    /** Records the outcome of the submitter acknowledgement (SENT / FAILED / SKIPPED / LIMITED) after the given number of attempts (V60820). */
    void recordAcknowledgement(String id, String ackStatus, int attempts, Instant at);

    void bindPlatformActor(String actorId);

    List<Inquiry> list(String status, String kind, int offset, int limit);

    Optional<Inquiry> lock(String id);

    boolean markHandled(String id, String actorId, Instant at, long expectedVersion);
}
