package com.opeshealth.platform.application.mail;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * platform.email_log (V60820): every e-mail the application sends, with the exact rendered HTML and text. {@link #insert} and {@link #recordOutcome} run in
 * their own transaction with the writer scope (app.email_log = 'writer'); the operator reads join the caller's transaction after {@link #bindPlatformActor}.
 */
public interface EmailLogRepository {
    record Entry(String id, Instant createdAt, String kind, String recipient, String cc, String bcc, String replyTo, String subject, String htmlBody, String textBody,
                 String language, String relatedRef, String status, int attempts, String lastError, Instant sentAt) {}

    void insert(Entry e);

    void recordOutcome(String id, String status, int attempts, String lastError, Instant sentAt);

    void bindPlatformActor(String actorId);

    /** Newest first, WITHOUT bodies (htmlBody / textBody null). {@code q} matches recipient, subject or related reference (case-insensitive). */
    List<Entry> list(String kind, String status, String q, int offset, int limit);

    Optional<Entry> find(String id);
}
