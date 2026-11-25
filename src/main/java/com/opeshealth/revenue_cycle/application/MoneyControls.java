package com.opeshealth.revenue_cycle.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.revenue_cycle.domain.Billing.*;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * W4 money rules (D1110-D1119). No price, limit or tolerance is defined here: the list price comes from the clinic's tariff table, and an unconfigured list means every
 * price is "off-list" (refused, unless a supervisor overrides with a written reason). Rules:
 * (1) an invoice line price must equal the clinic's tariff price, else it is refused; a supervisor (role admin; no separate supervisor role exists yet, see CLINICAL_REVIEW_TODO)
 * may accept it with a written reason, recorded append-only; (2) a manual mobile-money payment needs a proof reference besides its transaction reference (the duplicate-reference
 * check is the existing unique index); (3) finance reconciles a manual payment against the merchant statement, by someone other than the person who recorded it;
 * (4) refunds are requested by a cashier or admin and decided by a DIFFERENT admin with a written reason (dual control). Over/wrong payments are refused by the invoice itself.
 */
public class MoneyControls {
    public static final Set<String> SUPERVISOR_ROLES = Set.of("admin");
    public static final Set<String> REFUND_REQUEST_ROLES = Set.of("admin", "cashier");
    public static final Set<String> FINANCE_ROLES = Set.of("admin");
    public static final Set<String> READ_ROLES = Set.of("admin", "cashier", "clinician", "saas_admin", "accountant");
    /** feat/rbac-tightening: refunds are payment records: the billing readers, no clinician (the money rules switch itself stays readable to READ_ROLES). */
    public static final Set<String> REFUND_READ_ROLES = Set.of("admin", "cashier", "saas_admin", "accountant");
    /** Reading the unreconciled-payments list (financial fields only; reconciling stays FINANCE_ROLES): admin and the read-only accountant. */
    public static final Set<String> RECONCILIATION_READ_ROLES = Set.of("admin", "accountant");

    public record Refund(String id, String facilityId, String paymentId, String invoiceId, long amount, String reason, String status, String requestedBy, Instant requestedAt,
                         String decidedBy, Instant decidedAt, String decisionReason, String reasonCategory) {
        /** Finance-only (accountant) projection: the reason CATEGORY stays, the free-text request and decision reasons (which may name the patient or describe care) are withheld. */
        public Refund forFinance() { return new Refund(id, facilityId, paymentId, invoiceId, amount, null, status, requestedBy, requestedAt, decidedBy, decidedAt, null, reasonCategory); }
    }

    /** Enumerated refund reason categories (V60422); 'other' is the default and the backfill of refunds requested before categories existed. */
    public static final List<String> REFUND_REASON_CATEGORIES = List.of("overpayment", "duplicate_payment", "service_not_rendered", "billing_error", "insurance_adjustment", "patient_request", "other");

    /** Role gate for the refund request, checked before the body is read. */
    public void requireRefundRequester(TenantContext ctx) { requireRole(ctx, REFUND_REQUEST_ROLES); }
    public record Reconciliation(String paymentId, String statementReference, String note, String reconciledBy, Instant reconciledAt) {}
    public record Rules(boolean enforced, boolean tenantSet, String updatedBy, Instant updatedAt) {}
    public record Page<T>(List<T> items, String nextCursor) {}
    /** An off-list line found at invoice creation. */
    public record OffList(int position, String description, long unitPrice, Long listedPrice) {}

    private final TenantScopedTransactions tx;
    private final JdbcTemplate jdbc;
    private final RevenueRepository repo;
    private final TariffRepository tariffs;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private final boolean defaultEnforced;
    private AuditRecorder audit = AuditRecorder.NONE;

    public MoneyControls(TenantScopedTransactions tx, JdbcTemplate jdbc, RevenueRepository repo, TariffRepository tariffs, IdempotencyKeys idempotency, Clock clock, boolean defaultEnforced) {
        this.tx = tx; this.jdbc = jdbc; this.repo = repo; this.tariffs = tariffs; this.idempotency = idempotency; this.clock = clock; this.defaultEnforced = defaultEnforced;
    }

    public MoneyControls withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    /** Role gate for a controller that must judge the role before the body. */
    public void requireSupervisor(TenantContext ctx) { requireRole(ctx, SUPERVISOR_ROLES); }

    // ---- rules switch -------------------------------------------------------------------------------------------------------------------------------

    /** Inside a caller's transaction. */
    public boolean enforced(TenantContext ctx) {
        List<Boolean> v = jdbc.queryForList("select enforce_rules from revenue_cycle.money_rules where tenant_id = ?", Boolean.class, ctx.tenantId());
        return v.isEmpty() ? defaultEnforced : v.get(0);
    }

