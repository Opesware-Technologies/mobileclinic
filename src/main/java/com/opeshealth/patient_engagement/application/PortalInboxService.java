package com.opeshealth.patient_engagement.application;

import com.opeshealth.patient_engagement.application.EngagementException.Kind;
import com.opeshealth.patient_engagement.application.messaging.QuotedItems;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Patient portal inbox (role patient; scoped by the patient_access portal link, D421): the notifications sent to the patient (sms_log; the destination number is
 * never echoed) and secure messages with the clinic. Staff (admin, clinician) read the clinic inbox of THEIR facilities and reply. Every send is idempotent, audited and published
 * to the outbox. Another patient's id (same tenant) answers 404.
 */
public class PortalInboxService {
    public static final Set<String> PORTAL_ROLES = Set.of("patient");
    public static final Set<String> STAFF_ROLES = Set.of("admin", "clinician");

    public record Notification(String id, String type, String channel, String message, String status, Instant createdAt) {}
    public record Message(String id, String facilityId, String patientId, String direction, String subject, String body, String inReplyTo, Instant sentAt, Instant readAt,
                          List<ItemRef> items, Triage triage) {
        public Message(String id, String facilityId, String patientId, String direction, String subject, String body, String inReplyTo, Instant sentAt, Instant readAt) {
            this(id, facilityId, patientId, direction, subject, body, inReplyTo, sentAt, readAt, List.of(), null);
        }
    }
    /** A quoted in-app item on a portal message: position + generic label only; opening it re-authorises for the reader. */
    public record ItemRef(int position, String label) {}
    /** Clinician triage of a patient message (clinic side only; never shown to the patient). */
    public record Triage(String status, String priority, String assignedActor, String note, String triagedBy, Instant triagedAt, int version) {}
    public record TriageInput(String status, String priority, String assignedActor, String note) {}
    public static final Set<String> TRIAGE_STATUSES = Set.of("new", "in_review", "actioned", "closed");
    public record Page<T>(List<T> items, String nextCursor) {}
    public record SendInput(String subject, String body) {}

    public interface Repository {
        Page<Notification> notifications(String tenantId, String patientId, String cursor, int limit);
        Page<Message> messages(String tenantId, String patientId, String cursor, int limit);
        Page<Message> clinicInbox(String tenantId, Set<String> facilityScope, String cursor, int limit);
        Optional<Message> find(String tenantId, String id);
        void insert(String tenantId, Message m, String senderActor);
        void markRead(String tenantId, String id, Instant at);
        /** Care-plan Health Chat thread (thread_scope care_plan), newest first. */
        Page<ThreadMessage> thread(String tenantId, String enrolmentId, String cursor, int limit);
        void insertThread(String tenantId, ThreadMessage m);
        /** Marks unread messages of the given direction in the thread read; returns how many. */
        int markThreadRead(String tenantId, String enrolmentId, String direction, Instant at);
        default void insertRefs(String tenantId, String messageId, List<QuotedItems.Ref> refs) { if (!refs.isEmpty()) throw new UnsupportedOperationException(); }
        default Optional<QuotedItems.Ref> ref(String tenantId, String messageId, int position) { return Optional.empty(); }
        default boolean upsertTriage(String tenantId, String messageId, Triage triage, int expectedVersion) { throw new UnsupportedOperationException(); }
    }

    /** A Health Chat message: a portal message scoped to one care-plan enrolment, routed to that plan's care team (never the shared clinic inbox). */
    public record ThreadMessage(String id, String facilityId, String patientId, String enrolmentId, String direction, String body, String senderActor, String shareKind, String shareRef,
                                Instant sentAt, Instant readAt) {}

