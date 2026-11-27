package com.opeshealth.revenue_cycle.application;

import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.revenue_cycle.domain.Billing.*;
import com.opeshealth.revenue_cycle.domain.Catalogue;
import com.opeshealth.revenue_cycle.domain.Tariffs.TariffPrice;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Automatic charge capture (D371). Puts ONE line on the patient's open invoice for a service that was performed (a drug dispensed, a treatment administered, a lab or imaging
 * study done, a bed-day), priced from the CLINIC-CONFIGURED tariff: the catalogue item for the reference names a tariff code; with no catalogue item the tariff whose code or name equals
 * the reference is used. If the clinic configured nothing the line is stored at unit price 0 and flagged {@code unpriced} for the cashier. No price is ever guessed or hard-coded.
 *
 * <p>Idempotent: {@code sourceKey} (the business event, e.g. {@code event:<outbox id>} or {@code bedday:<admission>:<date>}) is a primary key; a replay returns the existing posting and adds nothing.
 * The patient's latest open (draft/unpaid/partial) invoice at the patient's facility is locked and extended; if there is none a new unpaid invoice (due on the issue date) is issued.
 * The standard price is used: no insurance/co-pay rule is applied automatically (owner decision, see CLINICAL_REVIEW_TODO).
 */
public class ChargePostingService {
    private AuditRecorder audit = AuditRecorder.NONE;
    public ChargePostingService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    public static final Set<String> POST_ROLES = Set.of("admin", "clinician", "system", "pharmacist", "pharmacy_assistant");   // feat/rbac-tightening: + pharmacy_assistant, through the dispense hand-off only
    /** Reversals/adjustments of posted charges (no route; undo of a dispensing): the roles before feat/rbac-tightening, NOT the pharmacy assistant (it never voids). */
    public static final Set<String> ADJUST_ROLES = Set.of("admin", "clinician", "system", "pharmacist");   // pharmacist (D760): only reachable through the dispense hand-off, there is no route to post a charge

    /** The kinds of service a charge can be for (public API of this module; maps 1:1 to the catalogue kinds). */
    public enum ChargeKind { MEDICATION, LAB_TEST, IMAGING, SERVICE, BED }

    public record ChargeRequest(String patientId, ChargeKind chargeKind, List<String> refs, String description, int quantity, String sourceKey) {}
    public record Posted(String invoiceId, String invoiceNumber, int position, boolean unpriced, long unitPrice, boolean duplicate) {}

    private final TenantScopedTransactions tx;
    private final RevenueRepository repo;
    private final TariffRepository tariffs;
    private final CatalogueRepository catalogue;
    private final PatientDirectory patients;
    private final RevenueEvents events;
    private final Clock clock;
    private final long invoiceStart;

    public ChargePostingService(TenantScopedTransactions tx, RevenueRepository repo, TariffRepository tariffs, CatalogueRepository catalogue, PatientDirectory patients, RevenueEvents events, Clock clock, long invoiceStart) {
        this.tx = tx; this.repo = repo; this.tariffs = tariffs; this.catalogue = catalogue; this.patients = patients; this.events = events; this.clock = clock; this.invoiceStart = invoiceStart;
    }

