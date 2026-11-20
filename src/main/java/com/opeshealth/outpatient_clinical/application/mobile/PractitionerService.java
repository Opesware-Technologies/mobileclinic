package com.opeshealth.outpatient_clinical.application.mobile;

import com.opeshealth.outpatient_clinical.application.OutpatientEvents;
import com.opeshealth.outpatient_clinical.application.mobile.PractitionerReadModel.Acknowledgement;
import com.opeshealth.outpatient_clinical.application.mobile.PractitionerReadModel.Scope;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Mobile practitioner app (flag api.mobile_practitioner): the role home dashboard and lab-result acknowledgement.
 *
 * <p>Dashboard: counts only, per role the caller holds (admin sees every tile). No clinical threshold is defined here: "due" and "overdue" eMAR doses use the
 * clinic's own eMAR administration window (orders_medication.emar_config); without it those tiles say {@code not_configured}. Early-warning (NEWS2) alerts are
 * {@code not_available}: NEWS2 is computed on request by inpatient-acute and no evaluation is stored, so there is nothing to count.
 *
 * <p>Acknowledgement: a clinician acknowledges a COMPLETED lab result at the order version they saw (If-Match = lab order version, 412 when the result was
 * corrected since). Append-only; one acknowledgement per (order version, clinician). Roles are placeholders (D37).
 *
 * <p>Closed loop (C-12): only the ORDERING clinician (lab_order.requested_by_actor) or a covering clinician / delegate the ordering clinician has active at the
 * time of acknowledgement ({@link ResultLoopService}) may acknowledge; anyone else gets 403. The capacity is stored with the acknowledgement.
 */
public class PractitionerService {
    public static final Set<String> DASHBOARD_ROLES = Set.of("admin", "clinician", "triage_nurse", "pharmacist", "lab_technician");
    public static final Set<String> ACK_ROLES = Set.of("clinician");
    public static final Set<String> ACK_READ_ROLES = Set.of("admin", "clinician");

    public enum TileStatus { OK, NOT_CONFIGURED, NOT_AVAILABLE;
        public String db() { return name().toLowerCase(); } }
    public record Tile(String key, String role, Long count, TileStatus status, String note) {}
    public record Dashboard(Instant generatedAt, String facilityId, List<String> roles, Integer emarWindowMinutes, List<Tile> tiles) {}

    private final TenantScopedTransactions tx;
    private final PractitionerReadModel read;
    private final OutpatientEvents events;
    private final IdempotencyKeys idempotency;
    private final AuditRecorder audit;
    private final Clock clock;

    public PractitionerService(TenantScopedTransactions tx, PractitionerReadModel read, OutpatientEvents events, IdempotencyKeys idempotency, AuditRecorder audit, Clock clock) {
        this.tx = tx; this.read = read; this.events = events; this.idempotency = idempotency; this.audit = audit == null ? AuditRecorder.NONE : audit; this.clock = clock;
    }

    private com.opeshealth.outpatient_clinical.application.worklist.WorklistService worklist;

    /** Wave 6: a result acknowledgement also upserts the acknowledger's worklist item (dedupe by source) with a result_ack link. */
    public PractitionerService withWorklist(com.opeshealth.outpatient_clinical.application.worklist.WorklistService w) { this.worklist = w; return this; }

    public void authorizeDashboard(TenantContext ctx) { requireRole(ctx, DASHBOARD_ROLES); }
    public void authorizeAcknowledge(TenantContext ctx) { requireRole(ctx, ACK_ROLES); }

