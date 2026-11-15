package com.opeshealth.orders_medication.application;

import com.opeshealth.orders_medication.application.DispenseFeed.DispenseEvent;
import com.opeshealth.orders_medication.application.DispenseFeed.Item;
import com.opeshealth.orders_medication.domain.Dispensing;
import com.opeshealth.orders_medication.domain.Shortfall;
import com.opeshealth.orders_medication.domain.StockLot;
import com.opeshealth.orders_medication.domain.StockMovement;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Consumes {@code outpatient_clinical.encounter.recorded} and deducts the prescribed items from stock (the deduction TypeScript did inside
 * createEncounter, BR-006/BR-007). Idempotent (processed-event table + a database guard per lot and encounter), ordered (consumer offset) and
 * atomic per event. Per item: the deducted amount is {@code min(onHand, quantity)} exactly as TypeScript; the difference is that a shortfall is
 * recorded for the pharmacist instead of being discarded, and an expired, recalled or quarantined lot is NEVER deducted (W2, Q-C8: it becomes a shortfall) Lines for the same lot in one encounter are summed.
 *
 * <p>Nothing schedules {@link #drain} yet: it needs the tenant enumeration source that the outbox relay also lacks (docs/BLOCKERS.md).
 */
public class DispenseConsumer {
    /** Tenant audit trail (D252): DISPENSE_INVENTORY per deduction, recorded with the consumer's own (system) actor; the prescribing clinician is audited by CREATE_ENCOUNTER. */
    private com.opeshealth.platform.application.AuditRecorder audit = com.opeshealth.platform.application.AuditRecorder.NONE;

    public DispenseConsumer withAudit(com.opeshealth.platform.application.AuditRecorder audit) {
        this.audit = java.util.Objects.requireNonNull(audit, "audit");
        return this;
    }

    public static final String CONSUMER = "dispense";
    /** Authenticated identity the stock consumer acts as; callers build the TenantContext with this role. */
    public static final String SYSTEM_ROLE = "system";

    public record Result(int events, int movements, int shortfalls) {}

    private final TenantScopedTransactions tx;
    private final StockRepository repo;
    private final DispenseFeed feed;
    private final StockEvents events;

    public DispenseConsumer(TenantScopedTransactions tx, StockRepository repo, DispenseFeed feed, StockEvents events) {
        this.tx = tx; this.repo = repo; this.feed = feed; this.events = events;
    }

    /** Processes up to {@code limit} pending events of the tenant in {@code ctx}. */
    public Result drain(TenantContext ctx, int limit) { return drain(ctx, limit, true); }

    /**
     * With {@code applyDeduction=false} the events are marked processed and the offset advances but NOTHING is deducted: used when the tenant runs the real clinic workflow
     * (flag {@code api.hospital_operations} ON), where stock is deducted when the pharmacist DISPENSES the worklist item (D373), not when the doctor saves the encounter.
     */
    public Result drain(TenantContext ctx, int limit, boolean applyDeduction) {
        if (!ctx.hasRole(SYSTEM_ROLE)) throw new StockException(StockException.Kind.FORBIDDEN, "the dispense consumer runs as the system identity");
        var offset = tx.execute(ctx, () -> repo.offset(ctx.tenantId(), CONSUMER));
        List<DispenseEvent> pending = feed.after(ctx, offset.map(StockRepository.Offset::at).orElse(null), offset.map(StockRepository.Offset::eventId).orElse(null), Math.max(1, Math.min(limit, 500)));
        int movements = 0, shortfalls = 0;
        for (DispenseEvent e : pending) {
            int[] r = tx.execute(ctx, () -> {
                int[] counts = {0, 0};
                if (repo.markProcessed(ctx.tenantId(), CONSUMER, e.eventId()) && applyDeduction) apply(ctx, e, counts);
                repo.saveOffset(ctx.tenantId(), CONSUMER, e.occurredAt(), e.eventId());
                return counts;
            });
            movements += r[0];
            shortfalls += r[1];
        }
        return new Result(pending.size(), movements, shortfalls);
    }

    private void apply(TenantContext ctx, DispenseEvent e, int[] counts) {
        Map<String, Integer> perLot = new LinkedHashMap<>();
        for (Item i : e.items()) if (i.quantity() > 0) perLot.merge(i.medicationId(), i.quantity(), Integer::sum);
        LocalDate day = e.occurredAt().atZone(ZoneOffset.UTC).toLocalDate();
        Instant at = e.occurredAt();
        for (var entry : perLot.entrySet()) {
            String ref = entry.getKey();
            int requested = entry.getValue();
            var found = repo.findLot(ctx.tenantId(), ref, true);
            if (found.isEmpty()) { shortfall(ctx, e, null, ref, requested, 0, "no stock lot matches this medication id"); counts[1]++; continue; }
            StockLot lot = found.get();
            if (lot.facilityId() != null && !lot.facilityId().equals(e.facilityId())) {
                shortfall(ctx, e, lot, ref, requested, 0, "the lot belongs to another facility");
                counts[1]++;
                continue;
            }
            String blocked = lot.blockReason(day);   // W2 (Q-C8): an expired, recalled or quarantined lot is never deducted, there is no override
            if (blocked != null) { shortfall(ctx, e, lot, ref, requested, 0, blocked); counts[1]++; continue; }
            Dispensing.Plan plan = Dispensing.plan(lot.onHand(), requested);
            if (plan.deduct() > 0) {
                repo.applyMovement(ctx.tenantId(), lot, StockMovement.Kind.DISPENSE, -plan.deduct(), e.encounterId(), "encounter " + e.encounterId(), false, ctx.actorId(), at);
                audit.record(ctx, lot.facilityId(), "DISPENSE_INVENTORY", lot.id(), "Dispensed " + plan.deduct() + " " + lot.unit() + " from lot " + lot.id() + " for encounter " + e.encounterId());
                counts[0]++;
            }
            if (plan.missing() > 0) { shortfall(ctx, e, lot, ref, requested, plan.deduct(), "insufficient stock (" + lot.onHand() + " on hand)"); counts[1]++; }
        }
    }

    private void shortfall(TenantContext ctx, DispenseEvent e, StockLot lot, String ref, int requested, int deducted, String reason) {
        Shortfall s = new Shortfall(UUID.randomUUID().toString(), e.facilityId(), lot == null ? null : lot.id(), ref, e.encounterId(), requested, deducted, requested - deducted, reason,
                Shortfall.Status.OPEN, null, null, null, Instant.now());
        repo.insertShortfall(ctx.tenantId(), s);
        events.publish(ctx, e.facilityId(), s.id(), "stock_shortfall", "orders_medication.stock.shortfall_recorded",
                "{\"shortfallId\":\"" + s.id() + "\",\"encounterId\":\"" + e.encounterId() + "\",\"missing\":" + s.missing() + "}");
    }
}