    private final TenantScopedTransactions tx;
    private final Repository repo;
    private final PortalLinks links;
    private final EngagementEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public PortalInboxService(TenantScopedTransactions tx, Repository repo, PortalLinks links, EngagementEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.links = links; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public PortalInboxService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    private QuotedItems quotes;
    /** Quoted in-app items (own released records for the patient; staff quotes re-authorised for the patient at read). */
    public PortalInboxService withQuotes(QuotedItems q) { this.quotes = q; return this; }

    public void authorizePatient(TenantContext ctx) { role(ctx, PORTAL_ROLES); }
    public void authorizeStaff(TenantContext ctx) { role(ctx, STAFF_ROLES); }

    // ---- patient side ----
    public Page<Notification> notifications(TenantContext ctx, String patientId, String cursor, int limit) {
        authorizePatient(ctx);
        return tx.execute(ctx, () -> { links.requireLinked(ctx, patientId); return repo.notifications(ctx.tenantId(), patientId, cursor, bound(limit)); });
    }

    public Page<Message> messages(TenantContext ctx, String patientId, String cursor, int limit) {
        authorizePatient(ctx);
        return tx.execute(ctx, () -> { links.requireLinked(ctx, patientId); return repo.messages(ctx.tenantId(), patientId, cursor, bound(limit)); });
    }

    /** The patient writes to the clinic. Idempotent on the key. */
    public Message send(TenantContext ctx, String patientId, SendInput in, String key) { return send(ctx, patientId, in, key, List.of()); }

    /** The patient writes to the clinic, optionally quoting their OWN released records (each checked now through the source module's portal read). */
    public Message send(TenantContext ctx, String patientId, SendInput in, String key, List<QuotedItems.RefInput> items) {
        authorizePatient(ctx);
        requireKey(key);
        SendInput c = validate(in);
        List<QuotedItems.Ref> refs = items == null || items.isEmpty() ? List.of() : requireQuotes().acceptPatient(ctx, patientId, items).stream().map(QuotedItems.Accepted::ref).toList();
        return tx.execute(ctx, () -> {
            String facility = links.requireLinkedFacility(ctx, patientId);   // the message goes to the clinic where the patient is registered
            String hash = IdempotencyKeys.sha256("portal-msg|" + patientId + "|" + c.subject() + "|" + c.body() + (refs.isEmpty() ? "" : "|" + refs));
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new EngagementException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return loadOwn(ctx, patientId, prior.get().resultId());
            }
            Message m = new Message(UUID.randomUUID().toString(), facility, patientId, "patient_to_clinic", c.subject(), c.body(), null, now(), null);
            repo.insert(ctx.tenantId(), m, ctx.actorId());
            repo.insertRefs(ctx.tenantId(), m.id(), refs);
            idempotency.remember(ctx.tenantId(), key, hash, m.id());
            events.publish(ctx, facility, m.id(), "portal_message", "patient_engagement.portal_message.received", "{\"messageId\":\"" + m.id() + "\",\"patientId\":\"" + patientId + "\"}");
            audit.record(ctx, facility, "UPDATE_PATIENT", patientId, "Portal: patient sent message " + m.id());
            return m;
        });
    }

    /** Marks a clinic message to the patient as read (idempotent). */
    public Message markRead(TenantContext ctx, String patientId, String id) {
        authorizePatient(ctx);
        return tx.execute(ctx, () -> {
            Message m = loadOwn(ctx, patientId, id);
            if (!"clinic_to_patient".equals(m.direction())) throw new EngagementException(Kind.CONFLICT, "only clinic messages can be marked read by the patient");
            if (m.readAt() == null) repo.markRead(ctx.tenantId(), id, now());
            return repo.find(ctx.tenantId(), id).orElseThrow();
        });
    }

    // ---- clinic side ----
    public Page<Message> clinicInbox(TenantContext ctx, String cursor, int limit) {
        authorizeStaff(ctx);
        return tx.execute(ctx, () -> repo.clinicInbox(ctx.tenantId(), ctx.allowedFacilityIds(), cursor, bound(limit)));
    }

    public Message reply(TenantContext ctx, String messageId, SendInput in, String key) { return reply(ctx, messageId, in, key, List.of()); }

