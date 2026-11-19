package com.opeshealth.patient_engagement.application;

import com.opeshealth.patient_engagement.application.EngagementException.Kind;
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
    public record Message(String id, String facilityId, String patientId, String direction, String subject, String body, String inReplyTo, Instant sentAt, Instant readAt) {}
    public record Page<T>(List<T> items, String nextCursor) {}
    public record SendInput(String subject, String body) {}

    public interface Repository {
        Page<Notification> notifications(String tenantId, String patientId, String cursor, int limit);
        Page<Message> messages(String tenantId, String patientId, String cursor, int limit);
        Page<Message> clinicInbox(String tenantId, Set<String> facilityScope, String cursor, int limit);
        Optional<Message> find(String tenantId, String id);
        void insert(String tenantId, Message m, String senderActor);
        void markRead(String tenantId, String id, Instant at);
    }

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
    public Message send(TenantContext ctx, String patientId, SendInput in, String key) {
        authorizePatient(ctx);
        requireKey(key);
        SendInput c = validate(in);
        return tx.execute(ctx, () -> {
            String facility = links.requireLinkedFacility(ctx, patientId);   // the message goes to the clinic where the patient is registered
            String hash = IdempotencyKeys.sha256("portal-msg|" + patientId + "|" + c.subject() + "|" + c.body());
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new EngagementException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return loadOwn(ctx, patientId, prior.get().resultId());
            }
            Message m = new Message(UUID.randomUUID().toString(), facility, patientId, "patient_to_clinic", c.subject(), c.body(), null, now(), null);
            repo.insert(ctx.tenantId(), m, ctx.actorId());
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

    public Message reply(TenantContext ctx, String messageId, SendInput in, String key) {
        authorizeStaff(ctx);
        requireKey(key);
        SendInput c = validate(in);
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("portal-reply|" + messageId + "|" + c.subject() + "|" + c.body());
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new EngagementException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return loadStaff(ctx, prior.get().resultId());
            }
            Message orig = loadStaff(ctx, messageId);
            if (!"patient_to_clinic".equals(orig.direction())) throw new EngagementException(Kind.CONFLICT, "reply to a patient message");
            Message m = new Message(UUID.randomUUID().toString(), orig.facilityId(), orig.patientId(), "clinic_to_patient", c.subject(), c.body(), orig.id(), now(), null);
            repo.insert(ctx.tenantId(), m, ctx.actorId());
            if (orig.readAt() == null) repo.markRead(ctx.tenantId(), orig.id(), now());
            idempotency.remember(ctx.tenantId(), key, hash, m.id());
            events.publish(ctx, orig.facilityId(), m.id(), "portal_message", "patient_engagement.portal_message.replied", "{\"messageId\":\"" + m.id() + "\",\"patientId\":\"" + orig.patientId() + "\"}");
            audit.record(ctx, orig.facilityId(), "UPDATE_PATIENT", orig.patientId(), "Portal: clinic replied " + m.id() + " to message " + orig.id());
            return m;
        });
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
