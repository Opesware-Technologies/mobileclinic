package com.opeshealth.revenue_cycle.application;

import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.migration.MigrationRuns;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.application.migration.Reconciliation.EntityRun;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.revenue_cycle.domain.Billing.Category;
import com.opeshealth.revenue_cycle.domain.Billing.Invoice;
import com.opeshealth.revenue_cycle.domain.Billing.Line;
import com.opeshealth.revenue_cycle.domain.Billing.Method;
import com.opeshealth.revenue_cycle.domain.Billing.Payment;
import com.opeshealth.revenue_cycle.domain.Billing.Status;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.opeshealth.platform.application.migration.Reconciliation.blank;
import static com.opeshealth.platform.application.migration.Reconciliation.len;
import static com.opeshealth.platform.application.migration.Reconciliation.n;
import static com.opeshealth.platform.application.migration.Reconciliation.nz;
import static com.opeshealth.platform.application.migration.Reconciliation.required;
import static com.opeshealth.platform.application.migration.Reconciliation.validId;

/**
 * Imports legacy invoices and payments ({@code state.invoices}, {@code state.payments}) into the typed billing tables. Admin only; idempotent (existing ids
 * skipped, never overwritten); validating; reconciled through {@link Reconciliation}.
 *
 * <p>Money is whole XAF: a fractional amount is REJECTED, never rounded (the figures are accounting records). The legacy engine trusted client-supplied
 * totals, so every invoice is checked, not recomputed: each line total must equal quantity x unit price, the subtotal must equal the sum of the lines, the
 * total must equal subtotal + tax - discount, and a paid invoice must owe nothing; a violation rejects the invoice with that reason. Legacy ids are kept and
 * are also the printed invoice/payment numbers (legacy ids ARE the numbers, e.g. INV-2026-081); the numbering counters are raised past the imported numbers so
 * new documents cannot collide. A payment is imported only for an imported/existing invoice. After import, each invoice's (total - balance) is compared with
 * the sum of its imported payments and any difference is reported as a warning (the legacy engine silently clamped overpayments, so history can disagree);
 * nothing is adjusted. Imported payments are not attached to a cashier shift and raise no events (the cash was handled in the legacy app).
 */
public class BillingMigrationService {
    public static final String MODULE = "revenue_cycle";
    public static final String LEGACY_ACTOR = "legacy-import";
    private static final Pattern NUMBER = Pattern.compile("^(INV|PAY)-(\\d{4})-(\\d+)$");

    public record LegacyLine(String id, String description, Double quantity, Double unitPrice, Double total, String category) {}
    public record LegacyInvoice(String id, String patientId, String patientName, String issuedAt, String dueDate, String status, List<LegacyLine> lines, Double subtotal,
                                Double tax, Double discount, Double totalAmount, Double balanceDue, String insurancePolicyId) {}
    public record LegacyPayment(String id, String invoiceId, Double amount, String method, String provider, String reference, String timestamp, String recordedBy) {}
    public record LegacyExport(List<LegacyInvoice> invoices, List<LegacyPayment> payments) {}

    private final TenantScopedTransactions tx;
    private final RevenueRepository repo;
    private final PatientDirectory patients;
    private final RevenueEvents events;
    private final MigrationRuns runs;
    private final Clock clock;

    public BillingMigrationService(TenantScopedTransactions tx, RevenueRepository repo, PatientDirectory patients, RevenueEvents events, MigrationRuns runs, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.runs = runs; this.clock = clock;
    }

