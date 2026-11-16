package com.opeshealth.outpatient_clinical.application.emergency;

import com.opeshealth.outpatient_clinical.application.OutpatientEvents;
import com.opeshealth.outpatient_clinical.application.PatientDirectory;
import com.opeshealth.outpatient_clinical.domain.emergency.Broadcast.*;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Module 20 emergency broadcast (code blue/red/yellow/black/pink, trauma). Role before body; tenant by RLS; facility on every call and replay; trigger is idempotent
 * (Idempotency-Key); stand-down needs If-Match; every write is audited and publishes an ids-only outbox event (no patient name, no notes). Roles are placeholders
 * (docs/CLINICAL_REVIEW_TODO.md): responders trigger, acknowledge and tick the checklist; admin or clinician stands down; admin configures checklist templates.
 */
public class BroadcastService {
    public static final Set<String> RESPOND_ROLES = Set.of("admin", "clinician", "triage_nurse");
    public static final Set<String> STAND_DOWN_ROLES = Set.of("admin", "clinician");
    public static final Set<String> CONFIGURE_ROLES = Set.of("admin");

    public record TriggerInput(String facilityId, Code code, String title, String location, String wardId, String patientId, String notes) {}

    private final TenantScopedTransactions tx;
    private final BroadcastRepository repo;
    private final PatientDirectory patients;
    private final OutpatientEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public BroadcastService(TenantScopedTransactions tx, BroadcastRepository repo, PatientDirectory patients, OutpatientEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public BroadcastService withAudit(AuditRecorder a) { this.audit = java.util.Objects.requireNonNull(a, "audit"); return this; }

    public void authorizeRespond(TenantContext ctx) { requireRole(ctx, RESPOND_ROLES); }
    public void authorizeConfigure(TenantContext ctx) { requireRole(ctx, CONFIGURE_ROLES); }

    // ---- configuration ---------------------------------------------------------------------------------------------------------------
    public List<Template> templates(TenantContext ctx) {
        requireRole(ctx, CONFIGURE_ROLES);
        return tx.execute(ctx, () -> repo.templates(ctx.tenantId()));
    }

    /** Creates (ifMatch null) or replaces (ifMatch = current version) the checklist template of a code. An empty list is allowed (no checklist). */
    public Template putTemplate(TenantContext ctx, Code code, Long ifMatch, List<String> items) {
        requireRole(ctx, CONFIGURE_ROLES);
        if (code == null) throw invalid("code is required");
        if (items == null) throw invalid("items is required");
        if (items.size() > 30) throw invalid("at most 30 items");
        List<String> clean = new ArrayList<>();
        for (String s : items) clean.add(required(s, 300, "item"));
        return tx.execute(ctx, () -> {
            var cur = repo.template(ctx.tenantId(), code, true);
            Instant now = now();
            Template next;
            if (cur.isEmpty()) {
                if (ifMatch != null) throw new Failure(Kind.VERSION_CONFLICT, "template does not exist; omit If-Match to create it");
                next = new Template(code, clean, ctx.actorId(), now, 1);
                repo.insertTemplate(ctx.tenantId(), next);
            } else {
                if (ifMatch == null) throw new Failure(Kind.VERSION_CONFLICT, "If-Match is required to change an existing template");
                if (cur.get().version() != ifMatch) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + cur.get().version());
                next = new Template(code, clean, ctx.actorId(), now, ifMatch + 1);
                if (!repo.updateTemplate(ctx.tenantId(), next, ifMatch)) throw new Failure(Kind.VERSION_CONFLICT, "template changed concurrently");
            }
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", "emergency-template:" + code.db(), "Emergency checklist template " + code.db() + " version " + next.version());
            return next;
        });
    }

