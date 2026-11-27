package com.opeshealth.revenue_cycle.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.revenue_cycle.application.RevenueRepository.Page;
import com.opeshealth.revenue_cycle.domain.Billing.*;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Invoices and payments. Roles are placeholders (D37): write = admin (there is no cashier/billing role yet); read = admin|clinician|saas_admin.
 * Invoice numbers INV-YYYY-NNN start at 81 and payment numbers PAY-YYYY-NNN at 101 per facility and year (TypeScript seeds; configurable).
 */
public class BillingService {
    /** Tenant audit trail (D250); wired by the module configuration, {@link AuditRecorder#NONE} only where a test builds the service by hand. */
    private AuditRecorder audit = AuditRecorder.NONE;

    /** Wires the audit trail (D250). Returns this service. */
    public BillingService withAudit(AuditRecorder audit) {
        this.audit = java.util.Objects.requireNonNull(audit, "audit");
        return this;
    }

    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");
    public static final Set<String> WRITE_ROLES = Set.of("admin");
    /** Pharmacy audit (section 6): creating an invoice (POST /invoices) adds the cashier, who bills the counter sale; every other WRITE_ROLES route stays admin. */
    public static final Set<String> CREATE_ROLES = Set.of("admin", "cashier");
    /** Patient-chart invoice list (by-patient): staff only, no cashier. feat/rbac-tightening: clinician removed (no consultation estimate is served from invoices). */
    public static final Set<String> PATIENT_INVOICE_ROLES = Set.of("admin", "saas_admin");
    /** The cashier desk (D760): reads invoices and payments and records payments; does NOT create invoices (admin) or open/close shifts. feat/rbac-tightening: clinician removed. */
    public static final Set<String> BILLING_READ_ROLES = Set.of("admin", "saas_admin", "cashier", "accountant");
    /** feat/rbac-tightening (owner-approved): the pharmacy assistant takes payment for a PHARMACY SALE only: it reads and pays invoices whose every line is a pharmacy line. */
    public static final String PHARMACY_DESK = "pharmacy_assistant";
    public static final Set<String> INVOICE_READ_ROLES = Set.of("admin", "saas_admin", "cashier", "accountant", PHARMACY_DESK);
    public static final Set<String> PAYMENT_ROLES = Set.of("admin", "cashier", PHARMACY_DESK);

    /** True when the caller reaches billing ONLY as the pharmacy desk (no admin, cashier or finance role). */
    public static boolean pharmacyDeskOnly(TenantContext ctx) {
        return ctx.hasRole(PHARMACY_DESK) && ctx.roles().stream().noneMatch(r -> BILLING_READ_ROLES.contains(r));
    }

    /** The pharmacy desk sees and pays only a pharmacy sale: an invoice whose every line is a PHARMACY line. Any other caller passes. */
    public static void requirePharmacySale(TenantContext ctx, Invoice inv) {
        if (!pharmacyDeskOnly(ctx)) return;
        if (inv.lines().isEmpty() || inv.lines().stream().anyMatch(l -> l.category() != Category.PHARMACY))
            throw new RevenueException(Kind.FORBIDDEN, "the pharmacy desk handles a pharmacy sale only (every invoice line a pharmacy line)");
    }
    /** Pricing an unpriced charge line (D764): admin or cashier. */
    public static final Set<String> PRICE_ROLES = Set.of("admin", "cashier");