    public Rules rules(TenantContext ctx) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> jdbc.query("select enforce_rules, updated_by, updated_at from revenue_cycle.money_rules where tenant_id = ?",
                (rs, i) -> new Rules(rs.getBoolean(1), true, rs.getString(2), rs.getTimestamp(3).toInstant()), ctx.tenantId()).stream().findFirst().orElse(new Rules(defaultEnforced, false, null, null)));
    }

    public Rules setRules(TenantContext ctx, Boolean enforce, String reason, String key) {
        requireRole(ctx, SUPERVISOR_ROLES);
        requireKey(key);
        if (enforce == null) throw new RevenueException(Kind.INVALID, "enforce is required");
        String why = requireText(reason, "a written reason is required", 500);
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("money-rules|" + enforce + "|" + why);
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent() && !prior.get().requestHash().equals(hash)) throw new RevenueException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
            if (prior.isEmpty()) {
                jdbc.update("insert into revenue_cycle.money_rules (tenant_id, enforce_rules, updated_by, updated_at) values (?,?,?,?) on conflict (tenant_id) do update set enforce_rules = excluded.enforce_rules, updated_by = excluded.updated_by, updated_at = excluded.updated_at",
                        ctx.tenantId(), enforce, ctx.actorId(), ts(now()));
                audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", "money_rules", "Money rules " + (enforce ? "ENFORCED" : "OFF") + "; reason: " + why);
                idempotency.remember(ctx.tenantId(), key, hash, "money_rules");
            }
            return jdbc.query("select enforce_rules, updated_by, updated_at from revenue_cycle.money_rules where tenant_id = ?", (rs, i) -> new Rules(rs.getBoolean(1), true, rs.getString(2), rs.getTimestamp(3).toInstant()), ctx.tenantId()).get(0);
        });
    }

    // ---- 1. price list ------------------------------------------------------------------------------------------------------------------------------

    /** Lines whose unit price is not the clinic's tariff price. Call inside the invoice transaction. Empty when the rules are not enforced. */
    public List<OffList> offListLines(TenantContext ctx, List<Line> lines) {
        List<OffList> out = new ArrayList<>();
        if (!enforced(ctx)) return out;
        for (int i = 0; i < lines.size(); i++) {
            Line l = lines.get(i);
            String ref = l.tariffCode() != null && !l.tariffCode().isBlank() ? l.tariffCode() : l.description();
            Optional<com.opeshealth.revenue_cycle.domain.Tariffs.TariffPrice> t = tariffs.findTariffByCodeOrName(ctx.tenantId(), ref);
            if (t.isEmpty() || t.get().standardPriceXaf() != l.unitPrice()) out.add(new OffList(i, l.description(), l.unitPrice(), t.map(x -> x.standardPriceXaf()).orElse(null)));
        }
        return out;
    }

    /** Refuses off-list lines unless a supervisor gave a written reason; returns the overrides to record once the invoice row exists. */
    public List<OffList> requireListPricesOrOverride(TenantContext ctx, List<Line> lines, String overrideReason) {
        List<OffList> off = offListLines(ctx, lines);
        if (off.isEmpty()) return off;
        String first = off.get(0).description();
        if (overrideReason == null || overrideReason.isBlank()) throw new RevenueException(Kind.INVALID, off.size() + " line(s) are off the price list (first: '" + first + "'); a supervisor needs a written priceOverrideReason to accept them");
        if (ctx.roles().stream().noneMatch(SUPERVISOR_ROLES::contains)) throw new RevenueException(Kind.FORBIDDEN, "only a supervisor may accept off-list prices");
        requireText(overrideReason, "a written reason is required", 500);
        return off;
    }

    public void recordOverrides(TenantContext ctx, String invoiceId, List<OffList> off, String reason) {
        Timestamp at = ts(now());
        for (OffList o : off) {
            jdbc.update("insert into revenue_cycle.price_override (tenant_id, id, invoice_id, line_position, description, unit_price, listed_price, reason, approved_by, approved_at) values (?,?,?,?,?,?,?,?,?,?)",
                    ctx.tenantId(), UUID.randomUUID().toString(), invoiceId, o.position(), cut(o.description(), 300), o.unitPrice(), o.listedPrice(), reason.trim(), ctx.actorId(), at);
        }
        if (!off.isEmpty()) audit.record(ctx, null, "CREATE_INVOICE", invoiceId, "Supervisor accepted " + off.size() + " off-list price(s); reason: " + cut(reason.trim(), 200));
    }

    /** An unpriced charge line has no list price by definition: when the rules are enforced only a supervisor, with a written reason, may price it. */
    public String requireSupervisorForUnpricedLine(TenantContext ctx, String overrideReason) {
        if (!enforced(ctx)) return null;
        if (ctx.roles().stream().noneMatch(SUPERVISOR_ROLES::contains)) throw new RevenueException(Kind.FORBIDDEN, "this line has no list price; only a supervisor may price it");
        return requireText(overrideReason, "a written overrideReason is required to price a line that has no list price", 500);
    }

    public void recordLineOverride(TenantContext ctx, String invoiceId, int position, String description, long unitPrice, String reason) {
        recordOverrides(ctx, invoiceId, List.of(new OffList(position, description, unitPrice, null)), reason);
    }

    // ---- 2. mobile-money proof ----------------------------------------------------------------------------------------------------------------------

    /** Before the payment is stored: a manual mobile-money entry needs a proof reference when the rules are enforced. Returns the trimmed proof or null. */
    public String requireProof(TenantContext ctx, Method method, String proof) {
        boolean need = method == Method.MOBILE_MONEY && enforced(ctx);
        if (need && (proof == null || proof.isBlank())) throw new RevenueException(Kind.INVALID, "a proof reference (for example the confirmation message or receipt number) is required for a manual mobile-money payment");
        return proof == null || proof.isBlank() ? null : requireText(proof, "proof", 500);
    }

    public void recordProof(TenantContext ctx, String paymentId, String proof) {
        if (proof == null) return;
        jdbc.update("insert into revenue_cycle.payment_proof (tenant_id, payment_id, proof, captured_by, captured_at) values (?,?,?,?,?)", ctx.tenantId(), paymentId, proof, ctx.actorId(), ts(now()));
    }

    // ---- 3. reconciliation --------------------------------------------------------------------------------------------------------------------------

    public Reconciliation reconcile(TenantContext ctx, String paymentId, String statementReference, String note, String key) {
        requireRole(ctx, FINANCE_ROLES);
        requireKey(key);
        String st = requireText(statementReference, "statementReference (the merchant statement line checked) is required", 200);
        String nt = note == null || note.isBlank() ? null : cut(note.trim(), 500);
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("reconcile|" + paymentId + "|" + st + "|" + nt);
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new RevenueException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                { var rep = reconciliation(ctx, paymentId).orElseThrow(); requireFacilityOfPayment(ctx, paymentId); return rep; }
            }
            Payment p = repo.findPayment(ctx.tenantId(), paymentId).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "payment not found"));
            if (!ctx.canAccessFacility(p.facilityId())) throw new RevenueException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            if (p.method() == Method.CASH) throw new RevenueException(Kind.INVALID, "only a manual mobile-money, bank or insurance entry is reconciled against a statement; cash is counted at shift close");
            if (p.recordedByActor().equals(ctx.actorId())) throw new RevenueException(Kind.FORBIDDEN, "the person who recorded the payment cannot reconcile it");
            if (reconciliation(ctx, paymentId).isPresent()) throw new RevenueException(Kind.VERSION_CONFLICT, "this payment is already reconciled");
            jdbc.update("insert into revenue_cycle.payment_reconciliation (tenant_id, payment_id, statement_reference, note, reconciled_by, reconciled_at) values (?,?,?,?,?,?)", ctx.tenantId(), paymentId, st, nt, ctx.actorId(), ts(now()));
            audit.record(ctx, p.facilityId(), "RECORD_PAYMENT", paymentId, "Payment " + p.paymentNumber() + " reconciled against statement reference " + st);
            idempotency.remember(ctx.tenantId(), key, hash, paymentId);
            return reconciliation(ctx, paymentId).orElseThrow();
        });
    }

    private void requireFacilityOfPayment(TenantContext ctx, String paymentId) {
        Payment p = repo.findPayment(ctx.tenantId(), paymentId).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "payment not found"));
        if (!ctx.canAccessFacility(p.facilityId())) throw new RevenueException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }

    private Optional<Reconciliation> reconciliation(TenantContext ctx, String paymentId) {
        return jdbc.query("select payment_id, statement_reference, note, reconciled_by, reconciled_at from revenue_cycle.payment_reconciliation where tenant_id = ? and payment_id = ?",
                (rs, i) -> new Reconciliation(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant()), ctx.tenantId(), paymentId).stream().findFirst();
    }

    public Page<Payment> unreconciled(TenantContext ctx, int limit) {
        requireRole(ctx, RECONCILIATION_READ_ROLES);
        int n = Math.max(1, Math.min(limit, 200));
        return tx.execute(ctx, () -> {
            List<String> ids = jdbc.queryForList("select p.id from revenue_cycle.payment p where p.tenant_id = ? and p.method <> 'cash' and not exists (select 1 from revenue_cycle.payment_reconciliation r where r.tenant_id = p.tenant_id and r.payment_id = p.id) order by p.paid_at, p.id limit ?", String.class, ctx.tenantId(), n);
            List<Payment> out = new ArrayList<>();
            for (String id : ids) repo.findPayment(ctx.tenantId(), id).filter(p -> ctx.canAccessFacility(p.facilityId())).ifPresent(out::add);
            return new Page<>(out, null);
        });
    }

    // ---- 4. refunds (dual control) -----------------------------------------------------------------------------------------------------------------

    public Refund requestRefund(TenantContext ctx, String paymentId, Long amount, String reason, String key) { return requestRefund(ctx, paymentId, amount, reason, null, key); }

    public Refund requestRefund(TenantContext ctx, String paymentId, Long amount, String reason, String reasonCategory, String key) {
        requireRole(ctx, REFUND_REQUEST_ROLES);
        requireKey(key);
        String category = reasonCategory == null || reasonCategory.isBlank() ? "other" : reasonCategory.trim();
        if (!REFUND_REASON_CATEGORIES.contains(category)) throw new RevenueException(Kind.INVALID, "reasonCategory must be one of " + REFUND_REASON_CATEGORIES);
        if (amount == null || amount <= 0) throw new RevenueException(Kind.INVALID, "amount must be a positive whole number");
        String why = requireText(reason, "a written reason is required", 500);
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("refund-request|" + paymentId + "|" + amount + "|" + why + ("other".equals(category) ? "" : "|" + category));
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new RevenueException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                { var rep = find(ctx, prior.get().resultId()).orElseThrow(); if (!ctx.canAccessFacility(rep.facilityId())) throw new RevenueException(Kind.FACILITY_FORBIDDEN, "facility not allowed"); return rep; }
            }
            Payment p = repo.findPayment(ctx.tenantId(), paymentId).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "payment not found"));
            if (!ctx.canAccessFacility(p.facilityId())) throw new RevenueException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            Long committed = jdbc.queryForObject("select coalesce(sum(amount), 0) from revenue_cycle.refund where tenant_id = ? and payment_id = ? and status in ('requested', 'approved')", Long.class, ctx.tenantId(), paymentId);
            if (amount > p.amount() - (committed == null ? 0 : committed)) throw new RevenueException(Kind.INVALID, "the refund exceeds what is left of the payment (requested and approved refunds count)");
            String id = UUID.randomUUID().toString();
            jdbc.update("insert into revenue_cycle.refund (tenant_id, id, facility_id, payment_id, invoice_id, amount, reason, status, requested_by, requested_at, reason_category) values (?,?,?,?,?,?,?,'requested',?,?,?)",
                    ctx.tenantId(), id, p.facilityId(), paymentId, p.invoiceId(), amount, why, ctx.actorId(), ts(now()), category);
            audit.record(ctx, p.facilityId(), "RECORD_PAYMENT", id, "Refund of " + amount + " XAF requested on payment " + p.paymentNumber() + "; reason: " + cut(why, 200));
            idempotency.remember(ctx.tenantId(), key, hash, id);
            return find(ctx, id).orElseThrow();
        });
    }

    public Refund decideRefund(TenantContext ctx, String id, boolean approve, String reason, String key) {
        requireRole(ctx, SUPERVISOR_ROLES);
        requireKey(key);
        String why = requireText(reason, "a written decision reason is required", 500);
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("refund-decision|" + id + "|" + approve + "|" + why);
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new RevenueException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                { var rep = find(ctx, id).orElseThrow(); if (!ctx.canAccessFacility(rep.facilityId())) throw new RevenueException(Kind.FACILITY_FORBIDDEN, "facility not allowed"); return rep; }
            }
            Refund r = find(ctx, id).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "refund not found"));
            if (!ctx.canAccessFacility(r.facilityId())) throw new RevenueException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            if (!"requested".equals(r.status())) throw new RevenueException(Kind.VERSION_CONFLICT, "the refund was already decided");
            if (r.requestedBy().equals(ctx.actorId())) throw new RevenueException(Kind.FORBIDDEN, "dual control: the person who requested a refund cannot decide it");
            int n = jdbc.update("update revenue_cycle.refund set status = ?, decided_by = ?, decided_at = ?, decision_reason = ? where tenant_id = ? and id = ? and status = 'requested'",
                    approve ? "approved" : "rejected", ctx.actorId(), ts(now()), why, ctx.tenantId(), id);
            if (n != 1) throw new RevenueException(Kind.VERSION_CONFLICT, "the refund was already decided");
            if (approve) {
                Invoice before = repo.findInvoice(ctx.tenantId(), r.invoiceId(), true).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "invoice not found"));
                Invoice after;
                try { after = before.withRefund(r.amount()); } catch (BillingValidationException e) { throw new RevenueException(Kind.INVALID, e.getMessage()); }
                if (!repo.saveInvoice(ctx.tenantId(), before, after)) throw new RevenueException(Kind.VERSION_CONFLICT, "invoice changed concurrently");
            }
            audit.record(ctx, r.facilityId(), "RECORD_PAYMENT", id, "Refund of " + r.amount() + " XAF " + (approve ? "APPROVED" : "REJECTED") + "; reason: " + cut(why, 200));
            idempotency.remember(ctx.tenantId(), key, hash, id);
            return find(ctx, id).orElseThrow();
        });
    }

    public Refund getRefund(TenantContext ctx, String id) {
        requireRole(ctx, REFUND_READ_ROLES);
        return tx.execute(ctx, () -> find(ctx, id).filter(r -> ctx.canAccessFacility(r.facilityId())).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "refund not found")));
    }

    public Page<Refund> refunds(TenantContext ctx, String status, String cursor, int limit) {
        requireRole(ctx, REFUND_READ_ROLES);
        int n = Math.max(1, Math.min(limit, 200));
        return tx.execute(ctx, () -> {
            StringBuilder sql = new StringBuilder("select " + COLS + " from revenue_cycle.refund where tenant_id = ?");
            List<Object> a = new ArrayList<>(List.of(ctx.tenantId()));
            if (status != null) { sql.append(" and status = ?"); a.add(status); }
            if (cursor != null && !cursor.isBlank()) {
                int bar = cursor.indexOf('|');
                if (bar < 0) throw new RevenueException(Kind.INVALID, "invalid cursor");
                try { a.add(Timestamp.from(Instant.parse(cursor.substring(0, bar)))); } catch (java.time.format.DateTimeParseException e) { throw new RevenueException(Kind.INVALID, "invalid cursor"); }
                a.add(cursor.substring(bar + 1));
                sql.append(" and (requested_at, id) < (?, ?)");
            }
            sql.append(" order by requested_at desc, id desc limit ?");
            a.add(n + 1);
            List<Refund> rows = new ArrayList<>(jdbc.query(sql.toString(), (rs, i) -> map(rs), a.toArray()));
            rows.removeIf(r -> !ctx.canAccessFacility(r.facilityId()));
            String next = null;
            if (rows.size() > n) { rows = rows.subList(0, n); var last = rows.get(n - 1); next = last.requestedAt() + "|" + last.id(); }
            return new Page<>(List.copyOf(rows), next);
        });
    }

    private static final String COLS = "id, facility_id, payment_id, invoice_id, amount, reason, status, requested_by, requested_at, decided_by, decided_at, decision_reason, reason_category";

    private static Refund map(java.sql.ResultSet rs) throws java.sql.SQLException {
        Timestamp d = rs.getTimestamp("decided_at");
        return new Refund(rs.getString("id"), rs.getString("facility_id"), rs.getString("payment_id"), rs.getString("invoice_id"), rs.getLong("amount"), rs.getString("reason"), rs.getString("status"),
                rs.getString("requested_by"), rs.getTimestamp("requested_at").toInstant(), rs.getString("decided_by"), d == null ? null : d.toInstant(), rs.getString("decision_reason"), rs.getString("reason_category"));
    }

    private Optional<Refund> find(TenantContext ctx, String id) {
        return jdbc.query("select " + COLS + " from revenue_cycle.refund where tenant_id = ? and id = ?", (rs, i) -> map(rs), ctx.tenantId(), id).stream().findFirst();
    }

    // ---- helpers -------------------------------------------------------------------------------------------------------------------------------------

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
    private static Timestamp ts(Instant i) { return Timestamp.from(i); }
    private static String cut(String s, int n) { return s.length() <= n ? s : s.substring(0, n); }

    private static String requireText(String v, String message, int max) {
        if (v == null || v.isBlank()) throw new RevenueException(Kind.INVALID, message);
        if (v.trim().length() > max) throw new RevenueException(Kind.INVALID, "text too long (max " + max + ")");
        return v.trim();
    }

    private static String requireKey(String key) {
        if (key == null || key.isBlank()) throw new RevenueException(Kind.INVALID, "Idempotency-Key header is required");
        return key;
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new RevenueException(Kind.FORBIDDEN, "role not permitted");
    }
}