    // ---- broadcast ---------------------------------------------------------------------------------------------------------------------
    /** Starts a broadcast; the initiator is recorded as the first acknowledgement (as in the TypeScript) and the code's checklist template is snapshotted. */
    public Detail trigger(TenantContext ctx, TriggerInput in, String idempotencyKey) {
        requireRole(ctx, RESPOND_ROLES);
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw invalid("Idempotency-Key header is required");
        if (in == null) throw invalid("body is required");
        if (in.code() == null) throw invalid("code is required");
        String facility = required(in.facilityId(), 64, "facilityId"), title = required(in.title(), 200, "title"), location = required(in.location(), 200, "location");
        String ward = optional(in.wardId(), 120, "wardId"), notes = optional(in.notes(), 2000, "notes"), patientId = optional(in.patientId(), 120, "patientId");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("emgbc|" + in);
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                Header replayed = repo.find(ctx.tenantId(), prior.get().resultId(), false).orElseThrow(() -> new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource"));
                requireFacility(ctx, replayed.facilityId());                                       // facility re-check on replay
                return detail(ctx, replayed);
            }
            requireFacility(ctx, facility);
            if (patientId != null) {
                PatientSummary pt = patients.find(ctx, patientId).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "patient not found"));
                if (!facility.equals(pt.facilityId())) throw invalid("the patient belongs to another facility");
            }
            Instant now = now();
            Header h = new Header(UUID.randomUUID().toString(), facility, in.code(), title, location, ward, patientId, notes, Status.ACTIVE, ctx.actorId(), role(ctx), now, null, null, now, 1);
            List<Item> items = new ArrayList<>();
            var tpl = repo.template(ctx.tenantId(), in.code(), false);
            if (tpl.isPresent()) for (int i = 0; i < tpl.get().items().size(); i++) items.add(new Item("chk-" + i, i, tpl.get().items().get(i), false, null, null));
            repo.insert(ctx.tenantId(), h, items, new Ack(ctx.actorId(), role(ctx), now));
            audit.record(ctx, facility, "GENERATE_DOCUMENT", h.id(), "Emergency broadcast " + h.id() + " " + h.code().db() + " started");
            publish(ctx, h, "started");
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, h.id());
            return detail(ctx, h);
        });
    }

    public Detail get(TenantContext ctx, String id) {
        requireRole(ctx, RESPOND_ROLES);
        return tx.execute(ctx, () -> detail(ctx, load(ctx, id, false)));
    }

    public BroadcastRepository.Page list(TenantContext ctx, Status status, String cursor, int limit) {
        requireRole(ctx, RESPOND_ROLES);
        return tx.execute(ctx, () -> repo.page(ctx.tenantId(), status, ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    /** One acknowledgement per actor (repeat is a no-op). The first acknowledgement by someone other than the initiator moves active -> acknowledged (TypeScript behaviour). */
    public Detail acknowledge(TenantContext ctx, String id) {
        requireRole(ctx, RESPOND_ROLES);
        return tx.execute(ctx, () -> {
            Header cur = load(ctx, id, true);
            if (cur.status() == Status.RESOLVED) throw new Failure(Kind.STATE_CONFLICT, "the broadcast is resolved");
            Instant now = now();
            if (repo.addAck(ctx.tenantId(), id, new Ack(ctx.actorId(), role(ctx), now))) {
                Header next = cur.status() == Status.ACTIVE && !ctx.actorId().equals(cur.initiatedBy()) ? with(cur, Status.ACKNOWLEDGED, null, null, now) : cur;
                if (next != cur && !repo.update(ctx.tenantId(), next, cur.version())) throw new Failure(Kind.VERSION_CONFLICT, "broadcast changed concurrently");
                audit.record(ctx, cur.facilityId(), "GENERATE_DOCUMENT", id, "Emergency broadcast " + id + " acknowledged");
                publish(ctx, next, "acknowledged");
            }
            return detail(ctx, load(ctx, id, false));
        });
    }

    /** Sets (not toggles) a checklist item, so a retry never flips it back. Allowed until the broadcast is resolved. */
    public Detail setChecklistItem(TenantContext ctx, String id, String itemId, Boolean checked) {
        requireRole(ctx, RESPOND_ROLES);
        if (checked == null) throw invalid("checked is required");
        return tx.execute(ctx, () -> {
            Header cur = load(ctx, id, true);
            if (cur.status() == Status.RESOLVED) throw new Failure(Kind.STATE_CONFLICT, "the broadcast is resolved");
            if (!repo.setItem(ctx.tenantId(), id, itemId, checked, checked ? ctx.actorId() : null, checked ? now() : null)) throw new Failure(Kind.NOT_FOUND, "checklist item not found");
            audit.record(ctx, cur.facilityId(), "GENERATE_DOCUMENT", id, "Emergency broadcast " + id + " checklist item " + itemId + (checked ? " checked" : " unchecked"));
            publish(ctx, cur, "checklist_updated");
            return detail(ctx, cur);
        });
    }

    public Detail standDown(TenantContext ctx, String id, long ifMatch) {
        requireRole(ctx, STAND_DOWN_ROLES);
        return tx.execute(ctx, () -> {
            Header cur = load(ctx, id, true);
            if (cur.version() != ifMatch) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + cur.version());
            if (cur.status() == Status.RESOLVED) throw new Failure(Kind.STATE_CONFLICT, "the broadcast is already resolved");
            Instant now = now();
            Header next = with(cur, Status.RESOLVED, ctx.actorId(), now, now);
            if (!repo.update(ctx.tenantId(), next, ifMatch)) throw new Failure(Kind.VERSION_CONFLICT, "broadcast changed concurrently");
            audit.record(ctx, cur.facilityId(), "GENERATE_DOCUMENT", id, "Emergency broadcast " + id + " stood down");
            publish(ctx, next, "resolved");
            return detail(ctx, load(ctx, id, false));
        });
    }

    // ---- helpers -----------------------------------------------------------------------------------------------------------------------
    private static Header with(Header h, Status s, String resolvedBy, Instant resolvedAt, Instant now) {
        return new Header(h.id(), h.facilityId(), h.code(), h.title(), h.location(), h.wardId(), h.patientId(), h.notes(), s, h.initiatedBy(), h.initiatedRole(), h.initiatedAt(), resolvedBy, resolvedAt, now, h.version() + 1);
    }

    private Header load(TenantContext ctx, String id, boolean forUpdate) {
        Header h = repo.find(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "broadcast not found"));
        requireFacility(ctx, h.facilityId());
        return h;
    }

    private Detail detail(TenantContext ctx, Header h) { return new Detail(h, repo.acks(ctx.tenantId(), h.id()), repo.items(ctx.tenantId(), h.id())); }

    private void publish(TenantContext ctx, Header h, String what) {
        events.publish(ctx, h.facilityId(), h.id(), "emergency_broadcast", "outpatient_clinical.emergency_broadcast." + what,
                "{\"broadcastId\":\"" + h.id() + "\",\"code\":\"" + h.code().db() + "\",\"status\":\"" + h.status().db() + "\",\"version\":" + h.version() + "}");
    }

    private static String role(TenantContext ctx) { return ctx.roles().stream().sorted().findFirst().orElse("unknown"); }
    private static void requireFacility(TenantContext ctx, String facility) { if (!ctx.canAccessFacility(facility)) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed"); }

    private static String required(String v, int max, String what) {
        if (v == null || v.isBlank()) throw invalid(what + " is required");
        if (v.length() > max) throw invalid(what + " too long (max " + max + ")");
        return v;
    }

    private static String optional(String v, int max, String what) { return v == null || v.isBlank() ? null : required(v, max, what); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
    private static Failure invalid(String m) { return new Failure(Kind.INVALID, m); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }
}