    public Posted post(TenantContext ctx, ChargeRequest in) {
        if (ctx.roles().stream().noneMatch(POST_ROLES::contains)) throw new RevenueException(Kind.FORBIDDEN, "role not permitted");
        if (in.sourceKey() == null || in.sourceKey().isBlank()) throw new RevenueException(Kind.INVALID, "a charge needs a source key");
        if (in.quantity() <= 0) throw new RevenueException(Kind.INVALID, "charge quantity must be positive");
        if (in.chargeKind() == null) throw new RevenueException(Kind.INVALID, "charge kind is required");
        final Catalogue.Kind kind = Catalogue.Kind.valueOf(in.chargeKind().name());
        return tx.execute(ctx, () -> {
            PatientSummary pt = patients.find(ctx, in.patientId()).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "patient not found"));
            if (!ctx.canAccessFacility(pt.facilityId())) throw new RevenueException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            var again = existing(ctx, in.sourceKey());
            if (again != null) return again;
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            Optional<TariffPrice> tariff = resolve(ctx, in, kind);
            String desc = in.description() == null || in.description().isBlank() ? kind.db() : in.description().trim();
            Line line = tariff.isPresent()
                    ? new Line(desc, in.quantity(), tariff.get().standardPriceXaf(), kind.lineCategory(), false, tariff.get().tariffCode(), in.sourceKey())
                    : new Line(desc, in.quantity(), 0, kind.lineCategory(), true, null, in.sourceKey());
            Invoice open = repo.findOpenInvoice(ctx.tenantId(), pt.id(), pt.facilityId(), true).orElse(null);
            Invoice after;
            int position;
            try {
                if (open == null) {
                    int year = now.atZone(ZoneOffset.UTC).getYear();
                    long seq = repo.nextSequence(ctx.tenantId(), pt.facilityId(), "invoice", year, invoiceStart);
                    after = Invoice.create(UUID.randomUUID().toString(), pt.facilityId(), "INV-" + year + "-" + String.format("%03d", seq), pt.id(), pt.fullName(), now, now.atZone(ZoneOffset.UTC).toLocalDate(),
                            Status.UNPAID, List.of(line), 0, 0, null, ctx.actorId());
                    repo.insertInvoice(ctx.tenantId(), after);
                    position = 0;
                } else {
                    after = open.withLine(line);
                    if (!repo.appendLine(ctx.tenantId(), open, after)) throw new RevenueException(Kind.VERSION_CONFLICT, "invoice changed concurrently");
                    position = open.lines().size();
                }
            } catch (BillingValidationException e) {
                throw new RevenueException(Kind.INVALID, e.getMessage());
            }
            if (tariff.isPresent()) {
                TariffPrice tp = tariff.get();
                repo.insertLineTariffRef(ctx.tenantId(), after.id(), position, tp.id(), tp.version(), tariffs.approvalOf(ctx.tenantId(), tp.id()), tp.standardPriceXaf(), tp.taxExempt());
            }
            repo.insertChargePosting(ctx.tenantId(), in.sourceKey(), pt.facilityId(), pt.id(), after.id(), position, kind.db(), line.unpriced(), now);
            events.publish(ctx, pt.facilityId(), after.id(), "invoice", "revenue_cycle.charge.posted",
                    "{\"invoiceId\":\"" + after.id() + "\",\"patientId\":\"" + pt.id() + "\",\"kind\":\"" + kind.db() + "\",\"unpriced\":" + line.unpriced() + ",\"total\":" + line.total() + "}");
            audit.record(ctx, pt.facilityId(), "CREATE_INVOICE", after.id(), "Charge line " + kind.db() + " x" + in.quantity() + (line.unpriced() ? " (unpriced)" : " = " + line.total() + " XAF") + " on invoice " + after.invoiceNumber());
            return new Posted(after.id(), after.invoiceNumber(), position, line.unpriced(), line.unitPrice(), false);
        });
    }

    private Posted existing(TenantContext ctx, String sourceKey) {
        if (!repo.chargePosted(ctx.tenantId(), sourceKey)) return null;
        return new Posted(null, null, -1, false, 0, true);
    }

    private Optional<TariffPrice> resolve(TenantContext ctx, ChargeRequest in, Catalogue.Kind kind) {
        List<String> refs = in.refs() == null ? List.of() : in.refs();
        for (String ref : refs) {
            var item = catalogue.findActiveByRef(ctx.tenantId(), kind, ref);
            if (item.isPresent()) {
                if (item.get().tariffCode() == null) continue;
                var t = tariffs.findTariffByCodeOrName(ctx.tenantId(), item.get().tariffCode());
                if (t.isPresent()) return t;
            }
        }
        for (String ref : refs) {
            var t = tariffs.findTariffByCodeOrName(ctx.tenantId(), ref);
            if (t.isPresent()) return t;
        }
        return Optional.empty();
    }
}
