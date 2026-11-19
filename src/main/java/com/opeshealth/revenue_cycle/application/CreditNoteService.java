package com.opeshealth.revenue_cycle.application;

import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.revenue_cycle.application.TariffLedgerService.EntryInput;
import com.opeshealth.revenue_cycle.domain.Tariffs.TransactionType;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Credit note and void of an invoice (module 51). Invoices are never edited or deleted: a linked credit note (kind credit = partial, void = the full outstanding total) with a mandatory reason
 * is proposed by a maker, frozen with a snapshot of the invoice, and approved by a different admin (maker-checker, enforced by platform.approval_guard() in the database). Approval posts the
 * reversing journal entry through TariffLedgerService.record (debit/credit accounts are supplied by the clinic, never assumed). The sum of non-rejected credit notes can never exceed the invoice total.
 * Roles: propose = admin|cashier; approve/reject = admin; read = admin|cashier|saas_admin.
 */
public class CreditNoteService {
    public static final Set<String> PROPOSE_ROLES = Set.of("admin", "cashier");
    public static final Set<String> DECIDE_ROLES = Set.of("admin");
    public static final Set<String> READ_ROLES = Set.of("admin", "cashier", "saas_admin", "accountant");

    public record CreditNote(String id, String facilityId, String invoiceId, String noteNumber, String kind, long amountXaf, String reason, String debitCode, String debitName, String creditCode, String creditName,
                             String invoiceSnapshot, String status, String maker, Instant madeAt, String checker, Instant decidedAt, String decisionNote, String appliedRef) {}
    public record Proposal(String invoiceId, String kind, Long amountXaf, String reason, String debitCode, String debitName, String creditCode, String creditName) {}

    private AuditRecorder audit = AuditRecorder.NONE;
    private final TenantScopedTransactions tx;
    private final JdbcTemplate jdbc;
    private final TariffLedgerService ledger;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public CreditNoteService(TenantScopedTransactions tx, JdbcTemplate jdbc, TariffLedgerService ledger, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.jdbc = jdbc; this.ledger = ledger; this.idempotency = idempotency; this.clock = clock;
    }

    public CreditNoteService withAudit(AuditRecorder a) { this.audit = java.util.Objects.requireNonNull(a); return this; }

    private static final org.springframework.jdbc.core.RowMapper<CreditNote> MAP = (rs, i) -> new CreditNote(rs.getString("id"), rs.getString("facility_id"), rs.getString("invoice_id"), rs.getString("note_number"), rs.getString("kind"),
            rs.getLong("amount_xaf"), rs.getString("reason"), rs.getString("debit_code"), rs.getString("debit_name"), rs.getString("credit_code"), rs.getString("credit_name"), rs.getString("invoice_snapshot"), rs.getString("status"),
            rs.getString("maker"), rs.getTimestamp("made_at").toInstant(), rs.getString("checker"), rs.getTimestamp("decided_at") == null ? null : rs.getTimestamp("decided_at").toInstant(), rs.getString("decision_note"), rs.getString("applied_ref"));

