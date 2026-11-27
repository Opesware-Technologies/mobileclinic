package com.opeshealth.patient_engagement.application;

import com.opeshealth.patient_engagement.application.EngagementException.Kind;
import com.opeshealth.patient_engagement.application.EngagementRepository.Page;
import com.opeshealth.patient_engagement.domain.Engagement.Message;
import com.opeshealth.patient_engagement.domain.SecureComms.*;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Module 74 secure clinical communication. Roles (placeholders, owner decision D1601): roster write/retire = admin; threads, messages, escalations, on-call lookup = admin|clinician.
 * The role is checked before the body is read. Nothing is sent externally: an escalation is a record of who was paged, when, and whether they acknowledged.
 * The on-call roster holds only what the clinic typed; there is no generated or default schedule.
 */
public class SecureCommsService {
    public static final Set<String> STAFF_ROLES = Set.of("admin", "clinician");
    public static final Set<String> ADMIN_ROLES = Set.of("admin");
    /** feat/rbac-tightening: thread and message CONTENT is clinical messaging: clinician only (an admin keeps on-call, escalation oversight and closing a thread).
     *  Threads name no patient, so a break-glass session cannot open them. */
    public static final Set<String> THREAD_ROLES = Set.of("clinician");
    private static final int TEXT_MAX = 4000;

    private AuditRecorder audit = AuditRecorder.NONE;
    private final TenantScopedTransactions tx;
    private final SecureCommsRepository repo;
    private final EngagementRepository chat;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public SecureCommsService(TenantScopedTransactions tx, SecureCommsRepository repo, EngagementRepository chat, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.chat = chat; this.idempotency = idempotency; this.clock = clock;
    }

    public SecureCommsService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    public record OnCallInput(String facilityId, String roleLabel, String staffActor, String staffName, String contactNote, Instant startsAt, Instant endsAt) {}
    public record ThreadInput(String facilityId, String title, List<Member> members) {}
    public record EscalationInput(String threadId, String onCallEntryId, String escalatedFrom, String subject, String pagedActor, String pagedName) {}
    public record ThreadDetail(CommThread thread, List<Member> members) {}

    // ---- on-call roster ----
    public OnCall addOnCall(TenantContext ctx, OnCallInput in, String key) {
        requireRole(ctx, ADMIN_ROLES);
        if (in == null) throw invalid("request body is required");
        req(in.roleLabel(), "roleLabel", 120); req(in.staffActor(), "staffActor", 120); req(in.staffName(), "staffName", 200);
        if (in.contactNote() != null && in.contactNote().length() > 300) throw invalid("contactNote is too long");
        if (in.startsAt() == null || in.endsAt() == null || !in.endsAt().isAfter(in.startsAt())) throw invalid("startsAt and endsAt are required and endsAt must be after startsAt");
        if (in.facilityId() != null && !ctx.canAccessFacility(in.facilityId())) throw new EngagementException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return tx.execute(ctx, () -> idem(ctx, key, "oncall|" + in, id -> repo.findOnCall(ctx.tenantId(), id).orElseThrow(), () -> {
            OnCall o = new OnCall(UUID.randomUUID().toString(), in.facilityId(), in.roleLabel().trim(), in.staffActor().trim(), in.staffName().trim(), blank(in.contactNote()), in.startsAt(), in.endsAt(), ctx.actorId(), now(), null, null);
            repo.insertOnCall(ctx.tenantId(), o);
            audit.record(ctx, o.facilityId(), "CREATE_SHIFT", o.id(), "Recorded on-call entry " + o.id() + " (" + o.roleLabel() + ")");
            return o;
        }, OnCall::id, OnCall::facilityId));
    }