    public Reconciliation.Report run(TenantContext ctx, String facilityId, LegacyExport export, boolean dryRun) {
        if (!ctx.hasRole("admin")) throw new RevenueException(Kind.FORBIDDEN, "role not permitted");
        if (facilityId == null || facilityId.isBlank()) throw new RevenueException(Kind.INVALID, "facilityId is required");
        if (!ctx.canAccessFacility(facilityId)) throw new RevenueException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        List<LegacyInvoice> invs = nz(export == null ? null : export.invoices());
        List<LegacyPayment> pays = nz(export == null ? null : export.payments());
        try {
            Reconciliation.checkSizes(invs, pays);
        } catch (IllegalArgumentException e) {
            throw new RevenueException(Kind.INVALID, e.getMessage());
        }
        return tx.execute(ctx, () -> {
            String runId = UUID.randomUUID().toString();
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            Map<String, Invoice> acceptedInvoices = new HashMap<>();
            Map<String, Long> paidByInvoice = new HashMap<>();
            Map<String, long[]> maxNumber = new HashMap<>();   // "INV|2026" -> {max}
            Map<String, PatientSummary> patientCache = new HashMap<>();

            EntityRun ie = new EntityRun("invoices", invs.size());
            Set<String> numbers = new HashSet<>();
            for (LegacyInvoice li : invs) {
                String id = li == null ? null : li.id();
                try {
                    Invoice inv = toInvoice(ctx, facilityId, li, now, patientCache);
                    Optional<Invoice> existing = acceptedInvoices.containsKey(inv.id()) ? Optional.of(acceptedInvoices.get(inv.id())) : repo.findInvoice(ctx.tenantId(), inv.id(), false);
                    if (existing.isPresent()) {
                        if (!existing.get().patientId().equals(inv.patientId())) { ie.reject(id, "id already exists for another patient"); continue; }
                        acceptedInvoices.putIfAbsent(inv.id(), existing.get());
                        ie.skip(identity(inv), identity(existing.get()));
                        continue;
                    }
                    if (!numbers.add(inv.invoiceNumber()) || repo.invoiceNumberTaken(ctx.tenantId(), facilityId, inv.invoiceNumber())) { ie.reject(id, "invoice number already used: " + inv.invoiceNumber()); continue; }
                    acceptedInvoices.put(inv.id(), inv);
                    track(maxNumber, inv.invoiceNumber());
                    if (dryRun) { ie.imported(line(inv), line(inv)); continue; }
                    repo.insertInvoice(ctx.tenantId(), inv);
                    ie.imported(line(inv), line(repo.findInvoice(ctx.tenantId(), inv.id(), false).orElseThrow()));
                } catch (RuntimeException e) {
                    ie.reject(id, e.getMessage());
                }
            }

            EntityRun pe = new EntityRun("payments", pays.size());
            Set<String> payNumbers = new HashSet<>(), refs = new HashSet<>(), acceptedPayments = new HashSet<>();
            for (LegacyPayment lp : pays) {
                String id = lp == null ? null : lp.id();
                try {
                    Payment p = toPayment(ctx, lp, acceptedInvoices, now);
                    Optional<Payment> existing = acceptedPayments.contains(p.id()) ? Optional.of(p) : repo.findPayment(ctx.tenantId(), p.id());
                    if (existing.isPresent()) {
                        acceptedPayments.add(p.id());
                        pe.skip(identity(p), identity(existing.get()));
                        continue;
                    }
                    String refKey = p.method().db() + "|" + n(p.provider()) + "|" + p.reference();
                    if (p.method() != Method.CASH && !p.reference().isBlank()
                            && (refs.contains(refKey) || repo.referenceUsed(ctx.tenantId(), p.method(), p.provider(), p.reference()))) {
                        pe.reject(id, "payment reference already recorded");
                        continue;
                    }
                    if (payNumbers.contains(p.paymentNumber()) || repo.paymentNumberTaken(ctx.tenantId(), p.facilityId(), p.paymentNumber())) {
                        pe.reject(id, "payment number already used: " + p.paymentNumber());
                        continue;
                    }
                    payNumbers.add(p.paymentNumber());
                    acceptedPayments.add(p.id());
                    if (p.method() != Method.CASH && !p.reference().isBlank()) refs.add(refKey);
                    track(maxNumber, p.paymentNumber());
                    paidByInvoice.merge(p.invoiceId(), p.amount(), Long::sum);
                    if (dryRun) { pe.imported(line(p), line(p)); continue; }
                    repo.insertPayment(ctx.tenantId(), p);
                    pe.imported(line(p), line(repo.findPayment(ctx.tenantId(), p.id()).orElseThrow()));
                } catch (RuntimeException e) {
                    pe.reject(id, e.getMessage());
                }
            }

            if (!dryRun) {
                for (var e : maxNumber.entrySet()) {
                    String[] k = e.getKey().split("\\|");
                    repo.ensureSequenceAtLeast(ctx.tenantId(), facilityId, k[0].equals("INV") ? "invoice" : "payment", Integer.parseInt(k[1]), e.getValue()[0] + 1);
                }
            }
            List<String> warnings = new ArrayList<>();
            for (Invoice inv : acceptedInvoices.values()) {
                Long paid = paidByInvoice.get(inv.id());
                if (paid == null) continue;
                long implied = inv.totalAmount() - inv.balanceDue();
                if (implied != paid) warnings.add("invoice " + inv.id() + ": the legacy balance implies " + implied + " XAF paid but the imported payments add up to " + paid + " XAF");
            }
            var all = List.of(ie.finish(), pe.finish());
            var report = new Reconciliation.Report(runId, MODULE, dryRun, facilityId, all, Reconciliation.reconciled(all), warnings.size() > 200 ? warnings.subList(0, 200) : warnings);
            runs.save(ctx.tenantId(), runId, MODULE, facilityId, ctx.actorId(), dryRun, report);
            if (!dryRun) {
                events.publish(ctx, facilityId, runId, "migration_run", "revenue_cycle.migration.completed",
                        "{\"runId\":\"" + runId + "\",\"invoices\":" + all.get(0).imported() + ",\"payments\":" + all.get(1).imported() + "}");
            }
            return report;
        });
    }