    /**
     * {@code patientId} names a registered patient; OR (pharmacy audit, walk-in counter sale) {@code patientId} is null and {@code customerName} + {@code facilityId} name a walk-in customer:
     * the invoice then carries no patient record (its patient id is {@link com.opeshealth.revenue_cycle.domain.Billing#WALK_IN_PREFIX} + the invoice id, which matches no patient) and no insurance.
     */
    public record InvoiceInput(String patientId, LocalDate dueDate, Status status, List<Line> lines, long tax, long discount, String insurancePolicyId, String priceOverrideReason,
                               String customerName, String facilityId) {
        public InvoiceInput(String patientId, LocalDate dueDate, Status status, List<Line> lines, long tax, long discount, String insurancePolicyId, String priceOverrideReason) {
            this(patientId, dueDate, status, lines, tax, discount, insurancePolicyId, priceOverrideReason, null, null);
        }
        public InvoiceInput(String patientId, LocalDate dueDate, Status status, List<Line> lines, long tax, long discount, String insurancePolicyId) { this(patientId, dueDate, status, lines, tax, discount, insurancePolicyId, null); }
    }
    public record PaymentInput(String invoiceId, long amount, Method method, String provider, String reference, String proofReference) {
        public PaymentInput(String invoiceId, long amount, Method method, String provider, String reference) { this(invoiceId, amount, method, provider, reference, null); }
    }

    /** W4 money rules (price list, mobile-money proof); null = not wired (tests that build the service by hand). */
    private MoneyControls money;

    public BillingService withMoneyControls(MoneyControls money) { this.money = money; return this; }

    private final TenantScopedTransactions tx;
    private final RevenueRepository repo;
    private final PatientDirectory patients;
    private final RevenueEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private final long invoiceStart;
    private final long paymentStart;
    private final CashRepository cash;

    public BillingService(TenantScopedTransactions tx, RevenueRepository repo, PatientDirectory patients, RevenueEvents events, IdempotencyKeys idempotency, Clock clock, long invoiceStart, long paymentStart) {
        this(tx, repo, patients, events, idempotency, clock, invoiceStart, paymentStart, null);
    }