    /** Staff reply, optionally quoting items: the STAFF member must be able to read each now, it must be the patient's own and of a portal-visible type; the patient is re-authorised at read. */
    public Message reply(TenantContext ctx, String messageId, SendInput in, String key, List<QuotedItems.RefInput> items) {
        authorizeStaff(ctx);
        requireKey(key);
        SendInput c = validate(in);
        List<QuotedItems.Accepted> accepted = items == null || items.isEmpty() ? List.of() : requireQuotes().acceptStaff(ctx, items);
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("portal-reply|" + messageId + "|" + c.subject() + "|" + c.body() + (accepted.isEmpty() ? "" : "|" + accepted.stream().map(QuotedItems.Accepted::ref).toList()));
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new EngagementException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return loadStaff(ctx, prior.get().resultId());
            }
            Message orig = loadStaff(ctx, messageId);
            if (!"patient_to_clinic".equals(orig.direction())) throw new EngagementException(Kind.CONFLICT, "reply to a patient message");
            Message m = new Message(UUID.randomUUID().toString(), orig.facilityId(), orig.patientId(), "clinic_to_patient", c.subject(), c.body(), orig.id(), now(), null);
            for (QuotedItems.Accepted a : accepted) {
                if (a.patientId() == null || !a.patientId().equals(orig.patientId())) throw new EngagementException(Kind.INVALID, "a quoted item must belong to this patient");
                if (!quotes.patientVisible(a.ref().type())) throw new EngagementException(Kind.INVALID, "this item type cannot be shared in the patient portal");
            }
            repo.insert(ctx.tenantId(), m, ctx.actorId());
            repo.insertRefs(ctx.tenantId(), m.id(), accepted.stream().map(QuotedItems.Accepted::ref).toList());
            if (orig.readAt() == null) repo.markRead(ctx.tenantId(), orig.id(), now());
            idempotency.remember(ctx.tenantId(), key, hash, m.id());
            events.publish(ctx, orig.facilityId(), m.id(), "portal_message", "patient_engagement.portal_message.replied", "{\"messageId\":\"" + m.id() + "\",\"patientId\":\"" + orig.patientId() + "\"}");
            audit.record(ctx, orig.facilityId(), "UPDATE_PATIENT", orig.patientId(), "Portal: clinic replied " + m.id() + " to message " + orig.id());
            return m;
        });
    }

    // ---- care-plan Health Chat (module care_plans authorizes: patient link + enrolment, or care-team membership; these calls join its transaction) ----
    public Page<ThreadMessage> carePlanThread(TenantContext ctx, String enrolmentId, String cursor, int limit) {
        return tx.execute(ctx, () -> repo.thread(ctx.tenantId(), enrolmentId, cursor, bound(limit)));
    }

    public ThreadMessage postCarePlan(TenantContext ctx, String facilityId, String patientId, String enrolmentId, boolean fromPatient, String body, String shareKind, String shareRef) {
        String b = body == null ? "" : body.trim();
        if (b.isEmpty() || b.length() > 4000) throw new EngagementException(Kind.INVALID, "body is required (max 4000)");
        return tx.execute(ctx, () -> {
            ThreadMessage m = new ThreadMessage(UUID.randomUUID().toString(), facilityId, patientId, enrolmentId, fromPatient ? "patient_to_clinic" : "clinic_to_patient", b, ctx.actorId(),
                    shareKind, shareRef, now(), null);
            repo.insertThread(ctx.tenantId(), m);
            events.publish(ctx, facilityId, m.id(), "portal_message", fromPatient ? "patient_engagement.portal_message.received" : "patient_engagement.portal_message.replied",
                    "{\"messageId\":\"" + m.id() + "\",\"patientId\":\"" + patientId + "\",\"scope\":\"care_plan\"}");
            audit.record(ctx, facilityId, "UPDATE_PATIENT", patientId, "Health Chat: " + (fromPatient ? "patient" : "care team") + " sent message " + m.id() + " (care plan " + enrolmentId + ")");
            return m;
        });
    }

    public int markCarePlanRead(TenantContext ctx, String enrolmentId, boolean readByPatient) {
        return tx.execute(ctx, () -> repo.markThreadRead(ctx.tenantId(), enrolmentId, readByPatient ? "clinic_to_patient" : "patient_to_clinic", now()));
    }

    /** Patient opens a quoted item on one of their own messages: re-authorised as the patient (own linked patient, released only). */
    public QuotedItems.Opened openItemAsPatient(TenantContext ctx, String patientId, String messageId, int position) {
        authorizePatient(ctx);
        QuotedItems.Ref ref = tx.execute(ctx, () -> { loadOwn(ctx, patientId, messageId); return repo.ref(ctx.tenantId(), messageId, position).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "quoted item not found")); });
        return requireQuotes().openPatient(ctx, patientId, ref, messageId);
    }

    /** Clinic staff open a quoted item on a portal message of their facility: re-authorised as the staff member through the source module. */
    public QuotedItems.Opened openItemAsStaff(TenantContext ctx, String messageId, int position) {
        authorizeStaff(ctx);
        QuotedItems.Ref ref = tx.execute(ctx, () -> { loadStaff(ctx, messageId); return repo.ref(ctx.tenantId(), messageId, position).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "quoted item not found")); });
        return requireQuotes().openStaff(ctx, ref, messageId);
    }

    /** Clinician triage of a patient message (status, priority, assignee). If-Match = triage version (0 when none yet). */
    public Message triage(TenantContext ctx, String messageId, int version, TriageInput in) {
        authorizeStaff(ctx);
        if (in == null || in.status() == null || !TRIAGE_STATUSES.contains(in.status())) throw new EngagementException(Kind.INVALID, "status must be new, in_review, actioned or closed");
        String pr = in.priority() == null ? "routine" : in.priority();
        if (!Set.of("routine", "urgent", "stat").contains(pr)) throw new EngagementException(Kind.INVALID, "priority must be routine, urgent or stat");
        if (in.note() != null && in.note().length() > 300) throw new EngagementException(Kind.INVALID, "note is at most 300 characters");
        if (in.assignedActor() != null && in.assignedActor().length() > 120) throw new EngagementException(Kind.INVALID, "assignedActor is too long");
        return tx.execute(ctx, () -> {
            Message m = loadStaff(ctx, messageId);
            if (!"patient_to_clinic".equals(m.direction())) throw new EngagementException(Kind.CONFLICT, "only patient messages are triaged");
            Triage t = new Triage(in.status(), pr, in.assignedActor() == null || in.assignedActor().isBlank() ? null : in.assignedActor().trim(),
                    in.note() == null || in.note().isBlank() ? null : in.note().trim(), ctx.actorId(), now(), version + 1);
            if (!repo.upsertTriage(ctx.tenantId(), messageId, t, version)) throw new EngagementException(Kind.IDEMPOTENCY_CONFLICT, "If-Match version is stale");
            if (m.readAt() == null) repo.markRead(ctx.tenantId(), messageId, now());
            audit.record(ctx, m.facilityId(), "UPDATE_PATIENT", m.patientId(), "Portal: message " + messageId + " triaged " + t.status() + "/" + t.priority());
            return repo.find(ctx.tenantId(), messageId).orElseThrow();
        });
    }

    public List<java.util.Map<String, Object>> patientItemTypes() { return quotes == null ? List.of() : quotes.types(true); }

    private QuotedItems requireQuotes() {
        if (quotes == null) throw new EngagementException(Kind.INVALID, "quoted items are not available");
        return quotes;
    }

    // ---- internals ----
    private Message loadOwn(TenantContext ctx, String patientId, String id) {
        links.requireLinked(ctx, patientId);
        Message m = repo.find(ctx.tenantId(), id).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "message not found"));
        if (!m.patientId().equals(patientId)) throw new EngagementException(Kind.NOT_FOUND, "message not found");
        return m;
    }

    /** Facility-scoped like every staff read: the message's facility is the patient's registration facility. */
    private Message loadStaff(TenantContext ctx, String id) {
        Message m = repo.find(ctx.tenantId(), id).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "message not found"));
        if (!ctx.canAccessFacility(m.facilityId())) throw new EngagementException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return m;
    }

    private static SendInput validate(SendInput in) {
        if (in == null) throw new EngagementException(Kind.INVALID, "body is required");
        String s = in.subject() == null ? "" : in.subject().trim(), b = in.body() == null ? "" : in.body().trim();
        if (s.isEmpty() || s.length() > 200) throw new EngagementException(Kind.INVALID, "subject is required (max 200)");
        if (b.isEmpty() || b.length() > 4000) throw new EngagementException(Kind.INVALID, "body is required (max 4000)");
        return new SendInput(s, b);
    }

    private static void requireKey(String key) { if (key == null || key.isBlank()) throw new EngagementException(Kind.INVALID, "Idempotency-Key header is required"); }
    private static void role(TenantContext ctx, Set<String> allowed) { if (ctx.roles().stream().noneMatch(allowed::contains)) throw new EngagementException(Kind.FORBIDDEN, "role not permitted"); }
    private static int bound(int limit) { return Math.max(1, Math.min(limit, 200)); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
}
