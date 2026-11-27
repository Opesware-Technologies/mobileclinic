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
    /** Pharmacy audit (section 6): the pharmacist and the cashier read the tariff prices (GET /tariff-prices, /tariff-prices/{id}); TARIFF_READ_ROLES (also the pricing routes) is unchanged. */
    public static final Set<String> TARIFF_PRICE_READ_ROLES = Set.of("admin", "clinician", "saas_admin", "pharmacist", "cashier");
    public static final Set<String> LEDGER_READ_ROLES = Set.of("admin", "saas_admin", "accountant");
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
        requireRole(ctx, TARIFF_PRICE_READ_ROLES);
        return tx.execute(ctx, () -> repo.findTariff(ctx.tenantId(), id, false).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "tariff not found")));
    }

    public Page<TariffPrice> tariffs(TenantContext ctx, Category category, String cursor, int limit) {
        requireRole(ctx, TARIFF_PRICE_READ_ROLES);
        return tx.execute(ctx, () -> repo.tariffs(ctx.tenantId(), category, cursor, bounded(limit)));
    }

    // ---- maker-checker (D1080-D1083) ----------------------------------------------------------------------------------------
    // A clinic tariff is never written by the person who proposes it. propose* stores a DRAFT change; a DIFFERENT admin approves (the price list is then changed in the same
    // transaction, the approval id is stamped on the tariff and later on every invoice line it prices) or rejects with a reason. The database refuses maker = checker too.
    public static final String STATUS_DRAFT = "draft", STATUS_APPROVED = "approved", STATUS_REJECTED = "rejected";

    public TariffChange proposeTariff(TenantContext ctx, TariffInput in, String key) {
        requireRole(ctx, WRITE_ROLES);
        return tx.execute(ctx, () -> {
            var replay = replay(ctx, key, "tariff-change|" + in);
            if (replay != null) return repo.findChange(ctx.tenantId(), replay.resultId(), false).orElseThrow();
            TariffPrice t = valid(() -> new TariffPrice("proposed", in.category(), in.tariffCode(), in.name(), in.standardPriceXaf(), in.cnpsCoPayPct(), in.subsidizedPriceXaf(),
                    in.ledgerAccountCode(), in.ledgerAccountName(), in.taxExempt(), now(), ctx.actorId(), 1));
            if (repo.tariffCodeExists(ctx.tenantId(), t.tariffCode())) throw new RevenueException(Kind.INVALID, "tariff code already exists");
            java.util.Map<String, Object> p = new java.util.LinkedHashMap<>();
            p.put("category", t.category().db()); p.put("tariffCode", t.tariffCode()); p.put("name", t.name()); p.put("standardPriceXaf", t.standardPriceXaf()); p.put("cnpsCoPayPct", t.cnpsCoPayPct());
            p.put("subsidizedPriceXaf", t.subsidizedPriceXaf()); p.put("ledgerAccountCode", t.ledgerAccountCode()); p.put("ledgerAccountName", t.ledgerAccountName()); p.put("taxExempt", t.taxExempt());
            TariffChange c = save(ctx, new TariffChange(UUID.randomUUID().toString(), "create", null, t.tariffCode(), null, p, STATUS_DRAFT, ctx.actorId(), now(), null, null, null, null));
            remember(ctx, key, "tariff-change|" + in, c.id());
            return c;
        });
    }

    public TariffChange proposeUpdate(TenantContext ctx, String id, TariffUpdate in) {
        requireRole(ctx, WRITE_ROLES);
        return tx.execute(ctx, () -> {
            TariffPrice before = repo.findTariff(ctx.tenantId(), id, false).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "tariff not found"));
            if (before.version() != in.expectedVersion()) throw new RevenueException(Kind.VERSION_CONFLICT, "tariff changed concurrently");
            valid(() -> before.with(in.standardPriceXaf(), in.cnpsCoPayPct(), in.subsidizedPriceXaf(), in.ledgerAccountCode(), in.ledgerAccountName(), in.taxExempt(), in.name(), now(), ctx.actorId()));
            java.util.Map<String, Object> p = new java.util.LinkedHashMap<>();
            if (in.name() != null) p.put("name", in.name()); if (in.standardPriceXaf() != null) p.put("standardPriceXaf", in.standardPriceXaf()); if (in.cnpsCoPayPct() != null) p.put("cnpsCoPayPct", in.cnpsCoPayPct());
            if (in.subsidizedPriceXaf() != null) p.put("subsidizedPriceXaf", in.subsidizedPriceXaf()); if (in.ledgerAccountCode() != null) p.put("ledgerAccountCode", in.ledgerAccountCode());
            if (in.ledgerAccountName() != null) p.put("ledgerAccountName", in.ledgerAccountName()); if (in.taxExempt() != null) p.put("taxExempt", in.taxExempt());
            if (p.isEmpty()) throw new RevenueException(Kind.INVALID, "nothing to change");
            return save(ctx, new TariffChange(UUID.randomUUID().toString(), "update", id, before.tariffCode(), before.version(), p, STATUS_DRAFT, ctx.actorId(), now(), null, null, null, null));
        });
    }

    public TariffChange proposeRetire(TenantContext ctx, String id, String reason) {
        requireRole(ctx, WRITE_ROLES);
        if (reason == null || reason.isBlank()) throw new RevenueException(Kind.INVALID, "a reason is required to retire a tariff");
        return tx.execute(ctx, () -> {
            TariffPrice before = repo.findTariff(ctx.tenantId(), id, false).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "tariff not found"));
            return save(ctx, new TariffChange(UUID.randomUUID().toString(), "retire", id, before.tariffCode(), before.version(), java.util.Map.of("reason", reason.trim()), STATUS_DRAFT, ctx.actorId(), now(), null, null, null, null));
        });
    }

    public TariffChange approve(TenantContext ctx, String changeId, String note) {
        requireRole(ctx, WRITE_ROLES);
        return tx.execute(ctx, () -> {
            TariffChange c = repo.findChange(ctx.tenantId(), changeId, true).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "change not found"));
            if (!STATUS_DRAFT.equals(c.status())) throw new RevenueException(Kind.VERSION_CONFLICT, "the change was already decided");
            if (c.maker().equals(ctx.actorId())) throw new RevenueException(Kind.SEPARATION_OF_DUTIES, "the person who proposed a change cannot approve it");
            Instant now = now();
            String applied;
            switch (c.op()) {
                case "create" -> {
                    var p = c.proposed();
                    TariffPrice t = valid(() -> new TariffPrice(UUID.randomUUID().toString(), Category.fromDb((String) p.get("category")), (String) p.get("tariffCode"), (String) p.get("name"), num(p, "standardPriceXaf"),
                            (int) num(p, "cnpsCoPayPct"), num(p, "subsidizedPriceXaf"), (String) p.get("ledgerAccountCode"), (String) p.get("ledgerAccountName"), Boolean.TRUE.equals(p.get("taxExempt")), now, ctx.actorId(), 1));
                    if (repo.tariffCodeExists(ctx.tenantId(), t.tariffCode())) throw new RevenueException(Kind.VERSION_CONFLICT, "a tariff with this code now exists");
                    repo.insertApprovedTariff(ctx.tenantId(), t, c.id());
                    events.publish(ctx, null, t.id(), "tariff_price", "revenue_cycle.tariff.created", "{\"tariffId\":\"" + t.id() + "\",\"standardPriceXaf\":" + t.standardPriceXaf() + "}");
                    applied = t.id();
                }
                case "update" -> {
                    TariffPrice before = repo.findTariff(ctx.tenantId(), c.tariffId(), true).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "tariff not found"));
                    if (before.version() != c.baseVersion()) throw new RevenueException(Kind.VERSION_CONFLICT, "the tariff changed after this proposal; propose again");
                    if (before.retiredAt() != null) throw new RevenueException(Kind.INVALID, "the tariff is retired");
                    var p = c.proposed();
                    TariffPrice after = valid(() -> before.with(opt(p, "standardPriceXaf"), p.containsKey("cnpsCoPayPct") ? (int) num(p, "cnpsCoPayPct") : null, opt(p, "subsidizedPriceXaf"), (String) p.get("ledgerAccountCode"),
                            (String) p.get("ledgerAccountName"), (Boolean) p.get("taxExempt"), (String) p.get("name"), now, ctx.actorId()));
                    if (!repo.saveApprovedTariff(ctx.tenantId(), before, after, c.id())) throw new RevenueException(Kind.VERSION_CONFLICT, "tariff changed concurrently");
                    if (after.standardPriceXaf() != before.standardPriceXaf()) {
                        JournalEntry e = valid(() -> Tariffs.priceChange(UUID.randomUUID().toString(), now, voucher(ctx, now), before, after, ctx.actorId()));
                        repo.insertEntry(ctx.tenantId(), e);
                        events.publish(ctx, null, e.id(), "journal_entry", "revenue_cycle.journal.recorded", "{\"entryId\":\"" + e.id() + "\",\"voucher\":\"" + e.voucherNumber() + "\",\"amountXaf\":" + e.amountXaf() + "}");
                    }
                    events.publish(ctx, null, after.id(), "tariff_price", "revenue_cycle.tariff.updated", "{\"tariffId\":\"" + after.id() + "\",\"standardPriceXaf\":" + after.standardPriceXaf() + "}");
                    applied = after.id();
                }
                case "retire" -> {
                    TariffPrice before = repo.findTariff(ctx.tenantId(), c.tariffId(), true).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "tariff not found"));
                    if (!repo.retireTariff(ctx.tenantId(), before.id(), now, c.id())) throw new RevenueException(Kind.INVALID, "the tariff is already retired");
                    applied = before.id();
                }
                default -> throw new RevenueException(Kind.INVALID, "unknown change");
            }
            if (!repo.decideChange(ctx.tenantId(), c.id(), STATUS_APPROVED, ctx.actorId(), now, blankToNull(note), applied)) throw new RevenueException(Kind.VERSION_CONFLICT, "the change was already decided");
            audit.record(ctx, null, "UPDATE_TARIFF", c.id(), "Approved tariff change " + c.op() + " " + c.tariffCode() + " proposed by another user");
            return repo.findChange(ctx.tenantId(), c.id(), false).orElseThrow();
        });
    }

    public TariffChange reject(TenantContext ctx, String changeId, String reason) {
        requireRole(ctx, WRITE_ROLES);
        if (reason == null || reason.isBlank()) throw new RevenueException(Kind.INVALID, "a reason is required to reject a change");
        return tx.execute(ctx, () -> {
            TariffChange c = repo.findChange(ctx.tenantId(), changeId, true).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "change not found"));
            if (!STATUS_DRAFT.equals(c.status())) throw new RevenueException(Kind.VERSION_CONFLICT, "the change was already decided");
            if (c.maker().equals(ctx.actorId())) throw new RevenueException(Kind.SEPARATION_OF_DUTIES, "the person who proposed a change cannot reject it; ask another admin");
            if (!repo.decideChange(ctx.tenantId(), c.id(), STATUS_REJECTED, ctx.actorId(), now(), reason.trim(), null)) throw new RevenueException(Kind.VERSION_CONFLICT, "the change was already decided");
            audit.record(ctx, null, "UPDATE_TARIFF", c.id(), "Rejected tariff change " + c.op() + " " + c.tariffCode());
            return repo.findChange(ctx.tenantId(), c.id(), false).orElseThrow();
        });
    }

    public TariffChange getChange(TenantContext ctx, String id) {
        requireRole(ctx, TARIFF_READ_ROLES_ADMIN);
        return tx.execute(ctx, () -> repo.findChange(ctx.tenantId(), id, false).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "change not found")));
    }

    public Page<TariffChange> changes(TenantContext ctx, String status, String cursor, int limit) {
        requireRole(ctx, TARIFF_READ_ROLES_ADMIN);
        return tx.execute(ctx, () -> repo.changes(ctx.tenantId(), status, cursor, bounded(limit)));
    }

    public static final Set<String> TARIFF_READ_ROLES_ADMIN = Set.of("admin", "saas_admin");

    private TariffChange save(TenantContext ctx, TariffChange c) {
        repo.insertChange(ctx.tenantId(), c);
        audit.record(ctx, null, "UPDATE_TARIFF", c.id(), "Proposed tariff change " + c.op() + " " + c.tariffCode() + " (draft, needs a second admin)");
        return c;
    }

    private static long num(java.util.Map<String, Object> p, String k) { return ((Number) p.get(k)).longValue(); }
    private static Long opt(java.util.Map<String, Object> p, String k) { return p.containsKey(k) ? ((Number) p.get(k)).longValue() : null; }
    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }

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
