package com.opeshealth.revenue_cycle.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.revenue_cycle.application.TariffRepository.Page;
import com.opeshealth.revenue_cycle.domain.Tariffs;
import com.opeshealth.revenue_cycle.domain.Tariffs.*;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;

/**
 * Tariff price list (checklist 50) and journal (checklist 55). Roles are placeholders (D105): no finance role exists yet, so write = admin; tariffs are readable by
 * admin|clinician|saas_admin (clinicians need prices), the journal by admin|saas_admin only. A standard-price change and its journal entry are one transaction
 * (TypeScript saved the price first and recorded the entry afterwards). Voucher: JRN-YYYY-MM-NNN, per tenant and month from 1.
 */
public class TariffLedgerService {
    /** Tenant audit trail (D250); wired by the module configuration, {@link AuditRecorder#NONE} only where a test builds the service by hand. */
    private AuditRecorder audit = AuditRecorder.NONE;

    /** Wires the audit trail (D250). Returns this service. */
    public TariffLedgerService withAudit(AuditRecorder audit) {
        this.audit = java.util.Objects.requireNonNull(audit, "audit");
        return this;
    }

    public static final Set<String> TARIFF_READ_ROLES = Set.of("admin", "clinician", "saas_admin");
    public static final Set<String> LEDGER_READ_ROLES = Set.of("admin", "saas_admin");
    public static final Set<String> WRITE_ROLES = Set.of("admin");

    public record TariffInput(Category category, String tariffCode, String name, long standardPriceXaf, int cnpsCoPayPct, long subsidizedPriceXaf, String ledgerAccountCode, String ledgerAccountName, boolean taxExempt) {}
    public record TariffUpdate(long expectedVersion, String name, Long standardPriceXaf, Integer cnpsCoPayPct, Long subsidizedPriceXaf, String ledgerAccountCode, String ledgerAccountName, Boolean taxExempt) {}
    public record EntryInput(TransactionType type, String debitCode, String debitName, String creditCode, String creditName, long amountXaf, String referenceId, String description) {}