    private static void track(Map<String, long[]> max, String number) {
        Matcher m = NUMBER.matcher(number);
        if (!m.matches()) return;
        long v = Long.parseLong(m.group(3));
        long[] cell = max.computeIfAbsent(m.group(1) + "|" + m.group(2), k -> new long[] {0});
        cell[0] = Math.max(cell[0], v);
    }

    private Invoice toInvoice(TenantContext ctx, String facility, LegacyInvoice li, Instant now, Map<String, PatientSummary> cache) {
        if (li == null) throw new IllegalArgumentException("empty record");
        validId(li.id());
        if (li.id().length() > 40) throw new IllegalArgumentException("id is longer than 40 characters and cannot be the invoice number");
        PatientSummary pt = patient(ctx, facility, li.patientId(), cache);
        required(li.status(), "status"); required(li.dueDate(), "dueDate");
        String name = blank(li.patientName()) == null ? pt.fullName() : li.patientName();
        len(name, 200, "patientName"); len(li.insurancePolicyId(), 120, "insurancePolicyId");
        Status status = Status.fromDb(li.status());
        if (nz(li.lines()).isEmpty()) throw new IllegalArgumentException("an invoice needs at least one line");
        List<Line> lines = new ArrayList<>();
        long sum = 0;
        for (LegacyLine l : li.lines()) {
            if (l == null) throw new IllegalArgumentException("empty line");
            len(l.description(), 300, "line description");
            required(l.category(), "line category");
            long qty = xaf(l.quantity(), "line quantity"), unit = xaf(l.unitPrice(), "line unit price"), total = xaf(l.total(), "line total");
            if (qty > Integer.MAX_VALUE) throw new IllegalArgumentException("line quantity is too large");
            Line line = new Line(l.description(), (int) qty, unit, Category.fromDb(l.category()));
            if (line.total() != total) throw new IllegalArgumentException("line total " + total + " is not quantity x unit price (" + line.total() + ")");
            lines.add(line);
            sum = Math.addExact(sum, total);
        }
        long subtotal = xaf(li.subtotal(), "subtotal"), tax = xaf(li.tax(), "tax"), discount = xaf(li.discount(), "discount"), totalAmount = xaf(li.totalAmount(), "totalAmount"), balance = xaf(li.balanceDue(), "balanceDue");
        if (subtotal != sum) throw new IllegalArgumentException("subtotal " + subtotal + " is not the sum of the lines (" + sum + ")");
        if (totalAmount != subtotal + tax - discount) throw new IllegalArgumentException("totalAmount " + totalAmount + " is not subtotal + tax - discount (" + (subtotal + tax - discount) + ")");
        if (balance > totalAmount) throw new IllegalArgumentException("balanceDue exceeds totalAmount");
        if (status == Status.PAID && balance != 0) throw new IllegalArgumentException("a paid invoice cannot owe a balance");
        return new Invoice(li.id(), pt.facilityId(), li.id(), pt.id(), name, instant(li.issuedAt(), "issuedAt", now), date(li.dueDate(), "dueDate"), status, lines, subtotal, tax, discount, totalAmount, balance,
                blank(li.insurancePolicyId()), LEGACY_ACTOR, 1);
    }

