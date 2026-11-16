package com.opeshealth.orders_medication.application;

import com.opeshealth.orders_medication.application.DispenseFeed.DispenseEvent;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;

/**
 * Consumes {@code outpatient_clinical.encounter.recorded} and DEDUCTS NOTHING (W1, D1017, owner answer Q-C7): saving a consultation never moves stock. Stock is deducted only at a confirmed
 * dispensing of a pharmacist-verified prescription order ({@link RxService}), for the quantity actually supplied. The consumer only marks each event processed and advances its offset (idempotent,
 * ordered, atomic per event), so the encounter events keep flowing to the other consumers' view of the outbox unchanged and nothing is replayed later.
 *
 * <p>Before W1 this consumer deducted {@code min(onHand, quantity)} per prescribed line at consultation time and recorded a shortfall. That behaviour was removed on purpose; the same
 * {@code min(onHand, quantity)} rule and the shortfall record now live in {@code StockService.dispense}, which is called by the prescription dispensing.
 */
public class DispenseConsumer {
    /** Tenant audit trail (D252). Kept for wiring compatibility; the consumer itself no longer writes stock entries. */
    private com.opeshealth.platform.application.AuditRecorder audit = com.opeshealth.platform.application.AuditRecorder.NONE;

    public DispenseConsumer withAudit(com.opeshealth.platform.application.AuditRecorder audit) {
        this.audit = java.util.Objects.requireNonNull(audit, "audit");
        return this;
    }

    public static final String CONSUMER = "dispense";
    /** Authenticated identity the stock consumer acts as; callers build the TenantContext with this role. */
    public static final String SYSTEM_ROLE = "system";

    /** {@code movements} and {@code shortfalls} are always 0 now (nothing is deducted by this consumer); kept so callers and reports keep their shape. */
    public record Result(int events, int movements, int shortfalls) {}

    private final TenantScopedTransactions tx;
    private final StockRepository repo;
    private final DispenseFeed feed;

    public DispenseConsumer(TenantScopedTransactions tx, StockRepository repo, DispenseFeed feed, StockEvents events) {
        this.tx = tx; this.repo = repo; this.feed = feed;
    }

    /** Processes up to {@code limit} pending events of the tenant in {@code ctx}: marks them processed and advances the offset. Never touches stock. */
    public Result drain(TenantContext ctx, int limit) {
        if (!ctx.hasRole(SYSTEM_ROLE)) throw new StockException(StockException.Kind.FORBIDDEN, "the dispense consumer runs as the system identity");
        var offset = tx.execute(ctx, () -> repo.offset(ctx.tenantId(), CONSUMER));
        List<DispenseEvent> pending = feed.after(ctx, offset.map(StockRepository.Offset::at).orElse(null), offset.map(StockRepository.Offset::eventId).orElse(null), Math.max(1, Math.min(limit, 500)));
        for (DispenseEvent e : pending) {
            tx.execute(ctx, () -> {
                repo.markProcessed(ctx.tenantId(), CONSUMER, e.eventId());
                repo.saveOffset(ctx.tenantId(), CONSUMER, e.occurredAt(), e.eventId());
                return null;
            });
        }
        return new Result(pending.size(), 0, 0);
    }
}