    /** With a cash repository, a payment is attributed to the recording cashier's open shift and tallied there (D40). */
    public BillingService(TenantScopedTransactions tx, RevenueRepository repo, PatientDirectory patients, RevenueEvents events, IdempotencyKeys idempotency, Clock clock, long invoiceStart, long paymentStart, CashRepository cash) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock; this.invoiceStart = invoiceStart; this.paymentStart = paymentStart; this.cash = cash;
    }

    public Invoice createInvoice(TenantContext ctx, InvoiceInput in, String idempotencyKey) {
        requireRole(ctx, CREATE_ROLES);
        boolean walkIn = in.patientId() == null || in.patientId().isBlank();
        if (walkIn) {
            if (in.customerName() == null || in.customerName().isBlank()) throw new RevenueException(Kind.INVALID, "patientId or customerName is required");
            if (in.customerName().trim().length() > 200) throw new RevenueException(Kind.INVALID, "customerName is too long (200 characters at most)");
            if (in.facilityId() == null || in.facilityId().isBlank()) throw new RevenueException(Kind.INVALID, "facilityId is required for a walk-in customer");
            if (in.insurancePolicyId() != null && !in.insurancePolicyId().isBlank()) throw new RevenueException(Kind.INVALID, "a walk-in customer has no insurance policy");
            requireFacility(ctx, in.facilityId());
        } else if (in.patientId().startsWith(com.opeshealth.revenue_cycle.domain.Billing.WALK_IN_PREFIX)) {
            throw new RevenueException(Kind.NOT_FOUND, "patient not found");
        }
        return tx.execute(ctx, () -> {
            String hash = null;
            if (idempotencyKey != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("invoice|" + in);
                var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new RevenueException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    { var replayed = repo.findInvoice(ctx.tenantId(), prior.get().resultId(), false).orElseThrow(); requireFacility(ctx, replayed.facilityId()); return replayed; }   // D521: replay re-checks facility access
                }
            }
            String invoiceId = UUID.randomUUID().toString();
            PatientSummary pt = walkIn ? null : patients.find(ctx, in.patientId()).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "patient not found"));
            String facilityId = walkIn ? in.facilityId().trim() : pt.facilityId();
            String billedId = walkIn ? com.opeshealth.revenue_cycle.domain.Billing.WALK_IN_PREFIX + invoiceId : pt.id();
            String billedName = walkIn ? in.customerName().trim() : pt.fullName();
            Instant now = now();
            int year = now.atZone(ZoneOffset.UTC).getYear();
            long seq = repo.nextSequence(ctx.tenantId(), facilityId, "invoice", year, invoiceStart);
            Invoice inv = valid(() -> Invoice.create(invoiceId, facilityId, "INV-" + year + "-" + String.format("%03d", seq), billedId, billedName, now, in.dueDate(),
                    in.status() == null ? Status.UNPAID : in.status(), in.lines(), in.tax(), in.discount(), in.insurancePolicyId(), ctx.actorId()));
            var offList = money == null ? List.<MoneyControls.OffList>of() : money.requireListPricesOrOverride(ctx, inv.lines(), in.priceOverrideReason());   // W4: off-list prices are refused unless a supervisor writes a reason
            repo.insertInvoice(ctx.tenantId(), inv);
            if (money != null) money.recordOverrides(ctx, inv.id(), offList, in.priceOverrideReason());
            events.publish(ctx, inv.facilityId(), inv.id(), "invoice", "revenue_cycle.invoice.issued", "{\"invoiceId\":\"" + inv.id() + "\",\"number\":\"" + inv.invoiceNumber() + "\",\"total\":" + inv.totalAmount() + "}");
            audit.record(ctx, inv.facilityId(), "CREATE_INVOICE", inv.id(), "Created invoice " + inv.invoiceNumber() + " (" + inv.totalAmount() + " XAF)");
            if (hash != null) idempotency.remember(ctx.tenantId(), idempotencyKey, hash, inv.id());
            return inv;
        });
    }

    public Invoice getInvoice(TenantContext ctx, String id) {
        requireRole(ctx, INVOICE_READ_ROLES);
        return FinanceProjection.project(ctx, tx.execute(ctx, () -> { Invoice inv = loadInvoice(ctx, id, false); requirePharmacySale(ctx, inv); return inv; }));
    }

    public Page<Invoice> invoices(TenantContext ctx, String patientId, Status status, String cursor, int limit) {
        requireRole(ctx, INVOICE_READ_ROLES);
        boolean desk = pharmacyDeskOnly(ctx);
        if (desk && (patientId == null || patientId.isBlank())) throw new RevenueException(Kind.INVALID, "patientId is required for the pharmacy desk (it sees one patient's pharmacy sales)");
        var raw = tx.execute(ctx, () -> repo.invoices(ctx.tenantId(), patientId, status, ctx.allowedFacilityIds(), cursor, bounded(limit)));
        var page = desk ? new Page<>(raw.items().stream().filter(i -> !i.lines().isEmpty() && i.lines().stream().allMatch(l -> l.category() == Category.PHARMACY)).toList(), raw.nextCursor()) : raw;
        return FinanceProjection.financeOnly(ctx) ? new Page<>(page.items().stream().map(FinanceProjection::forFinance).toList(), page.nextCursor()) : page;
    }

    /** Records a payment and updates the invoice balance/status in one transaction (the invoice row is locked, so concurrent payments cannot overpay). */
    public Payment recordPayment(TenantContext ctx, PaymentInput in, String idempotencyKey) {
        requireRole(ctx, PAYMENT_ROLES);
        return tx.execute(ctx, () -> {
            String hash = null;
            if (idempotencyKey != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("payment|" + in);
                var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new RevenueException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    { var replayed = repo.findPayment(ctx.tenantId(), prior.get().resultId()).orElseThrow(); requireFacility(ctx, replayed.facilityId()); return replayed; }   // D521: replay re-checks facility access
                }
            }
            Invoice before = loadInvoice(ctx, in.invoiceId(), true);
            requirePharmacySale(ctx, before);
            Instant now = now();
            int year = now.atZone(ZoneOffset.UTC).getYear();
            Invoice after = valid(() -> before.withPayment(in.amount()));
            String proof = money == null ? null : money.requireProof(ctx, in.method(), in.proofReference());   // W4: a manual mobile-money entry needs its proof
            String ref = in.reference() == null ? "" : in.reference().trim();
            if (in.method() != null && in.method() != Method.CASH && !ref.isEmpty() && repo.referenceUsed(ctx.tenantId(), in.method(), in.provider(), ref)) {
                throw new RevenueException(Kind.INVALID, "this payment reference was already recorded");
            }
            long seq = repo.nextSequence(ctx.tenantId(), before.facilityId(), "payment", year, paymentStart);
            var shift = cash == null ? java.util.Optional.<com.opeshealth.revenue_cycle.domain.Cash.Shift>empty() : cash.findOpenShiftOf(ctx.tenantId(), ctx.actorId(), true);
            Payment p = valid(() -> new Payment(UUID.randomUUID().toString(), before.facilityId(), "PAY-" + year + "-" + String.format("%03d", seq), before.id(), in.amount(), in.method(), blankToNull(in.provider()), ref, now, ctx.actorId(),
                    shift.map(com.opeshealth.revenue_cycle.domain.Cash.Shift::id).orElse(null)));
            repo.insertPayment(ctx.tenantId(), p);
            if (money != null) money.recordProof(ctx, p.id(), proof);
            if (shift.isPresent()) {
                var s = shift.get();
                var tallied = valid(() -> s.withPayment(com.opeshealth.revenue_cycle.domain.Cash.TenderKind.of(in.method(), p.provider()), p.amount()));
                if (!cash.saveShift(ctx.tenantId(), s, tallied)) throw new RevenueException(Kind.VERSION_CONFLICT, "cashier shift changed concurrently");
            }
            if (!repo.saveInvoice(ctx.tenantId(), before, after)) throw new RevenueException(Kind.VERSION_CONFLICT, "invoice changed concurrently");
            events.publish(ctx, p.facilityId(), p.id(), "payment", "revenue_cycle.payment.recorded", "{\"paymentId\":\"" + p.id() + "\",\"invoiceId\":\"" + before.id() + "\",\"amount\":" + p.amount() + ",\"invoiceStatus\":\"" + after.status().db() + "\"}");
            audit.record(ctx, p.facilityId(), "RECORD_PAYMENT", p.id(), "Recorded " + p.amount() + " XAF payment (" + p.method().db() + ") " + p.paymentNumber() + " for invoice " + before.id());
            if (hash != null) idempotency.remember(ctx.tenantId(), idempotencyKey, hash, p.id());
            return p;
        });
    }

    public Payment getPayment(TenantContext ctx, String id) {
        requireRole(ctx, BILLING_READ_ROLES);
        return tx.execute(ctx, () -> {
            Payment p = repo.findPayment(ctx.tenantId(), id).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "payment not found"));
            requireFacility(ctx, p.facilityId());
            return p;
        });
    }

    /** Invoices of one patient (patient chart); staff only (no cashier). The patient must exist and be in the caller's facility scope. */
    public Page<Invoice> invoicesOfPatient(TenantContext ctx, String patientId, String cursor, int limit) {
        requireRole(ctx, PATIENT_INVOICE_ROLES);
        return tx.execute(ctx, () -> {
            PatientSummary pt = patients.find(ctx, patientId).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "patient not found"));
            requireFacility(ctx, pt.facilityId());
            return repo.invoices(ctx.tenantId(), pt.id(), null, ctx.allowedFacilityIds(), cursor, bounded(limit));
        });
    }

    public Page<Payment> payments(TenantContext ctx, String invoiceId, String cursor, int limit) {
        if (pharmacyDeskOnly(ctx) && invoiceId != null) {   // the pharmacy desk: the payments of ONE pharmacy-sale invoice (GET /invoices/{id}/payments), never the payment list
            tx.execute(ctx, () -> { requirePharmacySale(ctx, loadInvoice(ctx, invoiceId, false)); return null; });
            return tx.execute(ctx, () -> repo.payments(ctx.tenantId(), invoiceId, ctx.allowedFacilityIds(), cursor, bounded(limit)));
        }
        requireRole(ctx, BILLING_READ_ROLES);
        return tx.execute(ctx, () -> repo.payments(ctx.tenantId(), invoiceId, ctx.allowedFacilityIds(), cursor, bounded(limit)));
    }

    public record PricedLine(Invoice invoice, int position, boolean replay) {}

    /** Role gate first, so a refused role gets 403 whatever the path or body says. */
    public void requirePriceRole(TenantContext ctx) { requireRole(ctx, PRICE_ROLES); }

    /**
     * Prices one UNPRICED charge line of an open invoice (D764) at the unit price the caller supplies (whole XAF; the server never guesses or looks one up) and recalculates subtotal, total and
     * balance from the lines. Locks the invoice row; refuses a paid or void invoice and a line that is not unpriced. IDEMPOTENT: repeating the same price for a line already priced that way
     * changes nothing and answers a replay; a different price for an already priced line is a conflict (409). Audited. The Idempotency-Key is not needed: the line itself is the key.
     */
    public PricedLine priceLine(TenantContext ctx, String invoiceId, int position, long unitPriceXaf) { return priceLine(ctx, invoiceId, position, unitPriceXaf, null); }

    /** W4: with the money rules enforced a line that has no list price is priced only by a supervisor, with a written {@code overrideReason}. */
    public PricedLine priceLine(TenantContext ctx, String invoiceId, int position, long unitPriceXaf, String overrideReason) {
        requireRole(ctx, PRICE_ROLES);
        if (unitPriceXaf <= 0) throw new RevenueException(Kind.INVALID, "the unit price must be a positive whole number of XAF");
        return tx.execute(ctx, () -> {
            Invoice before = loadInvoice(ctx, invoiceId, true);
            if (position < 0 || position >= before.lines().size()) throw new RevenueException(Kind.NOT_FOUND, "invoice line not found");
            Line line = before.lines().get(position);
            if (!line.unpriced()) {
                var done = repo.linePricedAt(ctx.tenantId(), invoiceId, position);
                if (done.isPresent() && done.get() == unitPriceXaf) return new PricedLine(before, position, true);
                if (done.isPresent()) throw new RevenueException(Kind.VERSION_CONFLICT, "the line was already priced at another price");
                throw new RevenueException(Kind.INVALID, "the line is not an unpriced charge line");
            }
            String why = money == null ? null : money.requireSupervisorForUnpricedLine(ctx, overrideReason);
            Invoice after = valid(() -> before.withLinePriced(position, unitPriceXaf));
            Instant now = now();
            if (!repo.priceLine(ctx.tenantId(), before, after, position, ctx.actorId(), now)) throw new RevenueException(Kind.VERSION_CONFLICT, "invoice changed concurrently");
            events.publish(ctx, after.facilityId(), after.id(), "invoice", "revenue_cycle.line.priced", "{\"invoiceId\":\"" + after.id() + "\",\"position\":" + position + ",\"total\":" + after.totalAmount() + "}");
            audit.record(ctx, after.facilityId(), "CREATE_INVOICE", after.id(), "Priced line " + position + " of invoice " + after.invoiceNumber() + " at " + unitPriceXaf + " XAF x" + line.quantity() + " (total " + after.totalAmount() + " XAF)");
            if (money != null && why != null) money.recordLineOverride(ctx, invoiceId, position, line.description(), unitPriceXaf, why);
            return new PricedLine(repo.findInvoice(ctx.tenantId(), invoiceId, false).orElseThrow(), position, false);
        });
    }

    private Invoice loadInvoice(TenantContext ctx, String id, boolean forUpdate) {
        Invoice i = repo.findInvoice(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "invoice not found"));
        requireFacility(ctx, i.facilityId());
        return i;
    }

    private static <T> T valid(java.util.function.Supplier<T> s) {
        try {
            return s.get();
        } catch (BillingValidationException e) {
            throw new RevenueException(Kind.INVALID, e.getMessage());
        }
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static int bounded(int l) { return Math.max(1, Math.min(l, 200)); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireFacility(TenantContext ctx, String facilityId) {
        if (!ctx.canAccessFacility(facilityId)) throw new RevenueException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new RevenueException(Kind.FORBIDDEN, "role not permitted");
    }
}
