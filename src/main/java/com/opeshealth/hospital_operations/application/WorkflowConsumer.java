package com.opeshealth.hospital_operations.application;

import com.opeshealth.hospital_operations.application.WorkflowFeed.FeedEvent;
import com.opeshealth.hospital_operations.domain.Workflow.*;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * The in-process, transactional, idempotent hand-offs of the clinic workflow (D370, D371). It consumes other modules' outbox events (through the {@link WorkflowFeed} port; no foreign
 * table is ever read) and, per event and in ONE transaction: marks the event processed (primary key, so a replay does nothing), then creates/closes worklist items and posts charges.
 * A failing event rolls back as a whole and is retried by the next run. Ordered per event type with an offset; to survive transactions that commit out of timestamp order the read restarts
 * {@code lookback} before the offset (already processed events are skipped by the processed table, so this is safe).
 *
 * <pre>
 * patient registered          -> triage queue item
 * pre-consult (triage) saved  -> closes the triage item, doctor queue item (priority from the stored acuity)
 * encounter saved             -> closes the doctor item, one PHARMACY item per prescribed line
 * lab order ordered/cancelled -> LAB queue item / cancelled;  lab result recorded -> item done + lab charge
 * radiology ordered/completed -> IMAGING queue item;          study completed -> item done + imaging charge
 * admission admitted/discharged -> closes the admission request, opens/closes the inpatient stay (bed-days)
 * charge posted / payment     -> CASHIER queue item opened / closed when the invoice is paid
 * encounter saved (revenue ON) -> ONE consultation charge per encounter (source key consult:&lt;encounter&gt;; tariff/catalogue ref "consultation")
 * </pre>
 */
public class WorkflowConsumer {
    public static final String SYSTEM_ROLE = "system";
    public static final String T_REGISTERED = "patient_access.patient.registered";
    public static final String T_PRECONSULT = "outpatient_clinical.preconsult.recorded";
    public static final String T_ENCOUNTER = "outpatient_clinical.encounter.recorded";
    public static final String T_LAB_ORDERED = "diagnostics.lab_order.ordered";
    public static final String T_LAB_CANCELLED = "diagnostics.lab_order.cancelled";
    public static final String T_LAB_RESULT = "diagnostics.lab_result.recorded";
    public static final String T_RAD_ORDERED = "diagnostics.radiology_study.ordered";
    public static final String T_RAD_DONE = "diagnostics.radiology_study.completed";
    public static final String T_ADMITTED = "inpatient_acute.admission.admitted";
    public static final String T_DISCHARGED = "inpatient_acute.admission.discharged";
    public static final String T_CHARGE = "revenue_cycle.charge.posted";
    public static final String T_PAYMENT = "revenue_cycle.payment.recorded";

    public record Result(int events, int charges) {}

    private final TenantScopedTransactions tx;
    private final WorkflowRepository repo;
    private final WorkflowFeed feed;
    private final PatientDirectory patients;
    private final ChargePort charges;
    private final java.time.Clock clock;
    private final ZoneId zone;
    private final long lookbackSeconds;

    public WorkflowConsumer(TenantScopedTransactions tx, WorkflowRepository repo, WorkflowFeed feed, PatientDirectory patients, ChargePort charges, java.time.Clock clock, ZoneId zone, long lookbackSeconds) {
        this.tx = tx; this.repo = repo; this.feed = feed; this.patients = patients; this.charges = charges; this.clock = clock; this.zone = zone; this.lookbackSeconds = Math.max(0, lookbackSeconds);
    }