    public Dashboard dashboard(TenantContext ctx, String facilityId) {
        requireRole(ctx, DASHBOARD_ROLES);
        if (facilityId != null && (facilityId.isBlank() || facilityId.length() > 64)) throw new Failure(Kind.INVALID, "invalid facilityId");
        if (facilityId != null && !ctx.canAccessFacility(facilityId)) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        Scope scope = facilityId != null ? new Scope(Set.of(facilityId), true) : new Scope(ctx.allowedFacilityIds(), false);
        boolean admin = ctx.hasRole("admin");
        List<String> roles = new ArrayList<>();
        for (String r : List.of("triage_nurse", "clinician", "pharmacist", "lab_technician")) if (admin || ctx.hasRole(r)) roles.add(r);
        Instant now = now();
        String t = ctx.tenantId();
        return tx.execute(ctx, () -> {
            Integer window = read.emarWindowMinutes(t).orElse(null);
            Map<String, Tile> tiles = new LinkedHashMap<>();
            for (String role : roles) {
                switch (role) {
                    case "triage_nurse" -> {
                        put(tiles, ok("queue_waiting", role, read.queueTickets(t, scope, "waiting")));
                        put(tiles, ok("worklist_triage_open", role, read.openWorklist(t, scope, "triage", Set.of())));
                        if (window == null) {
                            put(tiles, new Tile("emar_doses_due", role, null, TileStatus.NOT_CONFIGURED, "The clinic has not configured its eMAR administration window"));
                            put(tiles, new Tile("emar_doses_overdue", role, null, TileStatus.NOT_CONFIGURED, "The clinic has not configured its eMAR administration window"));
                        } else {
                            Instant edge = now.minus(window, ChronoUnit.MINUTES);
                            put(tiles, ok("emar_doses_due", role, read.scheduledDoses(t, scope, edge, now.plus(window, ChronoUnit.MINUTES))));
                            put(tiles, ok("emar_doses_overdue", role, read.scheduledDoses(t, scope, null, edge)));
                        }
                        put(tiles, new Tile("early_warning_alerts", role, null, TileStatus.NOT_AVAILABLE, "NEWS2 is stored with each triage vitals set, but the clinic has not defined the window an alert stays open, so there is no alert count"));
                    }
                    case "clinician" -> {
                        put(tiles, ok("queue_waiting", role, read.queueTickets(t, scope, "waiting")));
                        put(tiles, ok("worklist_doctor_open", role, read.openWorklist(t, scope, "doctor", Set.of())));
                        put(tiles, ok("critical_results_unacknowledged", role, read.criticalResultsUnacknowledged(t, scope)));
                        put(tiles, ok("inbox_unsigned_mine", role, read.unsignedInboxTasks(t, scope, ctx.actorId())));
                    }
                    case "pharmacist" -> {
                        put(tiles, ok("worklist_pharmacy_open", role, read.openWorklist(t, scope, "pharmacy", Set.of())));
                        put(tiles, ok("worklist_pharmacy_urgent", role, read.openWorklist(t, scope, "pharmacy", Set.of("urgent", "stat"))));
                    }
                    case "lab_technician" -> {
                        put(tiles, ok("lab_orders_pending", role, read.labOrders(t, scope, Set.of("pending"), Set.of())));
                        put(tiles, ok("lab_orders_in_progress", role, read.labOrders(t, scope, Set.of("in_progress"), Set.of())));
                        put(tiles, ok("lab_orders_stat_open", role, read.labOrders(t, scope, Set.of("pending", "in_progress"), Set.of("stat_emergency"))));
                        put(tiles, ok("worklist_lab_open", role, read.openWorklist(t, scope, "lab", Set.of())));
                    }
                    default -> { }
                }
            }
            return new Dashboard(now, facilityId, roles, window, List.copyOf(tiles.values()));
        });
    }