    private Payment toPayment(TenantContext ctx, LegacyPayment lp, Map<String, Invoice> invoices, Instant now) {
        if (lp == null) throw new IllegalArgumentException("empty record");
        validId(lp.id());
        if (lp.id().length() > 40) throw new IllegalArgumentException("id is longer than 40 characters and cannot be the payment number");
        required(lp.invoiceId(), "invoiceId"); required(lp.method(), "method");
        Invoice inv = invoices.get(lp.invoiceId());
        if (inv == null) inv = repo.findInvoice(ctx.tenantId(), lp.invoiceId(), false).orElse(null);
        if (inv == null) throw new IllegalArgumentException("unknown invoice " + lp.invoiceId());
        len(lp.provider(), 60, "provider"); len(lp.reference(), 120, "reference"); len(lp.recordedBy(), 100, "recordedBy");
        String by = LEGACY_ACTOR + ":" + n(blank(lp.recordedBy()));
        return new Payment(lp.id(), inv.facilityId(), lp.id(), inv.id(), xaf(lp.amount(), "amount"), Method.fromDb(lp.method()), blank(lp.provider()), lp.reference() == null ? "" : lp.reference().trim(),
                instant(lp.timestamp(), "timestamp", now), by, null);
    }

    private PatientSummary patient(TenantContext ctx, String facility, String patientId, Map<String, PatientSummary> cache) {
        required(patientId, "patientId");
        PatientSummary s = cache.get(patientId);
        if (s == null) {
            s = patients.find(ctx, patientId).orElseThrow(() -> new IllegalArgumentException("unknown patient " + patientId));
            cache.put(patientId, s);
        }
        if (!facility.equals(s.facilityId())) throw new IllegalArgumentException("patient " + patientId + " is registered in another facility");
        return s;
    }

    private static long xaf(Double d, String field) {
        if (d == null) throw new IllegalArgumentException(field + " is required");
        if (d.isNaN() || d.isInfinite() || d != Math.rint(d)) throw new IllegalArgumentException(field + " must be a whole number of XAF (no fractions are rounded)");
        if (d < 0) throw new IllegalArgumentException(field + " cannot be negative");
        if (d > 9.0e15) throw new IllegalArgumentException(field + " is too large");
        return d.longValue();
    }

    private static Instant instant(String s, String field, Instant whenMissing) {
        if (s == null || s.isBlank()) return whenMissing;
        try {
            return s.length() == 10 ? LocalDate.parse(s).atStartOfDay().toInstant(ZoneOffset.UTC) : Instant.parse(s).truncatedTo(ChronoUnit.MICROS);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid " + field);
        }
    }

    private static LocalDate date(String s, String field) {
        try {
            return LocalDate.parse(s.substring(0, Math.min(10, s.length())));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid " + field);
        }
    }

    // ---- canonical lines ----------------------------------------------------------------------------------------------------
    static String line(Invoice i) {
        StringBuilder l = new StringBuilder();
        i.lines().forEach(x -> l.append(x.description()).append('~').append(x.quantity()).append('~').append(x.unitPrice()).append('~').append(x.category().db()).append(';'));
        return String.join("|", "INV", i.id(), i.invoiceNumber(), i.patientId(), i.patientName(), String.valueOf(i.issuedAt().toEpochMilli()), i.dueDate().toString(), i.status().db(), l.toString(),
                String.valueOf(i.subtotal()), String.valueOf(i.tax()), String.valueOf(i.discount()), String.valueOf(i.totalAmount()), String.valueOf(i.balanceDue()), n(i.insurancePolicyId()));
    }

    /** Skipped invoices compare identity only: status and balance legitimately move after the import (payments). */
    static String identity(Invoice i) { return String.join("|", "INV-ID", i.id(), i.invoiceNumber(), i.patientId(), String.valueOf(i.totalAmount())); }

    static String line(Payment p) {
        return String.join("|", "PAY", p.id(), p.paymentNumber(), p.invoiceId(), String.valueOf(p.amount()), p.method().db(), n(p.provider()), p.reference(), String.valueOf(p.paidAt().toEpochMilli()), p.recordedByActor());
    }

    static String identity(Payment p) { return String.join("|", "PAY-ID", p.id(), p.invoiceId(), String.valueOf(p.amount())); }
}