    public OnCall retireOnCall(TenantContext ctx, String id) {
        requireRole(ctx, ADMIN_ROLES);
        return tx.execute(ctx, () -> {
            OnCall o = repo.findOnCall(ctx.tenantId(), id).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "on-call entry not found"));
            facility(ctx, o.facilityId());
            if (!o.active()) throw invalid("on-call entry is already retired");
            repo.retireOnCall(ctx.tenantId(), id, ctx.actorId(), now());
            audit.record(ctx, o.facilityId(), "UPDATE_SYSTEM_CONFIG", id, "Retired on-call entry " + id);
            return repo.findOnCall(ctx.tenantId(), id).orElseThrow();
        });
    }

    /** Who the clinic has entered as covering at {@code at} (default now). Empty when nobody was entered: the platform never fills the gap. */
    public List<OnCall> lookup(TenantContext ctx, Instant at, String roleLabel) {
        requireRole(ctx, STAFF_ROLES);
        return tx.execute(ctx, () -> repo.onCallAt(ctx.tenantId(), at == null ? now() : at, blank(roleLabel), ctx.allowedFacilityIds()));
    }

    // ---- group threads on the staff chat ----
    public ThreadDetail createThread(TenantContext ctx, ThreadInput in, String key) {
        requireRole(ctx, THREAD_ROLES);
        if (in == null) throw invalid("request body is required");
        req(in.title(), "title", 200);
        if (in.facilityId() != null && !ctx.canAccessFacility(in.facilityId())) throw new EngagementException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        Map<String, Member> members = new LinkedHashMap<>();
        members.put(ctx.actorId(), new Member(ctx.actorId(), ctx.actorId()));
        if (in.members() != null) for (Member m : in.members()) {
            if (m == null) continue;
            req(m.actorId(), "member actorId", 120);
            members.putIfAbsent(m.actorId().trim(), new Member(m.actorId().trim(), m.displayName() == null || m.displayName().isBlank() ? m.actorId().trim() : m.displayName().trim()));
        }
        if (members.size() > 100) throw invalid("too many members");
        return tx.execute(ctx, () -> idem(ctx, key, "thread|" + in, id -> detail(ctx, repo.findThread(ctx.tenantId(), id).orElseThrow()), () -> {
            String id = UUID.randomUUID().toString();
            CommThread th = new CommThread(id, in.facilityId(), in.title().trim(), "thread:" + id, ctx.actorId(), now(), null, null, 1);
            repo.insertThread(ctx.tenantId(), th, new ArrayList<>(members.values()), th.createdAt());
            audit.record(ctx, th.facilityId(), "UPDATE_SYSTEM_CONFIG", id, "Created secure thread " + id + " with " + members.size() + " members");
            return new ThreadDetail(th, new ArrayList<>(members.values()));
        }, d -> d.thread().id(), d -> d.thread().facilityId()));
    }

    public ThreadDetail getThread(TenantContext ctx, String id) {
        requireRole(ctx, THREAD_ROLES);
        return tx.execute(ctx, () -> detail(ctx, loadThread(ctx, id)));
    }

    public Page<CommThread> threads(TenantContext ctx, String cursor, int limit) {
        requireRole(ctx, THREAD_ROLES);
        return tx.execute(ctx, () -> repo.threads(ctx.tenantId(), ctx.actorId(), isAdmin(ctx), ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    public Message post(TenantContext ctx, String threadId, String text, String key) {
        requireRole(ctx, THREAD_ROLES);
        if (text == null || text.isBlank() || text.length() > TEXT_MAX) throw invalid("text is required and at most " + TEXT_MAX + " characters");
        return tx.execute(ctx, () -> {
            CommThread th = loadThread(ctx, threadId);
            ThreadDetail d = detail(ctx, th);
            if (d.members().stream().noneMatch(m -> m.actorId().equals(ctx.actorId()))) throw new EngagementException(Kind.FORBIDDEN, "not a member of this thread");
            if (!th.open()) throw invalid("thread is closed");
            String name = d.members().stream().filter(m -> m.actorId().equals(ctx.actorId())).findFirst().get().displayName();
            return idem(ctx, key, "threadmsg|" + threadId + "|" + text, mid -> chat.messages(ctx.tenantId(), th.channelId(), Set.of(TenantContext.ALL_FACILITIES), null, 200).items().stream().filter(m -> m.id().equals(mid)).findFirst().orElseThrow(), () -> {
                Message m = new Message(UUID.randomUUID().toString(), th.facilityId(), th.channelId(), ctx.actorId(), name, text, now());
                chat.insertMessage(ctx.tenantId(), m);
                return m;
            }, Message::id, Message::facilityId);
        });
    }

    public Page<Message> messages(TenantContext ctx, String threadId, String cursor, int limit) {
        requireRole(ctx, THREAD_ROLES);
        return tx.execute(ctx, () -> {
            CommThread th = loadThread(ctx, threadId);
            ThreadDetail d = detail(ctx, th);
            if (!isAdmin(ctx) && d.members().stream().noneMatch(m -> m.actorId().equals(ctx.actorId()))) throw new EngagementException(Kind.FORBIDDEN, "not a member of this thread");
            return chat.messages(ctx.tenantId(), th.channelId(), ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200)));
        });
    }

    public CommThread close(TenantContext ctx, String id, int version) {
        requireRole(ctx, STAFF_ROLES);
        return tx.execute(ctx, () -> {
            CommThread th = loadThread(ctx, id);
            if (!isAdmin(ctx) && !th.createdBy().equals(ctx.actorId())) throw new EngagementException(Kind.FORBIDDEN, "only the creator or an admin may close a thread");
            if (!th.open()) throw invalid("thread is already closed");
            if (!repo.closeThread(ctx.tenantId(), id, version, ctx.actorId(), now())) throw new EngagementException(Kind.IDEMPOTENCY_CONFLICT, "If-Match version is stale");
            audit.record(ctx, th.facilityId(), "UPDATE_SYSTEM_CONFIG", id, "Closed secure thread " + id);
            return repo.findThread(ctx.tenantId(), id).orElseThrow();
        });
    }

    // ---- escalation records ----
    public Escalation page(TenantContext ctx, EscalationInput in, String key) {
        requireRole(ctx, STAFF_ROLES);
        if (in == null) throw invalid("request body is required");
        req(in.subject(), "subject", 300);
        if (blank(in.onCallEntryId()) == null) { req(in.pagedActor(), "pagedActor", 120); req(in.pagedName(), "pagedName", 200); }
        return tx.execute(ctx, () -> idem(ctx, key, "escalation|" + in, id -> repo.findEscalation(ctx.tenantId(), id).orElseThrow(), () -> {
            String facility = null, actor = blank(in.pagedActor()), name = blank(in.pagedName());
            if (blank(in.onCallEntryId()) != null) {
                OnCall o = repo.findOnCall(ctx.tenantId(), in.onCallEntryId()).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "on-call entry not found"));
                facility(ctx, o.facilityId());
                if (!o.active()) throw invalid("on-call entry is retired");
                facility = o.facilityId(); actor = o.staffActor(); name = o.staffName();
            }
            if (blank(in.threadId()) != null) {
                CommThread th = loadThread(ctx, in.threadId());
                facility = th.facilityId() != null ? th.facilityId() : facility;
            }
            if (blank(in.escalatedFrom()) != null) {
                Escalation prior = repo.findEscalation(ctx.tenantId(), in.escalatedFrom()).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "earlier escalation not found"));
                facility(ctx, prior.facilityId());
                if (prior.acknowledged()) throw invalid("earlier escalation was already acknowledged");
                if (facility == null) facility = prior.facilityId();
            }
            Escalation e = new Escalation(UUID.randomUUID().toString(), facility, blank(in.threadId()), blank(in.onCallEntryId()), blank(in.escalatedFrom()), in.subject().trim(), actor, name, ctx.actorId(), now(), null, null, null, 1);
            repo.insertEscalation(ctx.tenantId(), e);
            audit.record(ctx, e.facilityId(), "UPDATE_SYSTEM_CONFIG", e.id(), "Recorded page of " + e.pagedActor() + " (escalation " + e.id() + ")");
            return e;
        }, Escalation::id, Escalation::facilityId));
    }

    public Escalation acknowledge(TenantContext ctx, String id, int version, String note) {
        requireRole(ctx, STAFF_ROLES);
        if (note != null && note.length() > 300) throw invalid("note is too long");
        return tx.execute(ctx, () -> {
            Escalation e = repo.findEscalation(ctx.tenantId(), id).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "escalation not found"));
            facility(ctx, e.facilityId());
            if (!isAdmin(ctx) && !e.pagedActor().equals(ctx.actorId())) throw new EngagementException(Kind.FORBIDDEN, "only the paged person or an admin may acknowledge");
            if (e.acknowledged()) throw invalid("escalation is already acknowledged");
            if (!repo.acknowledge(ctx.tenantId(), id, version, ctx.actorId(), now(), blank(note))) throw new EngagementException(Kind.IDEMPOTENCY_CONFLICT, "If-Match version is stale");
            audit.record(ctx, e.facilityId(), "UPDATE_SYSTEM_CONFIG", id, "Acknowledged escalation " + id);
            return repo.findEscalation(ctx.tenantId(), id).orElseThrow();
        });
    }

    public Escalation getEscalation(TenantContext ctx, String id) {
        requireRole(ctx, STAFF_ROLES);
        return tx.execute(ctx, () -> {
            Escalation e = repo.findEscalation(ctx.tenantId(), id).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "escalation not found"));
            facility(ctx, e.facilityId());
            return e;
        });
    }

    public Page<Escalation> escalations(TenantContext ctx, Boolean acknowledged, String pagedActor, String cursor, int limit) {
        requireRole(ctx, STAFF_ROLES);
        return tx.execute(ctx, () -> repo.escalations(ctx.tenantId(), acknowledged, blank(pagedActor), ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    // ---- helpers ----
    private CommThread loadThread(TenantContext ctx, String id) {
        CommThread th = repo.findThread(ctx.tenantId(), id).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "thread not found"));
        facility(ctx, th.facilityId());
        return th;
    }

    private ThreadDetail detail(TenantContext ctx, CommThread th) {
        List<Member> ms = repo.members(ctx.tenantId(), th.id());
        if (!isAdmin(ctx) && ms.stream().noneMatch(m -> m.actorId().equals(ctx.actorId()))) throw new EngagementException(Kind.FORBIDDEN, "not a member of this thread");
        return new ThreadDetail(th, ms);
    }

    /** Idempotency-Key is required; a replay returns the original result (facility access re-checked by the loader), a reused key with a different request is a conflict. */
    private <T> T idem(TenantContext ctx, String key, String fingerprint, java.util.function.Function<String, T> load, Supplier<T> create, java.util.function.Function<T, String> idOf, java.util.function.Function<T, String> facilityOf) {
        if (key == null || key.isBlank()) throw invalid("Idempotency-Key header is required");
        String hash = IdempotencyKeys.sha256(fingerprint + "|" + ctx.actorId());
        var prior = idempotency.find(ctx.tenantId(), key);
        if (prior.isPresent()) {
            if (!prior.get().requestHash().equals(hash)) throw new EngagementException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
            T replay = load.apply(prior.get().resultId());
            String replayFacility = facilityOf.apply(replay);
            if (replayFacility != null && !ctx.canAccessFacility(replayFacility)) throw new EngagementException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            return replay;
        }
        T out = create.get();
        idempotency.remember(ctx.tenantId(), key, hash, idOf.apply(out));
        return out;
    }

    private static void facility(TenantContext ctx, String facilityId) {
        if (facilityId != null && !ctx.canAccessFacility(facilityId)) throw new EngagementException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }
    private static boolean isAdmin(TenantContext ctx) { return ctx.roles().contains("admin"); }
    private static EngagementException invalid(String m) { return new EngagementException(Kind.INVALID, m); }
    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static void req(String v, String what, int max) { if (v == null || v.isBlank() || v.length() > max) throw invalid(what + " is required and at most " + max + " characters"); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
    private static void requireRole(TenantContext ctx, Set<String> roles) {
        if (ctx.roles().stream().noneMatch(roles::contains)) throw new EngagementException(Kind.FORBIDDEN, "role not permitted");
    }
}