    public Acknowledgement acknowledge(TenantContext ctx, String labOrderId, String ifMatch, String idempotencyKey, String note) {
        requireRole(ctx, ACK_ROLES);
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new Failure(Kind.INVALID, "Idempotency-Key header is required");
        if (ifMatch == null || ifMatch.isBlank()) throw new Failure(Kind.INVALID, "If-Match header (the lab order version you reviewed) is required");
        long version;
        try { version = Long.parseLong(ifMatch.trim().replace("\"", "")); } catch (NumberFormatException e) { throw new Failure(Kind.INVALID, "If-Match must be the integer lab order version"); }
        if (note != null && note.length() > 1000) throw new Failure(Kind.INVALID, "note too long (max 1000)");
        String n = note == null || note.isBlank() ? null : note;
        String hash = IdempotencyKeys.sha256("result-ack|" + labOrderId + "|" + version + "|" + n);
        return tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                var a = read.acknowledgement(ctx.tenantId(), prior.get().resultId()).orElseThrow(() -> new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource"));
                if (!ctx.canAccessFacility(a.facilityId())) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
                return a;
            }
            var lo = loadOrder(ctx, labOrderId);
            if (!"completed".equals(lo.status())) throw new Failure(Kind.STATE_CONFLICT, "only a completed lab result can be acknowledged");
            if (lo.version() != version) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current lab order version " + lo.version());
            String actingAs = actingAs(ctx.tenantId(), lo, ctx.actorId(), now());
            if (actingAs == null) throw new Failure(Kind.FORBIDDEN, "only the ordering clinician, or their covering clinician or delegate, can acknowledge this result");
            if (read.acknowledged(ctx.tenantId(), lo.id(), lo.version(), ctx.actorId())) throw new Failure(Kind.STATE_CONFLICT, "you already acknowledged this version of the result");
            var a = new Acknowledgement(UUID.randomUUID().toString(), lo.id(), lo.version(), lo.facilityId(), lo.patientId(), ctx.actorId(), now(), n, actingAs);
            read.insertAcknowledgement(ctx.tenantId(), a);
            record(ctx, lo, a, "Lab result acknowledged (order version " + a.orderVersion() + ")");
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, a.id());
            return a;
        });
    }

    /** Event, audit (RESULT_ACK intent; existing action UPDATE_LAB_ORDER until the vocabulary has RESULT_ACK) and the worklist upsert, inside the acknowledging transaction. */
    private void record(TenantContext ctx, PractitionerReadModel.LabResultRef lo, Acknowledgement a, String details) {
        events.publish(ctx, a.facilityId(), a.id(), "result_acknowledgement", "outpatient_clinical.result_acknowledgement.recorded",
                "{\"acknowledgementId\":\"" + a.id() + "\",\"labOrderId\":\"" + a.labOrderId() + "\",\"orderVersion\":" + a.orderVersion() + ",\"patientId\":\"" + a.patientId()
                        + "\",\"critical\":" + lo.hasCritical() + "}");
        audit.record(ctx, a.facilityId(), "UPDATE_LAB_ORDER", a.labOrderId(), details);
        if (worklist != null) worklist.upsert(ctx, new com.opeshealth.outpatient_clinical.application.worklist.WorklistService.Upsert(a.facilityId(), a.patientId(),
                com.opeshealth.outpatient_clinical.domain.worklist.WorklistItem.SourceType.LAB_RESULT, a.labOrderId(), String.valueOf(a.orderVersion()),
                com.opeshealth.outpatient_clinical.domain.worklist.WorklistItem.Origin.RESULT_LOOP,
                lo.hasCritical() ? com.opeshealth.outpatient_clinical.domain.inbox.InboxTask.Priority.CRITICAL : com.opeshealth.outpatient_clinical.domain.inbox.InboxTask.Priority.ROUTINE,
                null, null, com.opeshealth.outpatient_clinical.domain.worklist.WorklistItem.LinkType.RESULT_ACK, a.id()));
    }

    /**
     * A Health Chat acknowledgement of a message quoting this lab result counts as the result acknowledgement (tenant setting chat_ack_counts_as_result_ack, checked
     * by the caller) when, and only when, the acknowledger could acknowledge it here: clinician role, completed result, ordering / covering / delegate, not already
     * acknowledged at the current version. Otherwise nothing happens (empty) and the chat acknowledgement still stands. Joins the caller's transaction, so the
     * escalation timer stops atomically with the chat ack.
     */
    public java.util.Optional<Acknowledgement> acknowledgeFromChat(TenantContext ctx, String labOrderId, String chatMessageId) {
        if (ctx.roles().stream().noneMatch(ACK_ROLES::contains) || labOrderId == null || labOrderId.isBlank() || labOrderId.length() > 120) return java.util.Optional.empty();
        return tx.execute(ctx, () -> {
            var lo = read.labOrder(ctx.tenantId(), labOrderId).orElse(null);
            if (lo == null || !ctx.canAccessFacility(lo.facilityId()) || !"completed".equals(lo.status())) return java.util.Optional.<Acknowledgement>empty();
            String actingAs = actingAs(ctx.tenantId(), lo, ctx.actorId(), now());
            if (actingAs == null || read.acknowledged(ctx.tenantId(), lo.id(), lo.version(), ctx.actorId())) return java.util.Optional.<Acknowledgement>empty();
            var a = new Acknowledgement(UUID.randomUUID().toString(), lo.id(), lo.version(), lo.facilityId(), lo.patientId(), ctx.actorId(), now(), null, actingAs);
            read.insertAcknowledgement(ctx.tenantId(), a);
            record(ctx, lo, a, "Lab result acknowledged via Health Chat message " + chatMessageId + " (order version " + a.orderVersion() + ")");
            return java.util.Optional.of(a);
        });
    }

    /** {patientId, facilityId} of a lab result, for attaching a worklist item to it (no clinical content). Joins the caller's transaction. */
    public java.util.Optional<String[]> labResultContext(TenantContext ctx, String labOrderId) {
        if (labOrderId == null || labOrderId.isBlank() || labOrderId.length() > 120) return java.util.Optional.empty();
        return tx.execute(ctx, () -> read.labOrder(ctx.tenantId(), labOrderId).map(lo -> new String[] {lo.patientId(), lo.facilityId()}));
    }

    /** Whether {@code actor} could acknowledge this lab result now (ordering / covering / delegate). Joins the caller's transaction. */
    public boolean entitled(TenantContext ctx, String labOrderId, String actor) {
        return tx.execute(ctx, () -> read.labOrder(ctx.tenantId(), labOrderId).filter(lo -> ctx.canAccessFacility(lo.facilityId()))
                .map(lo -> actingAs(ctx.tenantId(), lo, actor, now()) != null).orElse(false));
    }

    public List<Acknowledgement> acknowledgements(TenantContext ctx, String labOrderId) {
        requireRole(ctx, ACK_READ_ROLES);
        return tx.execute(ctx, () -> read.acknowledgements(ctx.tenantId(), loadOrder(ctx, labOrderId).id()));
    }

    /** "ordering", "covering", "delegate" or null when the actor may not acknowledge. Runs inside the tenant transaction. */
    String actingAs(String tenantId, PractitionerReadModel.LabResultRef lo, String actor, Instant at) {
        if (actor == null) return null;
        if (actor.equals(lo.orderingActor())) return "ordering";
        return read.activeCovers(tenantId, lo.orderingActor(), at).stream().filter(c -> c.coverActor().equals(actor)).map(PractitionerReadModel.Cover::kind)
                .sorted().findFirst().orElse(null);   // "covering" sorts before "delegate"
    }

    PractitionerReadModel.LabResultRef loadOrder(TenantContext ctx, String id) {
        if (id == null || id.isBlank() || id.length() > 120) throw new Failure(Kind.NOT_FOUND, "lab order not found");
        var lo = read.labOrder(ctx.tenantId(), id).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "lab order not found"));
        if (!ctx.canAccessFacility(lo.facilityId())) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return lo;
    }

    private static Tile ok(String key, String role, long n) { return new Tile(key, role, n, TileStatus.OK, null); }
    private static void put(Map<String, Tile> m, Tile t) { m.putIfAbsent(t.key(), t); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }
}