    /** Processes up to {@code limit} new events PER event type for the tenant in {@code ctx}. {@code chargesEnabled=false} (revenue module off) leaves the charge-producing events unconsumed. */
    public Result drain(TenantContext ctx, int limit, boolean chargesEnabled) {
        if (!ctx.hasRole(SYSTEM_ROLE)) throw new OperationsException(OperationsException.Kind.FORBIDDEN, "the workflow consumer runs as the system identity");
        int events = 0;
        seedConsultChargeOffset(ctx);
        int[] charged = {0};
        events += drainType(ctx, T_REGISTERED, limit, this::onRegistered);
        events += drainType(ctx, T_PRECONSULT, limit, this::onPreconsult);
        events += drainType(ctx, T_ENCOUNTER, limit, this::onEncounter);
        events += drainType(ctx, T_LAB_ORDERED, limit, this::onLabOrdered);
        events += drainType(ctx, T_LAB_CANCELLED, limit, (c, e) -> repo.closeByDedupe(c.tenantId(), "lab:" + e.aggregateId(), Status.CANCELLED, now(), c.actorId(), null));
        events += drainType(ctx, T_RAD_ORDERED, limit, this::onRadOrdered);
        events += drainType(ctx, T_ADMITTED, limit, this::onAdmitted);
        events += drainType(ctx, T_DISCHARGED, limit, this::onDischarged);
        events += drainType(ctx, T_CHARGE, limit, this::onChargePosted);
        events += drainType(ctx, T_PAYMENT, limit, this::onPayment);
        if (chargesEnabled) {
            events += drainType(ctx, T_LAB_RESULT, limit, (c, e) -> { onLabResult(c, e); charged[0]++; });
            events += drainType(ctx, T_RAD_DONE, limit, (c, e) -> { onRadDone(c, e); charged[0]++; });
            // Separate consumer key: the worklist side of the encounter event (above) is consumed even with revenue OFF; the charge side waits for revenue ON.
            events += drainType(ctx, T_ENCOUNTER, CONSULT_CHARGE_CONSUMER, limit, (c, e) -> { if (onConsultationCharge(c, e)) charged[0]++; });
        }
        return new Result(events, charged[0]);
    }

    /** Consumer key of the consultation-charge side of the encounter event (its own offset and processed rows). */
    public static final String CONSULT_CHARGE_CONSUMER = "wf:charge:" + T_ENCOUNTER;
    /** Catalogue / tariff reference the consultation charge is priced from (clinic-configured; unpriced when absent, never defaulted). */
    public static final String CONSULTATION_REF = "consultation";

    /**
     * The consultation charge was added after tenants were already live: so that switching it on never bills historical encounters, a tenant whose worklist side already consumed
     * encounter events starts the charge side at that same offset (once; it runs before the worklist drain). A tenant with no history starts at the beginning, like every other consumer.
     */
    private void seedConsultChargeOffset(TenantContext ctx) {
        tx.execute(ctx, () -> {
            if (repo.offset(ctx.tenantId(), CONSULT_CHARGE_CONSUMER).isPresent()) return null;
            repo.offset(ctx.tenantId(), "wf:" + T_ENCOUNTER).ifPresent(o -> repo.saveOffset(ctx.tenantId(), CONSULT_CHARGE_CONSUMER, o.at(), o.eventId()));
            return null;
        });
    }

    private int drainType(TenantContext ctx, String type, int limit, BiConsumer<TenantContext, FeedEvent> handler) {
        return drainType(ctx, type, "wf:" + type, limit, handler);
    }

    private int drainType(TenantContext ctx, String type, String consumerKey, int limit, BiConsumer<TenantContext, FeedEvent> handler) {
        var offset = tx.execute(ctx, () -> repo.offset(ctx.tenantId(), consumerKey));
        Instant at = offset.map(o -> o.at().minusSeconds(lookbackSeconds)).orElse(null);
        String id = offset.isPresent() ? "" : null;
        Instant maxAt = offset.map(WorkflowRepository.Offset::at).orElse(null);
        String maxId = offset.map(WorkflowRepository.Offset::eventId).orElse(null);
        int applied = 0, scanned = 0;
        outer:
        while (scanned < 5000) {
            List<FeedEvent> page = feed.after(ctx, type, at, id, 200);
            if (page.isEmpty()) break;
            for (FeedEvent e : page) {
                scanned++;
                boolean did = tx.execute(ctx, () -> {
                    if (!repo.markProcessed(ctx.tenantId(), consumerKey, e.eventId())) return false;
                    handler.accept(ctx, e);
                    return true;
                });
                if (did) applied++;
                at = e.occurredAt(); id = e.eventId();
                if (maxAt == null || e.occurredAt().isAfter(maxAt) || (e.occurredAt().equals(maxAt) && e.eventId().compareTo(maxId) > 0)) { maxAt = e.occurredAt(); maxId = e.eventId(); }
                if (applied >= limit) break outer;
            }
        }
        if (maxAt != null && (offset.isEmpty() || !offset.get().at().equals(maxAt) || !offset.get().eventId().equals(maxId))) {
            Instant fa = maxAt; String fi = maxId;
            tx.execute(ctx, () -> { repo.saveOffset(ctx.tenantId(), consumerKey, fa, fi); return null; });
        }
        return applied;
    }