    public CreditNote propose(TenantContext ctx, Proposal in, String key) {
        requireRole(ctx, PROPOSE_ROLES);
        if (in == null || blank(in.invoiceId())) throw new RevenueException(Kind.INVALID, "invoiceId is required");
        if (!"credit".equals(in.kind()) && !"void".equals(in.kind())) throw new RevenueException(Kind.INVALID, "kind must be credit or void");
        if (blank(in.reason()) || in.reason().length() > 500) throw new RevenueException(Kind.INVALID, "a reason is required (max 500)");
        if (blank(in.debitCode()) || blank(in.debitName()) || blank(in.creditCode()) || blank(in.creditName())) throw new RevenueException(Kind.INVALID, "the reversing journal accounts (debit and credit code and name) are required");
        if ("credit".equals(in.kind()) && (in.amountXaf() == null || in.amountXaf() <= 0)) throw new RevenueException(Kind.INVALID, "amountXaf must be positive for a credit note");
        return tx.execute(ctx, () -> {
            String hash = null;
            if (key != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("creditnote|" + in);
                var prior = idempotency.find(ctx.tenantId(), key);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new RevenueException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    return find(ctx, prior.get().resultId());
                }
            }
            var inv = jdbc.queryForList("select facility_id, invoice_number, status, total_amount, version from revenue_cycle.invoice where tenant_id = ? and id = ? for update", ctx.tenantId(), in.invoiceId());
            if (inv.isEmpty()) throw new RevenueException(Kind.NOT_FOUND, "invoice not found");
            String facility = (String) inv.get(0).get("facility_id");
            if (!ctx.canAccessFacility(facility)) throw new RevenueException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            String status = (String) inv.get(0).get("status");
            if ("draft".equals(status)) throw new RevenueException(Kind.INVALID, "a draft invoice is not issued; it needs no credit note");
            long total = ((Number) inv.get(0).get("total_amount")).longValue();
            long used = jdbc.queryForObject("select coalesce(sum(amount_xaf), 0) from revenue_cycle.credit_note where tenant_id = ? and invoice_id = ? and status <> 'rejected'", Long.class, ctx.tenantId(), in.invoiceId());
            long remaining = total - used;
            long amount = "void".equals(in.kind()) ? remaining : in.amountXaf();
            if (remaining <= 0 || amount <= 0) throw new RevenueException(Kind.INVALID, "the invoice is already fully credited");
            if (amount > remaining) throw new RevenueException(Kind.INVALID, "the credit exceeds the credit still available on the invoice (" + remaining + " XAF)");
            String id = UUID.randomUUID().toString();
            int seq = jdbc.queryForObject("select count(*) + 1 from revenue_cycle.credit_note where tenant_id = ? and invoice_id = ?", Integer.class, ctx.tenantId(), in.invoiceId());
            String number = "CN-" + inv.get(0).get("invoice_number") + "-" + seq;
            String snapshot = jdbc.queryForObject("""
                    select jsonb_build_object('invoice', to_jsonb(i) - 'pricing_snapshot', 'lines', coalesce((select jsonb_agg(to_jsonb(l) order by l.position) from revenue_cycle.invoice_line l where l.tenant_id = i.tenant_id and l.invoice_id = i.id), '[]'::jsonb),
                           'creditedBefore', ?::bigint, 'frozenAt', now())::text from revenue_cycle.invoice i where i.tenant_id = ? and i.id = ?""", String.class, used, ctx.tenantId(), in.invoiceId());
            Instant at = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            jdbc.update("insert into revenue_cycle.credit_note (tenant_id, id, facility_id, invoice_id, note_number, kind, amount_xaf, reason, debit_code, debit_name, credit_code, credit_name, invoice_snapshot, maker, made_at) values (?,?,?,?,?,?,?,?,?,?,?,?,?::jsonb,?,?)",
                    ctx.tenantId(), id, facility, in.invoiceId(), number, in.kind(), amount, in.reason().trim(), in.debitCode().trim(), in.debitName().trim(), in.creditCode().trim(), in.creditName().trim(), snapshot, ctx.actorId(), java.sql.Timestamp.from(at));
            audit.record(ctx, facility, "UPDATE_TARIFF", id, "Proposed credit note " + number + " (" + in.kind() + ", " + amount + " XAF), needs a second admin");
            if (hash != null) idempotency.remember(ctx.tenantId(), key, hash, id);
            return find(ctx, id);
        });
    }

    public CreditNote approve(TenantContext ctx, String id, String note) {
        requireRole(ctx, DECIDE_ROLES);
        return tx.execute(ctx, () -> {
            CreditNote c = find(ctx, id);
            if (!"draft".equals(c.status())) throw new RevenueException(Kind.VERSION_CONFLICT, "credit note is already " + c.status());
            if (c.maker().equals(ctx.actorId())) throw new RevenueException(Kind.SEPARATION_OF_DUTIES, "the person who proposed a credit note cannot approve it");
            var entry = ledger.record(ctx, new EntryInput(TransactionType.PATIENT_BILLING, c.debitCode(), c.debitName(), c.creditCode(), c.creditName(), c.amountXaf(), c.id(),
                    "Credit note " + c.noteNumber() + " reverses invoice " + c.invoiceId() + ": " + c.reason()), "creditnote-" + c.id());
            jdbc.update("update revenue_cycle.credit_note set status = 'approved', checker = ?, decided_at = ?, decision_note = ?, applied_ref = ? where tenant_id = ? and id = ?",
                    ctx.actorId(), java.sql.Timestamp.from(Instant.now(clock)), blank(note) ? null : note.trim(), entry.id(), ctx.tenantId(), id);
            audit.record(ctx, c.facilityId(), "UPDATE_TARIFF", id, "Approved credit note " + c.noteNumber() + " and posted reversing journal entry " + entry.id());
            return find(ctx, id);
        });
    }

    public CreditNote reject(TenantContext ctx, String id, String reason) {
        requireRole(ctx, DECIDE_ROLES);
        if (blank(reason)) throw new RevenueException(Kind.INVALID, "a rejection needs a reason");
        return tx.execute(ctx, () -> {
            CreditNote c = find(ctx, id);
            if (!"draft".equals(c.status())) throw new RevenueException(Kind.VERSION_CONFLICT, "credit note is already " + c.status());
            if (c.maker().equals(ctx.actorId())) throw new RevenueException(Kind.SEPARATION_OF_DUTIES, "the person who proposed a credit note cannot decide it");
            jdbc.update("update revenue_cycle.credit_note set status = 'rejected', checker = ?, decided_at = ?, decision_note = ? where tenant_id = ? and id = ?", ctx.actorId(), java.sql.Timestamp.from(Instant.now(clock)), reason.trim(), ctx.tenantId(), id);
            audit.record(ctx, c.facilityId(), "UPDATE_TARIFF", id, "Rejected credit note " + c.noteNumber());
            return find(ctx, id);
        });
    }

    private CreditNote find(TenantContext ctx, String id) {
        CreditNote c = jdbc.query("select id, facility_id, invoice_id, note_number, kind, amount_xaf, reason, debit_code, debit_name, credit_code, credit_name, invoice_snapshot::text as invoice_snapshot, status, maker, made_at, checker, decided_at, decision_note, applied_ref from revenue_cycle.credit_note where tenant_id = ? and id = ?",
                MAP, ctx.tenantId(), id).stream().findFirst().orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "credit note not found"));
        if (!ctx.canAccessFacility(c.facilityId())) throw new RevenueException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return c;
    }

    public CreditNote get(TenantContext ctx, String id) { requireRole(ctx, READ_ROLES); return tx.execute(ctx, () -> find(ctx, id)); }

    public List<CreditNote> list(TenantContext ctx, String invoiceId, String status, int limit) {
        requireRole(ctx, READ_ROLES);
        boolean all = ctx.allowedFacilityIds().contains("*");
        return tx.execute(ctx, () -> jdbc.query("select id, facility_id, invoice_id, note_number, kind, amount_xaf, reason, debit_code, debit_name, credit_code, credit_name, invoice_snapshot::text as invoice_snapshot, status, maker, made_at, checker, decided_at, decision_note, applied_ref from revenue_cycle.credit_note where tenant_id = ? and (?::text is null or invoice_id = ?) and (?::text is null or status = ?) and (? or facility_id is null or facility_id = any (?)) order by made_at desc, id desc limit ?",
                MAP, ctx.tenantId(), invoiceId, invoiceId, status, status, all, ctx.allowedFacilityIds().toArray(new String[0]), Math.max(1, Math.min(limit, 200))));
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
    private static void requireRole(TenantContext ctx, Set<String> allowed) { if (ctx.roles().stream().noneMatch(allowed::contains)) throw new RevenueException(Kind.FORBIDDEN, "role not permitted"); }
}
