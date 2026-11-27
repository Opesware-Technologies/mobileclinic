package com.opeshealth.outpatient_clinical.application.worklist;

import com.opeshealth.outpatient_clinical.application.OutpatientEvents;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask.Priority;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask.TaskType;
import com.opeshealth.outpatient_clinical.domain.worklist.WorklistItem;
import com.opeshealth.outpatient_clinical.domain.worklist.WorklistItem.*;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;

/**
 * Unified per-person worklist (wave 6) over the generalised {@code clinician_inbox_task}. Items are created (upserted, deduplicated by
 * (assignee, sourceType, sourceId) while open) by a Health Chat acknowledgement of an actionable quoted item and by a result-loop acknowledgement; each adds a
 * link (chat_message | result_ack | note). The caller sees ONLY items assigned to them, within their facility scope; anything else is 404 (no existence leak).
 * Roles: clinical staff (never cashier). Every action is audited and published to the outbox (ids and states only, never summary text).
 */
public class WorklistService {
    public static final Set<String> ROLES = Set.of("admin", "clinician", "triage_nurse", "pharmacist", "lab_technician", "radiographer");
    public static final int NOTE_MAX = 1000;

    /**
     * Audit actions. The governance vocabulary (CHECK constraint) has no worklist actions yet and is being extended on feat/audit-trail; until then the closest
     * existing action is used and the intent is in the details. Preferred: WORKLIST_START, WORKLIST_COMPLETE, WORKLIST_REASSIGN (and RESULT_ACK for the result ack).
     */
    // TODO(feat/audit-trail): swap to WORKLIST_START / WORKLIST_COMPLETE / WORKLIST_REASSIGN (and RESULT_ACK) once those actions are on main; not there yet.
    public static final String AUDIT_START = "STATUS_TOGGLED", AUDIT_COMPLETE = "STATUS_TOGGLED", AUDIT_REASSIGN = "STATUS_TOGGLED";

    /** What an acknowledgement contributes to the acknowledger's worklist. */
    public record Upsert(String facilityId, String patientId, SourceType sourceType, String sourceId, String sourceVersion, Origin origin, Priority priority,
                         String conversationId, String chatMessageId, LinkType linkType, String linkRef) {}
    public record Detail(WorklistItem item, List<Link> links) {}

    /**
     * Whether {@code actor} is active staff holding a worklist role ({@link #ROLES}) at {@code facilityId}, so the item stays visible and actionable after the
     * handover (workforce directory). Fails closed when not wired.
     */
    @FunctionalInterface public interface Assignees { boolean eligible(TenantContext ctx, String actor, String facilityId); }
    /** Whether {@code actor} may acknowledge lab result {@code labOrderId} (ordering / covering / delegate, PractitionerService rules). */
    @FunctionalInterface public interface ResultEntitlement { boolean entitled(TenantContext ctx, String labOrderId, String actor); }

    private static final Map<SourceType, String[]> SUMMARY = Map.of(
            SourceType.LAB_RESULT, new String[] {"Lab result to follow up", "Résultat de laboratoire à suivre"},
            SourceType.IMAGING_RESULT, new String[] {"Imaging result to follow up", "Résultat d'imagerie à suivre"},
            SourceType.PRESCRIPTION, new String[] {"Prescription to follow up", "Ordonnance à suivre"},
            SourceType.REFERRAL, new String[] {"Referral to follow up", "Référence à suivre"},
            SourceType.HANDOVER_ITEM, new String[] {"Handover item to follow up", "Élément de relève à suivre"},
            SourceType.TASK, new String[] {"Task to follow up", "Tâche à suivre"},
            SourceType.CHAT_MESSAGE, new String[] {"Message to follow up", "Message à suivre"});

    private final TenantScopedTransactions tx;
    private final WorklistRepository repo;
    private final OutpatientEvents events;
    private final IdempotencyKeys idempotency;
    private final AuditRecorder audit;
    private final Clock clock;
    private Assignees assignees = (ctx, actor, facility) -> false;
    private ResultEntitlement results = (ctx, id, actor) -> false;

    public WorklistService(TenantScopedTransactions tx, WorklistRepository repo, OutpatientEvents events, IdempotencyKeys idempotency, AuditRecorder audit, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.idempotency = idempotency; this.audit = audit; this.clock = clock;
    }