    // ---- handlers (each runs inside the per-event transaction) -----------------------------------------------------------------
    private void onRegistered(TenantContext ctx, FeedEvent e) {
        String patientId = e.str("patientId");
        if (patientId == null) return;
        item(ctx, e, Queue.TRIAGE, "triage:" + patientId, patientId, "patient", patientId, "Triage: newly registered patient", Priority.ROUTINE, null, Map.of());
    }

    private void onPreconsult(TenantContext ctx, FeedEvent e) {
        String patientId = e.str("patientId");
        if (patientId == null) return;
        repo.closeOpenForPatient(ctx.tenantId(), Queue.TRIAGE, patientId, now(), ctx.actorId());
        String acuity = e.str("acuity");
        Priority p = "emergency".equals(acuity) ? Priority.STAT : "urgent".equals(acuity) ? Priority.URGENT : Priority.ROUTINE;
        Map<String, String> d = new LinkedHashMap<>();
        if (acuity != null) d.put("acuity", acuity);
        item(ctx, e, Queue.DOCTOR, "doctor:" + e.aggregateId(), patientId, "preconsult", e.aggregateId(), "Consultation: triage completed", p, null, d);
    }

    @SuppressWarnings("unchecked")
    private void onEncounter(TenantContext ctx, FeedEvent e) {
        String patientId = e.str("patientId");
        String enc = e.str("encounterId") == null ? e.aggregateId() : e.str("encounterId");
        if (patientId == null) return;
        repo.closeOpenForPatient(ctx.tenantId(), Queue.DOCTOR, patientId, now(), ctx.actorId());
        Object rx = e.payload().get("prescriptions");
        if (!(rx instanceof List<?> lines)) return;
        for (int i = 0; i < lines.size(); i++) {
            if (!(lines.get(i) instanceof Map<?, ?> raw)) continue;
            Map<String, Object> l = (Map<String, Object>) raw;
            int qty = l.get("quantity") instanceof Number n ? n.intValue() : 0;
            if (qty <= 0) continue;
            String name = l.get("medicationName") == null ? String.valueOf(l.get("medicationId")) : String.valueOf(l.get("medicationName"));
            Map<String, String> d = new LinkedHashMap<>();
            for (String k : List.of("medicationId", "medicationName", "dosage", "frequency", "durationDays")) if (l.get(k) != null) d.put(k, String.valueOf(l.get(k)));
            d.put("encounterId", enc);
            item(ctx, e, Queue.PHARMACY, "rx:" + enc + ":" + i, patientId, "encounter", enc, "Dispense " + qty + " x " + name, Priority.ROUTINE, qty, d);
        }
    }

    /** Server-side consultation charge (replaces the client-built invoice of the consultation screen in API mode). Idempotent per encounter. */
    private boolean onConsultationCharge(TenantContext ctx, FeedEvent e) {
        String patientId = e.str("patientId");
        if (patientId == null) return false;
        String enc = e.str("encounterId") == null ? e.aggregateId() : e.str("encounterId");
        charges.post(ctx, new ChargePort.Charge(patientId, ChargePort.Kind.SERVICE, List.of(CONSULTATION_REF), "Consultation", 1, "consult:" + enc));
        return true;
    }

    private void onLabOrdered(TenantContext ctx, FeedEvent e) {
        String patientId = e.str("patientId");
        if (patientId == null) return;
        String urgency = e.str("urgency");
        Priority p = "stat_emergency".equals(urgency) ? Priority.STAT : "urgent".equals(urgency) ? Priority.URGENT : Priority.ROUTINE;
        Map<String, String> d = new LinkedHashMap<>();
        for (String k : List.of("accession", "testName", "category", "urgency")) if (e.str(k) != null) d.put(k, e.str(k));
        item(ctx, e, Queue.LAB, "lab:" + e.aggregateId(), patientId, "lab_order", e.aggregateId(), "Lab: " + (e.str("testName") == null ? "test" : e.str("testName")), p, null, d);
    }