    private final TenantScopedTransactions tx;
    private final TariffRepository repo;
    private final RevenueEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public TariffLedgerService(TenantScopedTransactions tx, TariffRepository repo, RevenueEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    // ---- tariffs ------------------------------------------------------------------------------------------------------------
    public TariffPrice createTariff(TenantContext ctx, TariffInput in, String key) {
        requireRole(ctx, WRITE_ROLES);
        return tx.execute(ctx, () -> {
            var replay = replay(ctx, key, "tariff|" + in);
            if (replay != null) return repo.findTariff(ctx.tenantId(), replay.resultId(), false).orElseThrow();
            TariffPrice t = valid(() -> new TariffPrice(UUID.randomUUID().toString(), in.category(), in.tariffCode(), in.name(), in.standardPriceXaf(), in.cnpsCoPayPct(), in.subsidizedPriceXaf(),
                    in.ledgerAccountCode(), in.ledgerAccountName(), in.taxExempt(), now(), ctx.actorId(), 1));
            if (repo.tariffCodeExists(ctx.tenantId(), t.tariffCode())) throw new RevenueException(Kind.INVALID, "tariff code already exists");
            repo.insertTariff(ctx.tenantId(), t);
            events.publish(ctx, null, t.id(), "tariff_price", "revenue_cycle.tariff.created", "{\"tariffId\":\"" + t.id() + "\",\"standardPriceXaf\":" + t.standardPriceXaf() + "}");
            remember(ctx, key, "tariff|" + in, t.id());
            return t;
        });
    }

    public TariffPrice updateTariff(TenantContext ctx, String id, TariffUpdate in) {
        requireRole(ctx, WRITE_ROLES);
        return tx.execute(ctx, () -> {
            TariffPrice before = repo.findTariff(ctx.tenantId(), id, true).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "tariff not found"));
            if (before.version() != in.expectedVersion()) throw new RevenueException(Kind.VERSION_CONFLICT, "tariff changed concurrently");
            Instant now = now();
            TariffPrice after = valid(() -> before.with(in.standardPriceXaf(), in.cnpsCoPayPct(), in.subsidizedPriceXaf(), in.ledgerAccountCode(), in.ledgerAccountName(), in.taxExempt(), in.name(), now, ctx.actorId()));
            if (!repo.saveTariff(ctx.tenantId(), before, after)) throw new RevenueException(Kind.VERSION_CONFLICT, "tariff changed concurrently");
            if (after.standardPriceXaf() != before.standardPriceXaf()) {
                JournalEntry e = valid(() -> Tariffs.priceChange(UUID.randomUUID().toString(), now, voucher(ctx, now), before, after, ctx.actorId()));
                repo.insertEntry(ctx.tenantId(), e);
                events.publish(ctx, null, e.id(), "journal_entry", "revenue_cycle.journal.recorded", "{\"entryId\":\"" + e.id() + "\",\"voucher\":\"" + e.voucherNumber() + "\",\"amountXaf\":" + e.amountXaf() + "}");
            }
            events.publish(ctx, null, id, "tariff_price", "revenue_cycle.tariff.updated", "{\"tariffId\":\"" + id + "\",\"standardPriceXaf\":" + after.standardPriceXaf() + "}");
            audit.record(ctx, null, "UPDATE_TARIFF", id, "Updated tariff " + id);
            return repo.findTariff(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    public TariffPrice getTariff(TenantContext ctx, String id) {
        requireRole(ctx, TARIFF_READ_ROLES);
        return tx.execute(ctx, () -> repo.findTariff(ctx.tenantId(), id, false).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "tariff not found")));
    }

    public Page<TariffPrice> tariffs(TenantContext ctx, Category category, String cursor, int limit) {
        requireRole(ctx, TARIFF_READ_ROLES);
        return tx.execute(ctx, () -> repo.tariffs(ctx.tenantId(), category, cursor, bounded(limit)));
    }

    // ---- journal ------------------------------------------------------------------------------------------------------------
    public JournalEntry record(TenantContext ctx, EntryInput in, String key) {
        requireRole(ctx, WRITE_ROLES);
        return tx.execute(ctx, () -> {
            var replay = replay(ctx, key, "journal|" + in);
            if (replay != null) return repo.findEntry(ctx.tenantId(), replay.resultId()).orElseThrow();
            Instant now = now();
            JournalEntry e = valid(() -> new JournalEntry(UUID.randomUUID().toString(), now, "pending", in.type(), in.debitCode(), in.debitName(), in.creditCode(), in.creditName(), in.amountXaf(),
                    in.referenceId(), in.description(), ctx.actorId()));
            e = new JournalEntry(e.id(), now, voucher(ctx, now), e.type(), e.debitCode(), e.debitName(), e.creditCode(), e.creditName(), e.amountXaf(), e.referenceId(), e.description(), e.recordedByActor());
            repo.insertEntry(ctx.tenantId(), e);
            events.publish(ctx, null, e.id(), "journal_entry", "revenue_cycle.journal.recorded", "{\"entryId\":\"" + e.id() + "\",\"voucher\":\"" + e.voucherNumber() + "\",\"amountXaf\":" + e.amountXaf() + "}");
            remember(ctx, key, "journal|" + in, e.id());
            return e;
        });
    }

    public JournalEntry getEntry(TenantContext ctx, String id) {
        requireRole(ctx, LEDGER_READ_ROLES);
        return tx.execute(ctx, () -> repo.findEntry(ctx.tenantId(), id).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "journal entry not found")));
    }

    public Page<JournalEntry> entries(TenantContext ctx, TransactionType type, String cursor, int limit) {
        requireRole(ctx, LEDGER_READ_ROLES);
        return tx.execute(ctx, () -> repo.entries(ctx.tenantId(), type, cursor, bounded(limit)));
    }

    // ---- helpers ------------------------------------------------------------------------------------------------------------
    private String voucher(TenantContext ctx, Instant now) {
        var z = now.atZone(ZoneOffset.UTC);
        String month = String.format("%02d", z.getMonthValue());
        long seq = repo.nextSequence(ctx.tenantId(), "journal-" + month, z.getYear(), 1);
        return "JRN-" + z.getYear() + "-" + month + "-" + String.format("%03d", seq);
    }

    private IdempotencyKeys.Prior replay(TenantContext ctx, String key, String material) {
        if (key == null || idempotency == null) return null;
        var prior = idempotency.find(ctx.tenantId(), key);
        if (prior.isEmpty()) return null;
        if (!prior.get().requestHash().equals(IdempotencyKeys.sha256(material))) throw new RevenueException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
        return prior.get();
    }

    private void remember(TenantContext ctx, String key, String material, String resultId) {
        if (key != null && idempotency != null) idempotency.remember(ctx.tenantId(), key, IdempotencyKeys.sha256(material), resultId);
    }

    private static <T> T valid(java.util.function.Supplier<T> s) {
        try {
            return s.get();
        } catch (TariffValidationException e) {
            throw new RevenueException(Kind.INVALID, e.getMessage());
        }
    }

    private static int bounded(int l) { return Math.max(1, Math.min(l, 200)); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new RevenueException(Kind.FORBIDDEN, "role not permitted");
    }
}
