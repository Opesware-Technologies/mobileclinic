package com.opeshealth.orders_medication.application;

import com.opeshealth.orders_medication.application.RxRepository.Page;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.domain.PrescribingGuard;
import com.opeshealth.orders_medication.domain.Rx;
import com.opeshealth.orders_medication.domain.Rx.Line;
import com.opeshealth.orders_medication.domain.Rx.Order;
import com.opeshealth.orders_medication.domain.Rx.State;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Prescription order lifecycle (W1, Q-C7): {@code ordered -> pharmacist_verified -> partially_dispensed | dispensed}, or {@code cancelled}; a pharmacist's rejection returns the order to the
 * prescriber. The order stays linked to the consultation (encounter). ONLY a licensed prescriber (role clinician, licence number and signature reference stored) creates or amends; ONLY a
 * pharmacist verifies, rejects, dispenses or takes a return. Stock is deducted ONLY here, for the quantity actually supplied (partial dispensing supported), through the stock service's ledger;
 * it is NEVER deducted when the consultation is saved. The invoice line comes from the quantity actually supplied, keyed by the dispensing id so it can never be billed twice. Role is checked
 * before the body; the tenant by RLS; the facility on every call and on every replay; every write is audited; writes are idempotent (Idempotency-Key) and use optimistic concurrency (If-Match).
 *
 * <p>Controlled drugs: PLACEHOLDER ONLY (docs/CLINICAL_REVIEW_TODO.md); no controlled-drug rule exists here. {@link PrescribingGuard} stays NOT_CONFIGURED: no dose, allergy or interaction check runs.
 */