    private void onLabResult(TenantContext ctx, FeedEvent e) {
        String patientId = e.str("patientId");
        repo.closeByDedupe(ctx.tenantId(), "lab:" + e.aggregateId(), Status.DONE, now(), ctx.actorId(), null);
        if (patientId == null) return;
        String test = e.str("testName") == null ? "lab test" : e.str("testName");
        charges.post(ctx, new ChargePort.Charge(patientId, ChargePort.Kind.LAB_TEST, List.of(test), "Lab test: " + test, 1, "event:" + e.eventId()));
    }

    private void onRadOrdered(TenantContext ctx, FeedEvent e) {
        String patientId = e.str("patientId");
        if (patientId == null) return;
        Map<String, String> d = new LinkedHashMap<>();
        for (String k : List.of("studyNumber", "type", "bodyPart")) if (e.str(k) != null) d.put(k, e.str(k));
        item(ctx, e, Queue.IMAGING, "img:" + e.aggregateId(), patientId, "radiology_study", e.aggregateId(), "Imaging: " + e.str("type") + " " + e.str("bodyPart"), Priority.ROUTINE, null, d);
    }

    private void onRadDone(TenantContext ctx, FeedEvent e) {
        String patientId = e.str("patientId");
        repo.closeByDedupe(ctx.tenantId(), "img:" + e.aggregateId(), Status.DONE, now(), ctx.actorId(), null);
        if (patientId == null) return;
        String type = e.str("type") == null ? "imaging" : e.str("type");
        String part = e.str("bodyPart") == null ? "" : e.str("bodyPart");
        charges.post(ctx, new ChargePort.Charge(patientId, ChargePort.Kind.IMAGING, part.isBlank() ? List.of(type) : List.of(type + " " + part, type), ("Imaging: " + type + " " + part).trim(), 1, "event:" + e.eventId()));
    }

    private void onAdmitted(TenantContext ctx, FeedEvent e) {
        String patientId = e.str("patientId");
        if (patientId == null) return;
        repo.closeOpenForPatient(ctx.tenantId(), Queue.ADMISSION, patientId, now(), ctx.actorId());
        Instant admittedAt = e.str("admittedAt") == null ? e.occurredAt() : Instant.parse(e.str("admittedAt"));
        LocalDate d = admittedAt.atZone(zone).toLocalDate();
        repo.upsertStay(ctx.tenantId(), new Stay(e.aggregateId(), e.facilityId(), patientId, e.str("wardCategory") == null ? "" : e.str("wardCategory"), d, null, d));
    }

    private void onDischarged(TenantContext ctx, FeedEvent e) {
        Instant at = e.str("dischargedAt") == null ? e.occurredAt() : Instant.parse(e.str("dischargedAt"));
        repo.dischargeStay(ctx.tenantId(), e.aggregateId(), at.atZone(zone).toLocalDate());
        String patientId = e.str("patientId");
        if (patientId != null) repo.closeOpenForPatient(ctx.tenantId(), Queue.ADMISSION, patientId, now(), ctx.actorId());
    }

    private void onChargePosted(TenantContext ctx, FeedEvent e) {
        String invoiceId = e.str("invoiceId"), patientId = e.str("patientId");
        if (invoiceId == null || patientId == null) return;
        item(ctx, e, Queue.CASHIER, "cashier:" + invoiceId, patientId, "invoice", invoiceId, "Open bill", Priority.ROUTINE, null, Map.of());
    }

    private void onPayment(TenantContext ctx, FeedEvent e) {
        if (!"paid".equals(e.str("invoiceStatus")) || e.str("invoiceId") == null) return;
        repo.closeByDedupe(ctx.tenantId(), "cashier:" + e.str("invoiceId"), Status.DONE, now(), ctx.actorId(), null);
    }

    private void item(TenantContext ctx, FeedEvent e, Queue q, String dedupe, String patientId, String refType, String refId, String title, Priority p, Integer qty, Map<String, String> detail) {
        String name = "";
        try { name = patients.find(ctx, patientId).map(s -> s.fullName()).orElse(""); } catch (RuntimeException ignored) { /* an unreadable patient never blocks the hand-off; the item still carries the patient id */ }
        Instant now = now();
        repo.insertIfAbsent(ctx.tenantId(), new WorkItem(UUID.randomUUID().toString(), e.facilityId(), q, dedupe, patientId, name, refType, refId, title, p, qty, detail, Status.OPEN, now, now, null, null, 1));
    }

    private Instant now() { return Instant.now(clock).truncatedTo(java.time.temporal.ChronoUnit.MICROS); }
}
