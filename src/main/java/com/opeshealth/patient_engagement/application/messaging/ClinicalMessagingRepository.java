package com.opeshealth.patient_engagement.application.messaging;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port; every method runs inside the caller's tenant-scoped transaction (RLS). Nothing is ever deleted. */
public interface ClinicalMessagingRepository {
    record Conversation(String id, String facilityId, String kind, String title, String patientId, String encounterId, String department, String contextKey,
                        String createdBy, Instant createdAt, Instant lastMessageAt, int version) {}
    /** {@code historyFrom}: null = the member sees the whole history; otherwise only messages sent at/after it (joined without history). */
    record Member(String actorId, String displayName, Instant joinedAt, String joinedReason, boolean muted, Instant historyFrom) {
        public boolean sees(Message m) { return historyFrom == null || !m.sentAt().isBefore(historyFrom); }
    }
    /** Emergency access record (append-only). */
    record BreakGlass(String id, String conversationId, String facilityId, String patientId, String actorId, String actorRoles, String purpose, Instant accessedAt) {}
    record ItemRef(int position, String type, String id, String version, String label) {}
    record Message(String id, String conversationId, String facilityId, long seq, String senderActor, String senderName, String kind, String body, String priority,
                   String template, String structuredJson, boolean requiresAck, Instant sentAt, Instant escalateAt, Instant escalatedAt, String escalationId,
                   String chartedNoteId, String chartedBy, Instant chartedAt, List<ItemRef> items) {}
    record Receipt(String messageId, String actorId, Instant readAt, Instant ackAt, String ackName) {}
    /** A conversation row for the list, with the caller's unread count and mute state. */
    record Summary(Conversation conversation, int unread, int unreadUrgent, boolean muted, String lastSenderName, String lastPriority) {}
    record Settings(Integer urgentEscalateMinutes, Integer statEscalateMinutes, String updatedBy, Instant updatedAt, int version, boolean chatAckCountsAsResultAck) {
        public Settings(Integer urgentEscalateMinutes, Integer statEscalateMinutes, String updatedBy, Instant updatedAt, int version) {
            this(urgentEscalateMinutes, statEscalateMinutes, updatedBy, updatedAt, version, true);   // default: a chat ack counts as the result ack (wave 6 decision)
        }
    }
    record Page<T>(List<T> items, String nextCursor) {}

    void insertConversation(String t, Conversation c, List<Member> members);
    Optional<Conversation> findConversation(String t, String id);
    Optional<Conversation> findByContext(String t, String contextKey);
    List<Member> members(String t, String conversationId);
    void addMember(String t, String conversationId, Member m);
    boolean bumpVersion(String t, String conversationId, int expected);
    boolean setMuted(String t, String conversationId, String actorId, boolean muted);
    Page<Summary> conversations(String t, String actorId, Set<String> facilityScope, String cursor, int limit);

    default void insertMessage(String t, Message m) { insertMessage(t, m, 0); }
    /** {@code attachmentCount}: files bound to the message in the same transaction (a message may consist of files only). */
    void insertMessage(String t, Message m, int attachmentCount);
    Optional<Message> findMessage(String t, String id);
    void insertBreakGlass(String t, BreakGlass b);

    /** Newest first, hidden-for-actor and messages before the actor's {@code historyFrom} excluded; {@code beforeSeq} pages backwards, {@code afterSeq} returns only newer (polling). */
    List<Message> messages(String t, String conversationId, String actorId, Long beforeSeq, Long afterSeq, int limit);
    List<Receipt> receipts(String t, List<String> messageIds);
    int markRead(String t, String conversationId, String actorId, Instant at);
    boolean acknowledge(String t, String messageId, String actorId, String name, Instant at);
    void hide(String t, String messageId, String actorId, Instant at);
    boolean markCharted(String t, String messageId, String noteId, String by, Instant at);
    void clearEscalation(String t, String messageId);

    /** Messages whose escalation time has passed, not yet escalated, and acknowledged by nobody (oldest first). CLAIMS them: rows are locked FOR UPDATE SKIP LOCKED
     *  until the caller's transaction ends, so concurrent sweeps (several instances) never pick the same message. Must run inside a transaction. */
    List<Message> dueForEscalation(String t, Instant now, int limit);
    void markEscalated(String t, String messageId, String escalationId, Instant at);

    Optional<Settings> settings(String t);
    void upsertSettings(String t, Settings s);
}