public class RxService {
    public static final Set<String> PRESCRIBER_ROLES = Set.of("clinician");
    public static final Set<String> PHARMACIST_ROLES = Set.of("pharmacist");
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "pharmacist", "saas_admin");

    public record LineInput(String medicationId, String medicationName, String dosage, String frequency, Integer durationDays, Integer quantity, String instructions) {}
    public record CreateInput(String encounterId, List<LineInput> lines, String prescriberLicenceNumber, String signatureRef) {}
    public record AmendInput(List<LineInput> lines, String prescriberLicenceNumber, String signatureRef) {}
    public record DispenseItem(Integer lineNo, Integer quantity) {}
    public record ReturnItem(Integer lineNo, Integer quantity, String reason) {}
    /** {@code missing}: quantity asked for but not supplied because stock ran short (an open shortfall exists for the pharmacist). */
    public record DispenseResult(Order order, List<Rx.Dispensing> dispensings, int missing, boolean unpriced, boolean replay) {}
    public record WorklistDispensed(String lotId, String name, String unit, int requested, int deducted, int missing, boolean replay) {}

    private final TenantScopedTransactions tx;
    private final RxRepository repo;
    private final StockService stock;
    private final RxPorts.Consultations consultations;
    private final RxPorts.Billing billing;
    private final StockEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public RxService(TenantScopedTransactions tx, RxRepository repo, StockService stock, RxPorts.Consultations consultations, RxPorts.Billing billing, StockEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.stock = stock; this.consultations = consultations; this.billing = billing; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public RxService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    // ---- prescriber ------------------------------------------------------------------------------------------------------------
    public Order create(TenantContext ctx, CreateInput in, String idempotencyKey) {
        requireRole(ctx, PRESCRIBER_ROLES);
        requireKey(idempotencyKey);
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("rxcreate|" + in);
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new StockException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                Order replayed = repo.find(ctx.tenantId(), prior.get().resultId(), false).orElseThrow();
                requireFacility(ctx, replayed.facilityId());                                       // facility re-check on replay
                return replayed;
            }
            requireText(in.encounterId(), "encounterId");
            String licence = requireText(in.prescriberLicenceNumber(), "prescriberLicenceNumber", 80);
            String signature = requireText(in.signatureRef(), "signatureRef", 300);
            var consult = consultations.find(ctx, in.encounterId()).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "consultation not found"));
            requireFacility(ctx, consult.facilityId());
            Instant now = now();
            Order o = new Order(UUID.randomUUID().toString(), consult.facilityId(), consult.patientId(), consult.id(), State.ORDERED, Rx.Origin.NATIVE, ctx.actorId(), licence, signature,
                    null, null, null, null, null, null, ctx.actorId(), now, now, 1, lines(in.lines()));
            repo.insert(ctx.tenantId(), o);
            audit.record(ctx, o.facilityId(), "GENERATE_DOCUMENT", o.id(), "Prescription order " + o.id() + " created for consultation " + o.encounterId());
            events.publish(ctx, o.facilityId(), o.id(), "rx_order", "orders_medication.rx.ordered", "{\"orderId\":\"" + o.id() + "\",\"encounterId\":\"" + o.encounterId() + "\"}");
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, o.id());
            return repo.find(ctx.tenantId(), o.id(), false).orElseThrow();
        });
    }

    /** Only the prescriber amends, and only while the order is ordered or returned (rejected). The earlier version of the lines is kept. */
    public Order amend(TenantContext ctx, String id, long ifMatch, AmendInput in) {
        requireRole(ctx, PRESCRIBER_ROLES);
        return tx.execute(ctx, () -> {
            Order before = load(ctx, id, ifMatch);
            if (!before.state().amendable()) throw new StockException(Kind.CONFLICT, "an order that is " + before.state().db() + " cannot be amended");
            String licence = requireText(in.prescriberLicenceNumber(), "prescriberLicenceNumber", 80);
            String signature = requireText(in.signatureRef(), "signatureRef", 300);
            List<Line> next = lines(in.lines());
            Instant now = now();
            repo.insertRevision(ctx.tenantId(), id, snapshot(before), ctx.actorId(), now);
            repo.replaceLines(ctx.tenantId(), id, next);
            Order moved = new Order(before.id(), before.facilityId(), before.patientId(), before.encounterId(), State.ORDERED, before.origin(), ctx.actorId(), licence, signature, null, null, null, null,
                    before.legacyRef(), before.migratedAt(), before.createdBy(), before.createdAt(), now, before.version(), next);
            save(ctx, moved, ifMatch);
            audit.record(ctx, before.facilityId(), "GENERATE_DOCUMENT", id, "Prescription order " + id + " amended by the prescriber");
            events.publish(ctx, before.facilityId(), id, "rx_order", "orders_medication.rx.amended", "{\"orderId\":\"" + id + "\"}");
            return repo.find(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    /** The prescriber withdraws an order before anything was dispensed. */
    public Order cancel(TenantContext ctx, String id, long ifMatch, String reason) {
        requireRole(ctx, PRESCRIBER_ROLES);
        return tx.execute(ctx, () -> {
            Order before = load(ctx, id, ifMatch);
            String why = requireText(reason, "reason", 500);
            boolean noneSupplied = before.lines().stream().allMatch(l -> l.quantityDispensed() == 0);
            if (!(before.state().amendable() || before.state() == State.PHARMACIST_VERIFIED) || !noneSupplied)
                throw new StockException(Kind.CONFLICT, "an order that is " + before.state().db() + " cannot be cancelled");
            save(ctx, before.with(State.CANCELLED, before.verifiedBy(), before.verifiedAt(), null, why, now()), ifMatch);
            audit.record(ctx, before.facilityId(), "GENERATE_DOCUMENT", id, "Prescription order " + id + " cancelled");
            events.publish(ctx, before.facilityId(), id, "rx_order", "orders_medication.rx.cancelled", "{\"orderId\":\"" + id + "\"}");
            return repo.find(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    // ---- pharmacist ------------------------------------------------------------------------------------------------------------
    public Order verify(TenantContext ctx, String id, long ifMatch) {
        requireRole(ctx, PHARMACIST_ROLES);
        return tx.execute(ctx, () -> {
            Order before = load(ctx, id, ifMatch);
            if (before.state() != State.ORDERED) throw new StockException(Kind.CONFLICT, "only an ordered prescription can be verified (it is " + before.state().db() + ")");
            Instant now = now();
            save(ctx, before.with(State.PHARMACIST_VERIFIED, ctx.actorId(), now, null, null, now), ifMatch);
            audit.record(ctx, before.facilityId(), "GENERATE_DOCUMENT", id, "Prescription order " + id + " verified by the pharmacist");
            events.publish(ctx, before.facilityId(), id, "rx_order", "orders_medication.rx.verified", "{\"orderId\":\"" + id + "\"}");
            return repo.find(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    /** The pharmacist returns the order to the prescriber with a reason. */
    public Order reject(TenantContext ctx, String id, long ifMatch, String reason) {
        requireRole(ctx, PHARMACIST_ROLES);
        return tx.execute(ctx, () -> {
            Order before = load(ctx, id, ifMatch);
            String why = requireText(reason, "reason", 500);
            if (before.state() != State.ORDERED) throw new StockException(Kind.CONFLICT, "only an ordered prescription can be rejected (it is " + before.state().db() + ")");
            save(ctx, before.with(State.REJECTED, null, null, why, null, now()), ifMatch);
            audit.record(ctx, before.facilityId(), "GENERATE_DOCUMENT", id, "Prescription order " + id + " returned to the prescriber");
            events.publish(ctx, before.facilityId(), id, "rx_order", "orders_medication.rx.rejected", "{\"orderId\":\"" + id + "\"}");
            return repo.find(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    /**
     * Confirmed dispensing (partial dispensing supported): for each item the stock ledger is reduced by the quantity actually supplied (never below zero; a shortfall is recorded when
     * stock ran short) and ONE dispensing record plus ONE invoice line per item carry exactly that quantity. A replay of the same Idempotency-Key supplies and bills nothing again.
     */
    public DispenseResult dispense(TenantContext ctx, String id, long ifMatch, List<DispenseItem> items, String idempotencyKey) {
        requireRole(ctx, PHARMACIST_ROLES);
        requireKey(idempotencyKey);
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("rxdispense|" + id + "|" + items);
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new StockException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                Order replayed = repo.find(ctx.tenantId(), id, false).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "prescription order not found"));
                requireFacility(ctx, replayed.facilityId());                                       // facility re-check on replay
                List<Rx.Dispensing> made = new ArrayList<>();
                for (DispenseItem i : items) repo.findDispensing(ctx.tenantId(), dispensingId(ctx, idempotencyKey, i.lineNo())).ifPresent(made::add);
                return new DispenseResult(replayed, made, 0, false, true);
            }
            Order before = load(ctx, id, ifMatch);
            if (!before.state().dispensable()) throw new StockException(Kind.CONFLICT, "dispensing needs a pharmacist-verified prescription (it is " + before.state().db() + ")");
            if (items == null || items.isEmpty() || items.size() > 50) throw new StockException(Kind.INVALID, "give 1 to 50 items to dispense");
            Set<Integer> seen = new java.util.HashSet<>();
            for (DispenseItem i : items) {
                if (i.lineNo() == null || i.quantity() == null || i.quantity() <= 0) throw new StockException(Kind.INVALID, "every item needs a lineNo and a quantity greater than 0");
                if (!seen.add(i.lineNo())) throw new StockException(Kind.INVALID, "a line can appear once per request");
                Line l = lineOf(before, i.lineNo());
                if (i.quantity() > l.remaining()) throw new StockException(Kind.INVALID, "line " + i.lineNo() + ": only " + l.remaining() + " left to dispense");
            }
            List<Rx.Dispensing> made = new ArrayList<>();
            int missing = 0;
            boolean unpriced = false;
            for (DispenseItem i : items) {
                Line l = lineOf(before, i.lineNo());
                String dispId = dispensingId(ctx, idempotencyKey, i.lineNo());
                var r = supply(ctx, before, l, i.quantity(), dispId, true);
                missing += r.missing();
                unpriced |= r.unpriced();
                if (r.dispensing() != null) made.add(r.dispensing());
            }
            if (made.isEmpty()) throw new StockException(Kind.CONFLICT, "nothing could be supplied from stock (a shortfall was recorded for the pharmacist)");
            Order after = refresh(ctx, id);
            save(ctx, after.with(after.stateAfterDispensing(), after.verifiedBy(), after.verifiedAt(), null, null, now()), ifMatch);
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, id);
            return new DispenseResult(repo.find(ctx.tenantId(), id, false).orElseThrow(), made, missing, unpriced, false);
        });
    }

    /** Reverses dispensed stock ONLY through this audited return transaction (append-only ledger movement + record, with a reason). Billing is not reversed here (see CLINICAL_REVIEW_TODO). */
    public DispenseResult returnItems(TenantContext ctx, String id, long ifMatch, List<ReturnItem> items, String idempotencyKey) {
        requireRole(ctx, PHARMACIST_ROLES);
        requireKey(idempotencyKey);
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("rxreturn|" + id + "|" + items);
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new StockException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                Order replayed = repo.find(ctx.tenantId(), id, false).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "prescription order not found"));
                requireFacility(ctx, replayed.facilityId());
                List<Rx.Dispensing> made = new ArrayList<>();
                for (ReturnItem i : items) repo.findDispensing(ctx.tenantId(), dispensingId(ctx, "return:" + idempotencyKey, i.lineNo())).ifPresent(made::add);
                return new DispenseResult(replayed, made, 0, false, true);
            }
            Order before = load(ctx, id, ifMatch);
            if (before.origin() != Rx.Origin.NATIVE) throw new StockException(Kind.CONFLICT, "an imported historical prescription has no stock record to return");
            if (items == null || items.isEmpty() || items.size() > 50) throw new StockException(Kind.INVALID, "give 1 to 50 items to return");
            Set<Integer> seen = new java.util.HashSet<>();
            for (ReturnItem i : items) {
                if (i.lineNo() == null || i.quantity() == null || i.quantity() <= 0) throw new StockException(Kind.INVALID, "every item needs a lineNo and a quantity greater than 0");
                requireText(i.reason(), "reason", 500);
                if (!seen.add(i.lineNo())) throw new StockException(Kind.INVALID, "a line can appear once per request");
                Line l = lineOf(before, i.lineNo());
                if (i.quantity() > l.returnable()) throw new StockException(Kind.INVALID, "line " + i.lineNo() + ": only " + l.returnable() + " can be returned");
            }
            List<Rx.Dispensing> made = new ArrayList<>();
            Instant now = now();
            for (ReturnItem i : items) {
                Line l = lineOf(before, i.lineNo());
                String dispId = dispensingId(ctx, "return:" + idempotencyKey, i.lineNo());
                String ref = "rxr:" + dispId;
                var ret = stock.returnToStock(ctx, before.facilityId(), l.medicationId(), i.quantity(), ref, "prescription return " + id);
                Rx.Dispensing d = new Rx.Dispensing(dispId, id, l.lineNo(), before.facilityId(), Rx.DispensingKind.RETURN, i.quantity(), i.quantity(), ret.lotId(), ref, null, i.reason().trim(), ctx.actorId(), now);
                repo.insertDispensing(ctx.tenantId(), d);
                repo.addToLine(ctx.tenantId(), id, l.lineNo(), 0, i.quantity());
                audit.record(ctx, before.facilityId(), "DISPENSE_INVENTORY", id, "Returned " + i.quantity() + " of line " + l.lineNo() + " of prescription order " + id + " to stock");
                events.publish(ctx, before.facilityId(), id, "rx_order", "orders_medication.rx.returned", "{\"orderId\":\"" + id + "\",\"lineNo\":" + l.lineNo() + ",\"quantity\":" + i.quantity() + "}");
                made.add(d);
            }
            Order after = refresh(ctx, id);
            save(ctx, after.with(after.state(), after.verifiedBy(), after.verifiedAt(), null, null, now), ifMatch);   // version bump: the return is a state-relevant change
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, id);
            return new DispenseResult(repo.find(ctx.tenantId(), id, false).orElseThrow(), made, 0, false, false);
        });
    }

    /**
     * The pharmacy worklist hand-off (hospital_operations): dispenses a worklist item THROUGH a pharmacist-verified order of the same consultation. There is no deduction without such an order.
     * The invoice line is posted by the worklist with its own key {@code billingRef}, which is recorded here so the same quantity can never be billed twice.
     */
    public WorklistDispensed dispenseForConsultation(TenantContext ctx, String facilityId, String encounterId, String medicationId, int quantity, String sourceKey, String billingRef) {
        requireRole(ctx, PHARMACIST_ROLES);
        if (quantity <= 0) throw new StockException(Kind.INVALID, "quantity must be greater than 0");
        if (sourceKey == null || sourceKey.isBlank() || encounterId == null || encounterId.isBlank()) throw new StockException(Kind.INVALID, "a dispense needs a consultation and a source key");
        return tx.execute(ctx, () -> {
            String dispId = dispensingId(ctx, sourceKey, 0);
            var existing = repo.findDispensing(ctx.tenantId(), dispId);
            if (existing.isPresent()) {
                requireFacility(ctx, existing.get().facilityId());
                return new WorklistDispensed(existing.get().lotId(), null, null, quantity, 0, 0, true);
            }
            Order target = null;
            Line line = null;
            for (Order o : repo.dispensableFor(ctx.tenantId(), encounterId, medicationId)) {
                for (Line l : o.lines()) if (l.medicationId().equals(medicationId) && l.remaining() > 0) { target = o; line = l; break; }
                if (target != null) break;
            }
            if (target == null) throw new StockException(Kind.INVALID, "no pharmacist-verified prescription order covers this item: the prescriber orders it and a pharmacist verifies it first");
            requireFacility(ctx, target.facilityId());
            if (!target.facilityId().equals(facilityId)) throw new StockException(Kind.INVALID, "the prescription order belongs to another facility");
            int ask = Math.min(quantity, line.remaining());
            Order locked = repo.find(ctx.tenantId(), target.id(), true).orElseThrow();
            var r = supply(ctx, locked, lineOf(locked, line.lineNo()), ask, dispId, false, billingRef);
            if (r.dispensing() != null) {
                Order after = refresh(ctx, target.id());
                save(ctx, after.with(after.stateAfterDispensing(), after.verifiedBy(), after.verifiedAt(), null, null, now()), after.version());
            }
            return new WorklistDispensed(r.dispensing() == null ? null : r.dispensing().lotId(), r.name(), r.unit(), quantity, r.dispensing() == null ? 0 : r.dispensing().quantity(),
                    quantity - (r.dispensing() == null ? 0 : r.dispensing().quantity()), false);
        });
    }

    // ---- reads -----------------------------------------------------------------------------------------------------------------
    public Order get(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            Order o = repo.find(ctx.tenantId(), id, false).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "prescription order not found"));
            requireFacility(ctx, o.facilityId());
            return o;
        });
    }

    public Page<Order> list(TenantContext ctx, String patientId, String encounterId, State state, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        int l = Math.max(1, Math.min(limit, 200));
        return tx.execute(ctx, () -> repo.page(ctx.tenantId(), ctx.allowedFacilityIds(), patientId, encounterId, state, cursor, l));
    }

    public Page<Rx.Dispensing> dispensings(TenantContext ctx, String id, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        int l = Math.max(1, Math.min(limit, 200));
        return tx.execute(ctx, () -> {
            Order o = repo.find(ctx.tenantId(), id, false).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "prescription order not found"));
            requireFacility(ctx, o.facilityId());
            return repo.dispensings(ctx.tenantId(), id, cursor, l);
        });
    }

    // ---- internals -------------------------------------------------------------------------------------------------------------
    private record Supplied(Rx.Dispensing dispensing, int missing, boolean unpriced, String name, String unit) {}

    private Supplied supply(TenantContext ctx, Order o, Line l, int quantity, String dispId, boolean postInvoice) { return supply(ctx, o, l, quantity, dispId, postInvoice, null); }

    private Supplied supply(TenantContext ctx, Order o, Line l, int quantity, String dispId, boolean postInvoice, String externalBillingRef) {
        String stockRef = "rxd:" + dispId;
        var d = stock.dispense(ctx, o.facilityId(), l.medicationId(), quantity, stockRef);
        if (d.deducted() <= 0) return new Supplied(null, d.missing(), false, d.name(), d.unit());
        String billingRef = postInvoice ? "rxbill:" + dispId : externalBillingRef;
        boolean unpriced = false;
        if (postInvoice) {
            var posted = billing.post(ctx, o.patientId(), List.of(d.name() == null ? l.medicationName() : d.name(), l.medicationId()), "Dispensed: " + (d.name() == null ? l.medicationName() : d.name()), d.deducted(), billingRef);
            unpriced = posted.unpriced();
        }
        Rx.Dispensing rec = new Rx.Dispensing(dispId, o.id(), l.lineNo(), o.facilityId(), Rx.DispensingKind.DISPENSE, d.deducted(), quantity, d.lotId(), stockRef, billingRef, null, ctx.actorId(), now());
        repo.insertDispensing(ctx.tenantId(), rec);
        repo.addToLine(ctx.tenantId(), o.id(), l.lineNo(), d.deducted(), 0);
        audit.record(ctx, o.facilityId(), "DISPENSE_INVENTORY", o.id(), "Dispensed " + d.deducted() + " of line " + l.lineNo() + " of prescription order " + o.id());
        events.publish(ctx, o.facilityId(), o.id(), "rx_order", "orders_medication.rx.dispensed",
                "{\"orderId\":\"" + o.id() + "\",\"lineNo\":" + l.lineNo() + ",\"quantity\":" + d.deducted() + ",\"missing\":" + d.missing() + "}");
        return new Supplied(rec, d.missing(), unpriced, d.name(), d.unit());
    }

    private Order load(TenantContext ctx, String id, long ifMatch) {
        Order o = repo.find(ctx.tenantId(), id, true).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "prescription order not found"));
        requireFacility(ctx, o.facilityId());
        if (o.version() != ifMatch) throw new StockException(Kind.PRECONDITION_FAILED, "the prescription order was changed by someone else (version " + o.version() + ")");
        return o;
    }

    private Order refresh(TenantContext ctx, String id) { return repo.find(ctx.tenantId(), id, true).orElseThrow(); }

    private void save(TenantContext ctx, Order next, long expectedVersion) {
        if (!repo.update(ctx.tenantId(), next, expectedVersion)) throw new StockException(Kind.PRECONDITION_FAILED, "the prescription order was changed by someone else");
    }

    private static Line lineOf(Order o, int lineNo) {
        return o.lines().stream().filter(l -> l.lineNo() == lineNo).findFirst().orElseThrow(() -> new StockException(Kind.INVALID, "the order has no line " + lineNo));
    }

    private List<Line> lines(List<LineInput> in) {
        if (in == null || in.isEmpty()) throw new StockException(Kind.INVALID, "a prescription needs at least one line");
        if (in.size() > 50) throw new StockException(Kind.INVALID, "a prescription has at most 50 lines");
        List<Line> out = new ArrayList<>();
        try {
            for (LineInput l : in) {
                if (l == null || l.quantity() == null) throw new StockException(Kind.INVALID, "every line needs a quantity");
                out.add(new Line(out.size(), l.medicationId(), l.medicationName(), l.dosage(), l.frequency(), l.durationDays() == null ? 0 : l.durationDays(), l.quantity(), 0, 0, l.instructions()));
            }
        } catch (Rx.RxValidationException e) {
            throw new StockException(Kind.INVALID, e.getMessage());
        }
        return out;
    }

    private static String snapshot(Order o) {
        StringBuilder s = new StringBuilder("{\"prescriberLicenceNumber\":").append(json(o.prescriberLicenceNumber())).append(",\"signatureRef\":").append(json(o.signatureRef())).append(",\"lines\":[");
        for (int i = 0; i < o.lines().size(); i++) {
            Line l = o.lines().get(i);
            if (i > 0) s.append(',');
            s.append("{\"lineNo\":").append(l.lineNo()).append(",\"medicationId\":").append(json(l.medicationId())).append(",\"medicationName\":").append(json(l.medicationName()))
             .append(",\"dosage\":").append(json(l.dosage())).append(",\"frequency\":").append(json(l.frequency())).append(",\"durationDays\":").append(l.durationDays())
             .append(",\"quantityOrdered\":").append(l.quantityOrdered()).append(",\"instructions\":").append(json(l.instructions())).append('}');
        }
        return s.append("]}").toString();
    }

    private static String json(String v) {
        if (v == null) return "null";
        StringBuilder b = new StringBuilder("\"");
        for (char c : v.toCharArray()) {
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> { if (c < 0x20) b.append(String.format("\\u%04x", (int) c)); else b.append(c); }
            }
        }
        return b.append('"').toString();
    }

    /** Deterministic per tenant, key and line: a replay finds the same records and nothing is created twice. */
    private static String dispensingId(TenantContext ctx, String key, Integer lineNo) {
        return UUID.nameUUIDFromBytes((ctx.tenantId() + "|" + key + "|" + lineNo).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static String requireText(String v, String what) { return requireText(v, what, 200); }

    private static String requireText(String v, String what, int max) {
        if (v == null || v.isBlank()) throw new StockException(Kind.INVALID, what + " is required");
        if (v.trim().length() > max) throw new StockException(Kind.INVALID, what + " is too long");
        return v.trim();
    }

    private static void requireKey(String key) {
        if (key == null || key.isBlank()) throw new StockException(Kind.INVALID, "Idempotency-Key header is required");
    }

    private static void requireFacility(TenantContext ctx, String facilityId) {
        if (!ctx.canAccessFacility(facilityId)) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new StockException(Kind.FORBIDDEN, "role not permitted");
    }
}