    public WorklistService withAssignees(Assignees a) { this.assignees = Objects.requireNonNull(a); return this; }
    public WorklistService withResultEntitlement(ResultEntitlement r) { this.results = Objects.requireNonNull(r); return this; }

    public void authorize(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(ROLES::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }

    // ---- producers (called inside the acknowledging transaction) ----

    /**
     * Upserts the acknowledger's OPEN item for the source (dedupe) and adds the link. Joins the caller's transaction. The item is the caller's own
     * (assignee = verified actor); acknowledged_at/by is set once. An existing open item keeps the HIGHER of its own and the incoming priority (a routine
     * item later referenced by a STAT chat or a critical result becomes critical; it is never lowered).
     */
    public WorklistItem upsert(TenantContext ctx, Upsert u) {
        Objects.requireNonNull(u.sourceType()); Objects.requireNonNull(u.sourceId()); Objects.requireNonNull(u.patientId());
        return tx.execute(ctx, () -> {
            Instant at = now();
            String actor = ctx.actorId();
            var open = repo.findOpen(ctx.tenantId(), actor, u.sourceType(), u.sourceId());
            WorklistItem item;
            if (open.isPresent()) {
                item = open.get();
                repo.touch(ctx.tenantId(), item.id(), actor, at, u.conversationId(), u.chatMessageId(), u.priority());   // an existing item takes the higher of the two priorities
            } else {
                String[] text = SUMMARY.get(u.sourceType());
                TaskType type = u.sourceType() == SourceType.LAB_RESULT || u.sourceType() == SourceType.IMAGING_RESULT ? TaskType.RESULT_SIGN_OFF : TaskType.FOLLOW_UP;
                WorklistItem fresh = new WorklistItem(UUID.randomUUID().toString(), u.facilityId(), type, u.priority() == null ? Priority.ROUTINE : u.priority(), u.patientId(), actor,
                        text[0], text[1], Status.TODO, u.sourceType(), u.sourceId(), u.sourceVersion(), u.origin(), u.conversationId(), u.chatMessageId(), at, actor,
                        null, null, null, null, null, actor, at, at, 1);
                if (repo.insertIfAbsent(ctx.tenantId(), fresh)) {
                    item = fresh;
                    publish(ctx, item, "created");
                } else {
                    item = repo.findOpen(ctx.tenantId(), actor, u.sourceType(), u.sourceId()).orElseThrow(() -> new Failure(Kind.STATE_CONFLICT, "worklist item changed concurrently"));
                    repo.touch(ctx.tenantId(), item.id(), actor, at, u.conversationId(), u.chatMessageId(), u.priority());   // lost the insert race: same merge as above
                }
            }
            if (u.linkType() != null && u.linkRef() != null) repo.link(ctx.tenantId(), item.id(), u.linkType(), u.linkRef(), actor, at);
            return repo.find(ctx.tenantId(), item.id()).orElseThrow();
        });
    }

    /**
     * Ids of the caller's own items (any status, within their facility scope) linked to {@code refId}: what a replayed acknowledgement returns instead of
     * producing again. Read-only; joins the caller's transaction.
     */
    public List<String> linkedMine(TenantContext ctx, LinkType type, String refId) {
        if (refId == null || refId.isBlank()) return List.of();
        return tx.execute(ctx, () -> repo.linkedMine(ctx.tenantId(), ctx.actorId(), type, refId).stream().filter(i -> ctx.canAccessFacility(i.facilityId()))
                .map(WorklistItem::id).toList());
    }

    // ---- the caller's own worklist ----

    public WorklistRepository.Page mine(TenantContext ctx, WorklistRepository.Filter f, String cursor, int limit) {
        authorize(ctx);
        if (f.from() != null && f.to() != null && f.from().isAfter(f.to())) throw new Failure(Kind.INVALID, "from must not be after to");
        return tx.execute(ctx, () -> repo.pageMine(ctx.tenantId(), ctx.actorId(), f, ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 100))));
    }

    public Detail get(TenantContext ctx, String id) {
        authorize(ctx);
        return tx.execute(ctx, () -> { WorklistItem i = loadMine(ctx, id); return new Detail(i, repo.links(ctx.tenantId(), i.id())); });
    }

    /** TODO -> IN_PROGRESS; already IN_PROGRESS returns it unchanged. */
    public WorklistItem start(TenantContext ctx, String id, String ifMatch) {
        authorize(ctx);
        long v = version(ifMatch);
        return tx.execute(ctx, () -> {
            WorklistItem cur = loadMine(ctx, id);
            if (cur.status() == Status.IN_PROGRESS) return cur;
            if (cur.status() != Status.TODO) throw new Failure(Kind.STATE_CONFLICT, "only a to-do item can be started");
            if (cur.version() != v) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + cur.version());
            WorklistItem next = cur.start(ctx.actorId(), now());
            if (!repo.update(ctx.tenantId(), next, v)) throw new Failure(Kind.VERSION_CONFLICT, "item changed concurrently");
            audit.record(ctx, next.facilityId(), AUDIT_START, next.id(), "Worklist item started (WORKLIST_START)");
            publish(ctx, next, "started");
            return next;
        });
    }

    /** TODO|IN_PROGRESS -> DONE with an optional note. Idempotent: an item already DONE is returned unchanged (whatever If-Match says). */
    public WorklistItem complete(TenantContext ctx, String id, String ifMatch, String idempotencyKey, String note) {
        authorize(ctx);
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new Failure(Kind.INVALID, "Idempotency-Key header is required");
        long v = version(ifMatch);
        String n = note == null || note.isBlank() ? null : note.strip();
        if (n != null && n.length() > NOTE_MAX) throw new Failure(Kind.INVALID, "note too long (max " + NOTE_MAX + ")");
        String hash = IdempotencyKeys.sha256("worklist-complete|" + ctx.actorId() + "|" + id + "|" + n);
        return tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return loadMine(ctx, prior.get().resultId());
            }
            WorklistItem cur = loadMine(ctx, id);
            if (cur.status() == Status.DONE) return cur;
            if (!cur.status().open()) throw new Failure(Kind.STATE_CONFLICT, "a cancelled item cannot be completed");
            if (cur.version() != v) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + cur.version());
            WorklistItem next = cur.complete(ctx.actorId(), now(), n);
            if (!repo.update(ctx.tenantId(), next, v)) throw new Failure(Kind.VERSION_CONFLICT, "item changed concurrently");
            if (n != null) repo.link(ctx.tenantId(), next.id(), LinkType.NOTE, "completion:" + next.version(), ctx.actorId(), next.completedAt());
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, next.id());
            audit.record(ctx, next.facilityId(), AUDIT_COMPLETE, next.id(), "Worklist item completed (WORKLIST_COMPLETE)");
            publish(ctx, next, "completed");
            publishClosed(ctx, next);
            return repo.find(ctx.tenantId(), next.id()).orElseThrow();
        });
    }

    /** Hands an OPEN item to another eligible clinician at the item's facility (lab results: only to a clinician entitled to acknowledge it). Audited. */
    public WorklistItem reassign(TenantContext ctx, String id, String to, String ifMatch, String idempotencyKey) {
        authorize(ctx);
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new Failure(Kind.INVALID, "Idempotency-Key header is required");
        long v = version(ifMatch);
        if (to == null || to.isBlank() || to.length() > 120) throw new Failure(Kind.INVALID, "assignee is required");
        String target = to.strip();
        if (target.equals(ctx.actorId())) throw new Failure(Kind.INVALID, "the item is already yours");
        String hash = IdempotencyKeys.sha256("worklist-reassign|" + ctx.actorId() + "|" + id + "|" + target + "|" + v);
        return tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                WorklistItem done = repo.find(ctx.tenantId(), prior.get().resultId()).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "item not found"));
                if (!ctx.canAccessFacility(done.facilityId())) throw new Failure(Kind.NOT_FOUND, "item not found");
                return done;
            }
            WorklistItem cur = loadMine(ctx, id);
            if (!cur.status().open()) throw new Failure(Kind.STATE_CONFLICT, "only an open item can be reassigned");
            if (cur.version() != v) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + cur.version());
            if (!assignees.eligible(ctx, target, cur.facilityId())) throw new Failure(Kind.UNPROCESSABLE, "the assignee is not clinical staff at this facility");
            if (cur.sourceType() == SourceType.LAB_RESULT && !results.entitled(ctx, cur.sourceId(), target))
                throw new Failure(Kind.UNPROCESSABLE, "only the ordering clinician, or their covering clinician or delegate, can take over this result");
            WorklistItem next = cur.reassign(target, now());
            try {
                if (!repo.update(ctx.tenantId(), next, v)) throw new Failure(Kind.VERSION_CONFLICT, "item changed concurrently");
            } catch (DuplicateKeyException e) {
                throw new Failure(Kind.STATE_CONFLICT, "the assignee already has an open item for this source");
            }
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, next.id());
            audit.record(ctx, next.facilityId(), AUDIT_REASSIGN, next.id(), "Worklist item reassigned (WORKLIST_REASSIGN) from " + ctx.actorId() + " to " + target);
            publish(ctx, next, "reassigned");
            return next;
        });
    }

    private WorklistItem loadMine(TenantContext ctx, String id) {
        if (id == null || id.isBlank() || id.length() > 120) throw new Failure(Kind.NOT_FOUND, "item not found");
        WorklistItem i = repo.find(ctx.tenantId(), id).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "item not found"));
        // someone else's item, or outside the caller's facilities: indistinguishable from absent
        if (!ctx.actorId().equals(i.assignee()) || !ctx.canAccessFacility(i.facilityId())) throw new Failure(Kind.NOT_FOUND, "item not found");
        return i;
    }

    private void publish(TenantContext ctx, WorklistItem i, String what) {
        events.publish(ctx, i.facilityId(), i.id(), "clinician_inbox_task", "outpatient_clinical.worklist_item." + what,
                "{\"itemId\":\"" + i.id() + "\",\"patientId\":\"" + i.patientId() + "\",\"sourceType\":" + (i.sourceType() == null ? "null" : "\"" + i.sourceType().db() + "\"")
                        + ",\"status\":\"" + i.status().db() + "\",\"priority\":\"" + i.priority().db() + "\",\"version\":" + i.version() + "}");
    }

    /**
     * "worklist.item.completed" for items that came from a Health Chat (source chat_message, or any chat_message link) once they reach DONE or CANCELLED, so the
     * disclosure log (governance, feat/audit-trail) can mark the share's purpose resolved. Outbox only: no messaging or governance import. Emitted on the
     * transition only, so a repeated (idempotent) complete never emits it twice.
     */
    private void publishClosed(TenantContext ctx, WorklistItem i) {
        if (i.status() != Status.DONE && i.status() != Status.CANCELLED) return;
        java.util.LinkedHashSet<String> chats = new java.util.LinkedHashSet<>();
        if (i.chatMessageId() != null) chats.add(i.chatMessageId());
        if (i.sourceType() == SourceType.CHAT_MESSAGE) chats.add(i.sourceId());
        for (Link l : repo.links(ctx.tenantId(), i.id())) if (l.type() == LinkType.CHAT_MESSAGE) chats.add(l.refId());
        if (chats.isEmpty()) return;
        StringBuilder ids = new StringBuilder();
        for (String c : chats) ids.append(ids.length() == 0 ? "" : ",").append('"').append(json(c)).append('"');
        events.publish(ctx, i.facilityId(), i.id(), "clinician_inbox_task", "worklist.item.completed",
                "{\"tenantId\":\"" + json(ctx.tenantId()) + "\",\"itemId\":\"" + i.id() + "\",\"assignee\":\"" + json(i.assignee()) + "\",\"chatMessageIds\":[" + ids
                        + "],\"patientId\":\"" + json(i.patientId()) + "\",\"status\":\"" + i.status().db() + "\"}");
    }

    private static String json(String v) { return v == null ? "" : v.replace("\\", "\\\\").replace("\"", "\\\""); }

    private static long version(String ifMatch) {
        if (ifMatch == null || ifMatch.isBlank()) throw new Failure(Kind.INVALID, "If-Match header (the item version) is required");
        try { return Long.parseLong(ifMatch.trim().replace("W/", "").replace("\"", "")); } catch (NumberFormatException e) { throw new Failure(Kind.INVALID, "If-Match must be the integer item version"); }
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
}
