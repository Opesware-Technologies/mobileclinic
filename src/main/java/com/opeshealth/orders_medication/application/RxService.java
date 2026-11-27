package com.opeshealth.orders_medication.application;

import com.opeshealth.orders_medication.application.RxRepository.Page;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.domain.DispenseSafety;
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
    /** feat/rbac-tightening (owner-approved): who dispenses against an EXISTING, pharmacist-verified order: the pharmacist and the pharmacy assistant. Verification, rejection,
     *  returns and voids stay pharmacist only; choosing a non-FEFO lot still needs the pharmacist (StockService). */
    public static final Set<String> DISPENSE_ROLES = Set.of("pharmacist", "pharmacy_assistant");
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "pharmacist", "pharmacy_assistant", "saas_admin");   // feat/rbac-tightening: + pharmacy_assistant (reads the order it dispenses)
    /** Pharmacy audit (section 6): who enters a prescription written outside the facility (POST /prescription-orders/external). Verification stays pharmacist only. */
    public static final Set<String> EXTERNAL_ENTRY_ROLES = Set.of("pharmacist", "admin");

    /** An external (paper) prescription as entered: exactly one of {@code patientId} (registered) and {@code walkInName}. */
    public record ExternalInput(String facilityId, String patientId, String walkInName, String prescriberName, String prescriberLicenceNumber, String prescriberFacility,
                                java.time.LocalDate prescriptionDate, List<LineInput> lines) {}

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
    private DispenseSafetyDeps safety;                 // C-14: null = not wired (unit tests of the lifecycle only); production wiring always sets it

    public RxService(TenantScopedTransactions tx, RxRepository repo, StockService stock, RxPorts.Consultations consultations, RxPorts.Billing billing, StockEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.stock = stock; this.consultations = consultations; this.billing = billing; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public RxService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    /**
     * C-14 settings (clinic configuration, not clinical values): which dataset severities need an override reason ("*" = every severity, the default), the minimum reason length, the undo window
     * (a zero window disables undo), and whether verification enforces overrides at all (default true).
     */
    public record DispenseSettings(Set<String> overrideSeverities, int minReasonLength, java.time.Duration voidWindow, boolean enforceOverrides) {
        public static DispenseSettings defaults() { return new DispenseSettings(Set.of("*"), 5, java.time.Duration.ofMinutes(10), true); }
    }

    /** C-14 collaborators: the medication-safety dataset check, product identifiers (barcodes, drug codes), the stock lots, the patient banner. */
    public record DispenseSafetyDeps(MedicationSafetyService safetyChecks, ProductIdentifierRepository identifiers, StockRepository lots, RxPorts.Patients patients, DispenseSettings settings) {}

    public RxService withDispenseSafety(DispenseSafetyDeps deps) { this.safety = java.util.Objects.requireNonNull(deps, "deps"); return this; }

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

    /**
     * Pharmacy audit (standalone pharmacy): a pharmacist (or admin) enters a prescription written outside the facility. It has no consultation; the prescriber is recorded as written (name,
     * optional licence, facility, date) and the patient is a registered patient or a walk-in named on the prescription. The order starts {@code ordered} and goes through the normal pharmacist
     * verification (dispense review, overrides) and dispensing. A prescription dated in the future, or more than a year old, is refused. Idempotent on the required Idempotency-Key; audited.
     */
    public void requireExternalEntry(TenantContext ctx) { requireRole(ctx, EXTERNAL_ENTRY_ROLES); }

    public Order createExternal(TenantContext ctx, ExternalInput in, String idempotencyKey) {
        requireRole(ctx, EXTERNAL_ENTRY_ROLES);
        requireKey(idempotencyKey);
        if (in == null) throw new StockException(Kind.INVALID, "a body is required");
        String facility = requireText(in.facilityId(), "facilityId", 64);
        requireFacility(ctx, facility);
        boolean registered = in.patientId() != null && !in.patientId().isBlank();
        boolean walkIn = in.walkInName() != null && !in.walkInName().isBlank();
        if (registered == walkIn) throw new StockException(Kind.INVALID, "give either patientId (a registered patient) or walkInName (a walk-in), not both");
        if (registered && in.patientId().startsWith(Rx.WALK_IN_PREFIX)) throw new StockException(Kind.NOT_FOUND, "patient not found");
        String prescriber = requireText(in.prescriberName(), "prescriberName", 200);
        String licence = in.prescriberLicenceNumber() == null || in.prescriberLicenceNumber().isBlank() ? null : requireText(in.prescriberLicenceNumber(), "prescriberLicenceNumber", 80);
        String prescriberFacility = in.prescriberFacility() == null || in.prescriberFacility().isBlank() ? null : requireText(in.prescriberFacility(), "prescriberFacility", 200);
        String walkInName = walkIn ? requireText(in.walkInName(), "walkInName", 200) : null;
        if (in.prescriptionDate() == null) throw new StockException(Kind.INVALID, "prescriptionDate is required");
        java.time.LocalDate today = java.time.LocalDate.ofInstant(now(), java.time.ZoneOffset.UTC);
        if (in.prescriptionDate().isAfter(today.plusDays(1))) throw new StockException(Kind.INVALID, "prescriptionDate cannot be in the future");
        if (in.prescriptionDate().isBefore(today.minusYears(1))) throw new StockException(Kind.INVALID, "the prescription is more than a year old");
        List<Line> lines = lines(in.lines());
        if (registered && safety != null && safety.patients().find(ctx, in.patientId().trim()).isEmpty()) throw new StockException(Kind.NOT_FOUND, "patient not found");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("rxexternal|" + in);
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new StockException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                Order replayed = repo.find(ctx.tenantId(), prior.get().resultId(), false).orElseThrow();
                requireFacility(ctx, replayed.facilityId());
                return replayed;
            }
            Instant now = now();
            String id = UUID.randomUUID().toString();
            Order o = new Order(id, facility, registered ? in.patientId().trim() : Rx.WALK_IN_PREFIX + id, Rx.EXTERNAL_ENCOUNTER_PREFIX + id, State.ORDERED, Rx.Origin.EXTERNAL, null, licence, null,
                    null, null, null, null, null, null, ctx.actorId(), now, now, 1, lines, new Rx.External(prescriber, prescriberFacility, in.prescriptionDate(), walkInName));
            repo.insert(ctx.tenantId(), o);
            audit.record(ctx, o.facilityId(), "GENERATE_DOCUMENT", o.id(), "External prescription " + o.id() + " entered (prescriber: " + prescriber + ", dated " + in.prescriptionDate() + ")");
            events.publish(ctx, o.facilityId(), o.id(), "rx_order", "orders_medication.rx.ordered", "{\"orderId\":\"" + o.id() + "\",\"encounterId\":\"" + o.encounterId() + "\",\"origin\":\"external\"}");
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, o.id());
            return repo.find(ctx.tenantId(), o.id(), false).orElseThrow();
        });
    }

    /** Only the prescriber amends, and only while the order is ordered or returned (rejected). The earlier version of the lines is kept. */
    public Order amend(TenantContext ctx, String id, long ifMatch, AmendInput in) {
        requireRole(ctx, PRESCRIBER_ROLES);
        return tx.execute(ctx, () -> {
            Order before = load(ctx, id, ifMatch);
            if (before.prescriberId() != null && !before.prescriberId().equals(ctx.actorId()))
                throw new StockException(Kind.FORBIDDEN, "only the prescriber can amend this prescription");   // RBAC audit: another clinician could re-sign it as theirs
            if (before.origin() == Rx.Origin.EXTERNAL) throw new StockException(Kind.CONFLICT, "an external prescription is not amended here: reject it and enter the corrected prescription");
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
    public Order verify(TenantContext ctx, String id, long ifMatch) { return verify(ctx, id, ifMatch, List.of()); }

    /**
     * C-14 pharmacist verification: the server recomputes the medication-safety alerts for this order (dataset interactions, allergy, duplicate therapy, dose rules; recorded allergies by name)
     * and refuses (OVERRIDE_REQUIRED, 422) while any alert that needs a reason has none. Each override is stored (insert-only) with the alert as shown and audited.
     */
    public Order verify(TenantContext ctx, String id, long ifMatch, List<DispenseSafety.Override> overrides) {
        requireRole(ctx, PHARMACIST_ROLES);
        RxPorts.Patients.PatientBanner patient = safety == null ? null : patientOf(ctx, id);
        return tx.execute(ctx, () -> {
            Order before = load(ctx, id, ifMatch);
            if (before.state() != State.ORDERED) throw new StockException(Kind.CONFLICT, "only an ordered prescription can be verified (it is " + before.state().db() + ")");
            // an external prescription was written by an outside prescriber: the pharmacist who transcribed it is not its prescriber and may verify it (a standalone pharmacy may have one pharmacist)
            if (ctx.actorId().equals(before.prescriberId()) || (before.origin() != Rx.Origin.EXTERNAL && ctx.actorId().equals(before.createdBy())))
                throw new StockException(Kind.FORBIDDEN, "separation of duties: the prescriber cannot verify their own prescription");   // RBAC audit: maker-checker
            Instant now = now();
            List<DispenseSafety.Override> given = overrides == null ? List.of() : overrides;
            if (safety != null) {
                Safety s = safetyOf(ctx, before, patient);
                if (!DispenseSafety.unknownOverrides(s.alerts(), given).isEmpty()) throw new StockException(Kind.INVALID, "an override names an alert that is no longer shown; reload the order");
                if (safety.settings().enforceOverrides()) {
                    List<String> missing = DispenseSafety.missingOverrides(s.alerts(), given, safety.settings().minReasonLength());
                    if (!missing.isEmpty()) throw new StockException(Kind.OVERRIDE_REQUIRED, "a reason of at least " + safety.settings().minReasonLength() + " characters is required to override alert(s) " + String.join(", ", missing));
                }
                for (DispenseSafety.Override o : given) {
                    if (o.reason() == null || o.reason().isBlank()) continue;
                    if (o.reason().trim().length() > 500) throw new StockException(Kind.INVALID, "an override reason has 500 characters at most");
                    DispenseSafety.Alert a = s.alerts().stream().filter(x -> x.key().equals(o.alertKey())).findFirst().orElseThrow();
                    repo.insertOverride(ctx.tenantId(), new RxRepository.OverrideRecord(UUID.randomUUID().toString(), id, before.version(), before.facilityId(), a.key(), a.type(), a.severity(),
                            a.message().length() > 1000 ? a.message().substring(0, 1000) : a.message(), s.datasetId(), o.reason().trim(), ctx.actorId(), now));
                    audit.record(ctx, before.facilityId(), "GENERATE_DOCUMENT", id, "Safety alert " + a.type() + " (" + a.severity() + ") overridden at verification of prescription order " + id + ": " + o.reason().trim());
                }
            }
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
        requireRole(ctx, DISPENSE_ROLES);
        requireKey(idempotencyKey);
        List<ConfirmedItem> confirmed = items == null ? null : items.stream().map(i -> i == null ? null : new ConfirmedItem(i.lineNo(), i.quantity(), null, null, null, null)).toList();
        return dispenseImpl(ctx, id, ifMatch, confirmed, idempotencyKey, "rxdispense|" + id + "|" + items, false);
    }

    /**
     * C-14 confirmed dispensing from the pharmacist's confirm sheet: per line the quantity (partial allowed), the scanned product barcode (it must name the product of the line, else WRONG_PRODUCT)
     * or the reason the scan was skipped, and optionally a lot other than the FEFO suggestion (with a reason; blocked lots are refused). Otherwise exactly {@link #dispense}.
     */
    public record ConfirmedItem(Integer lineNo, Integer quantity, String barcode, String scanSkippedReason, String lotId, String lotOverrideReason) {}

    public DispenseResult dispenseConfirmed(TenantContext ctx, String id, long ifMatch, List<ConfirmedItem> items, String idempotencyKey) {
        requireRole(ctx, DISPENSE_ROLES);
        requireKey(idempotencyKey);
        return dispenseImpl(ctx, id, ifMatch, items, idempotencyKey, "rxdispense-confirmed|" + id + "|" + items, true);
    }

    private DispenseResult dispenseImpl(TenantContext ctx, String id, long ifMatch, List<ConfirmedItem> items, String idempotencyKey, String requestText, boolean requireScan) {
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256(requestText);
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new StockException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                Order replayed = repo.find(ctx.tenantId(), id, false).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "prescription order not found"));
                requireFacility(ctx, replayed.facilityId());                                       // facility re-check on replay
                List<Rx.Dispensing> made = new ArrayList<>();
                for (ConfirmedItem i : items) repo.findDispensing(ctx.tenantId(), dispensingId(ctx, idempotencyKey, i.lineNo())).ifPresent(made::add);
                return new DispenseResult(replayed, made, 0, false, true);
            }
            Order before = load(ctx, id, ifMatch);
            if (!before.state().dispensable()) throw new StockException(Kind.CONFLICT, "dispensing needs a pharmacist-verified prescription (it is " + before.state().db() + ")");
            if (items == null || items.isEmpty() || items.size() > 50) throw new StockException(Kind.INVALID, "give 1 to 50 items to dispense");
            Set<Integer> seen = new java.util.HashSet<>();
            java.util.Map<Integer, String> scanned = new java.util.HashMap<>();
            for (ConfirmedItem i : items) {
                if (i == null || i.lineNo() == null || i.quantity() == null || i.quantity() <= 0) throw new StockException(Kind.INVALID, "every item needs a lineNo and a quantity greater than 0");
                if (!seen.add(i.lineNo())) throw new StockException(Kind.INVALID, "a line can appear once per request");
                Line l = lineOf(before, i.lineNo());
                if (i.quantity() > l.remaining()) throw new StockException(Kind.INVALID, "line " + i.lineNo() + ": only " + l.remaining() + " left to dispense");
                if (i.lotOverrideReason() != null && i.lotOverrideReason().trim().length() > 500) throw new StockException(Kind.INVALID, "reason is too long (500 characters at most)");
                if (requireScan) scanned.put(i.lineNo(), checkScan(ctx, before, l, i));
            }
            List<Rx.Dispensing> made = new ArrayList<>();
            int missing = 0;
            boolean unpriced = false;
            for (ConfirmedItem i : items) {
                Line l = lineOf(before, i.lineNo());
                String dispId = dispensingId(ctx, idempotencyKey, i.lineNo());
                var r = supply(ctx, before, l, i.quantity(), dispId, true, null, i.lotId(), i.lotOverrideReason(), scanned.get(i.lineNo()), requireScan && scanned.get(i.lineNo()) == null ? i.scanSkippedReason().trim() : null);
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
            if (before.origin() != Rx.Origin.NATIVE && before.origin() != Rx.Origin.EXTERNAL) throw new StockException(Kind.CONFLICT, "an imported historical prescription has no stock record to return");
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
        requireRole(ctx, DISPENSE_ROLES);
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

    // ---- C-14: verification review, scan, undo --------------------------------------------------------------------------------
    public static final Set<String> REVIEW_ROLES = Set.of("pharmacist", "admin", "clinician");

    public record SuggestedLot(String lotId, String batchNumber, java.time.LocalDate expiryDate, int onHand) {}
    public record ReviewLine(Line line, String itemName, String unit, SuggestedLot suggestedLot, int usableLots, Long unitPriceXaf, List<String> barcodes, List<String> drugCodes) {}
    public record ActiveMedication(String orderId, String state, String medicationName, String dosage, String frequency, Instant orderedAt) {}
    /** status: checked | not_configured (no dataset imported) | not_enabled (gate OFF) | not_wired. Alerts with overrideRequired need a reason at verification. */
    public record Safety(String status, String datasetId, Integer datasetVersion, List<DispenseSafety.Alert> alerts, List<String> notChecked, String review) {}
    public record Review(Order order, RxPorts.Patients.PatientBanner patient, List<ActiveMedication> activeMedications, Safety safety, List<ReviewLine> lines, long voidWindowMinutes,
                         List<RxRepository.OverrideRecord> overrides, List<Rx.Dispensing> voidable) {}

    /** The pharmacist's order detail page: patient banner (age, allergies), all active medications, safety alerts with severity, FEFO lot suggestion, tariff price and barcodes per line. */
    public Review review(TenantContext ctx, String id) {
        requireRole(ctx, REVIEW_ROLES);
        requireSafety();
        RxPorts.Patients.PatientBanner patient = patientOf(ctx, id);
        return tx.execute(ctx, () -> {
            Order o = repo.find(ctx.tenantId(), id, false).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "prescription order not found"));
            requireFacility(ctx, o.facilityId());
            Safety s = safetyOf(ctx, o, patient);
            java.time.LocalDate today = java.time.LocalDate.ofInstant(now(), java.time.ZoneOffset.UTC);
            List<ReviewLine> lines = new ArrayList<>();
            for (Line l : o.lines()) {
                var lot = safety.lots().findLot(ctx.tenantId(), l.medicationId(), false).orElse(null);
                if (lot == null) { lines.add(new ReviewLine(l, null, null, null, 0, null, List.of(), List.of())); continue; }
                var usable = com.opeshealth.orders_medication.domain.Fefo.order(safety.lots().itemLots(ctx.tenantId(), lot.facilityId(), lot.name(), false), today);
                var first = usable.isEmpty() ? null : usable.get(0);
                var ids = safety.identifiers().forItem(ctx.tenantId(), lot.facilityId(), lot.name());
                Long price = ctx.roles().contains("pharmacist") || ctx.roles().contains("admin") || ctx.roles().contains("clinician") ? billing.unitPrice(ctx, List.of(lot.name(), l.medicationId())).orElse(null) : null;
                lines.add(new ReviewLine(l, lot.name(), lot.unit(), first == null ? null : new SuggestedLot(first.id(), first.batchNumber(), first.expiryDate(), first.onHand()), usable.size(), price,
                        ids.stream().filter(i -> i.kind().equals("barcode")).map(ProductIdentifierRepository.Identifier::value).toList(),
                        ids.stream().filter(i -> !i.kind().equals("barcode")).map(i -> i.kind().toUpperCase() + ":" + i.value()).toList()));
            }
            Instant now = now();
            List<Rx.Dispensing> voidable = new ArrayList<>();
            for (Rx.Dispensing d : repo.dispensings(ctx.tenantId(), id, null, 200).items())
                if (d.kind() == Rx.DispensingKind.DISPENSE && DispenseSafety.voidable(d.occurredAt(), now, safety.settings().voidWindow()) && repo.findVoidOf(ctx.tenantId(), d.id()).isEmpty()) voidable.add(d);
            return new Review(o, patient, activeMedications(ctx, o), s, lines, safety.settings().voidWindow().toMinutes(), repo.overrides(ctx.tenantId(), id), voidable);
        });
    }

    /**
     * Undo of a dispensing within the configured short window (default 10 minutes; clinic configuration): in ONE transaction the stock is returned to the very lots it came from (append-only RETURN
     * movements), the invoice line is reversed, a VOID record points at the dispensing, the line projection goes back, and the order state is recomputed. Audited and outboxed. After the window,
     * or once anything was returned, the audited return is the only way back.
     */
    public DispenseResult voidDispensing(TenantContext ctx, String id, String dispensingId, long ifMatch, String reason, String idempotencyKey) {
        requireRole(ctx, PHARMACIST_ROLES);
        requireKey(idempotencyKey);
        requireSafety();
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("rxvoid|" + id + "|" + dispensingId + "|" + reason);
            String voidId = dispensingId(ctx, "void:" + idempotencyKey, 0);
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new StockException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                Order replayed = repo.find(ctx.tenantId(), id, false).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "prescription order not found"));
                requireFacility(ctx, replayed.facilityId());
                return new DispenseResult(replayed, repo.findDispensing(ctx.tenantId(), voidId).map(List::of).orElse(List.of()), 0, false, true);
            }
            String why = requireText(reason, "reason", 500);
            if (why.length() < safety.settings().minReasonLength()) throw new StockException(Kind.INVALID, "reason needs at least " + safety.settings().minReasonLength() + " characters");
            Order before = load(ctx, id, ifMatch);
            Rx.Dispensing d = repo.findDispensing(ctx.tenantId(), dispensingId).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "dispensing not found"));
            if (!d.orderId().equals(id) || d.kind() != Rx.DispensingKind.DISPENSE) throw new StockException(Kind.NOT_FOUND, "dispensing not found");
            if (repo.findVoidOf(ctx.tenantId(), d.id()).isPresent()) throw new StockException(Kind.CONFLICT, "this dispensing was already undone");
            Instant now = now();
            if (!DispenseSafety.voidable(d.occurredAt(), now, safety.settings().voidWindow()))
                throw new StockException(Kind.CONFLICT, "the undo window (" + safety.settings().voidWindow().toMinutes() + " min) has closed; record a return instead");
            Line l = lineOf(before, d.lineNo());
            if (l.returnable() < d.quantity()) throw new StockException(Kind.CONFLICT, "part of this dispensing was already returned; record a return instead");
            String ref = "rxv:" + voidId;
            var lots = safety.lots().deductions(ctx.tenantId(), d.stockRef());
            if (lots.isEmpty() && d.lotId() != null) lots = java.util.Map.of(d.lotId(), d.quantity());
            int back = 0;
            for (var e : lots.entrySet()) { stock.returnToStock(ctx, before.facilityId(), e.getKey(), e.getValue(), ref, "undo of dispensing " + d.id() + ": " + why); back += e.getValue(); }
            if (back != d.quantity()) throw new StockException(Kind.CONFLICT, "the stock movements of this dispensing do not match its quantity; record a return instead");
            if (d.billingRef() != null) billing.reverse(ctx, d.billingRef(), "rxvoid:" + voidId, "undo of dispensing " + d.id() + ": " + why);
            Rx.Dispensing v = new Rx.Dispensing(voidId, id, d.lineNo(), before.facilityId(), Rx.DispensingKind.VOID, d.quantity(), d.quantity(), d.lotId(), ref, null, why, ctx.actorId(), now);
            repo.insertDispensing(ctx.tenantId(), v, null, null, d.id());
            repo.addToLine(ctx.tenantId(), id, d.lineNo(), -d.quantity(), 0);
            Order after = refresh(ctx, id);
            save(ctx, after.with(after.stateAfterDispensing(), after.verifiedBy(), after.verifiedAt(), null, null, now), ifMatch);
            audit.record(ctx, before.facilityId(), "DISPENSE_INVENTORY", id, "Undo of dispensing " + d.id() + " (" + d.quantity() + " of line " + d.lineNo() + ") of prescription order " + id + ": stock returned"
                    + (d.billingRef() == null ? "" : " and charge reversed") + "; reason: " + why);
            events.publish(ctx, before.facilityId(), id, "rx_order", "orders_medication.rx.dispensing_voided", "{\"orderId\":\"" + id + "\",\"dispensingId\":\"" + d.id() + "\",\"quantity\":" + d.quantity() + "}");
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, id);
            return new DispenseResult(repo.find(ctx.tenantId(), id, false).orElseThrow(), List.of(v), 0, false, false);
        });
    }

    /** Quantity still to supply for one medication of a consultation across its pharmacist-verified orders; empty when no such order exists (pharmacy worklist completion). */
    public java.util.Optional<Integer> remainingForConsultation(TenantContext ctx, String encounterId, String medicationId) {
        requireRole(ctx, PHARMACIST_ROLES);
        return tx.execute(ctx, () -> {
            var page = repo.page(ctx.tenantId(), ctx.allowedFacilityIds(), null, encounterId, null, null, 200).items();
            int remaining = 0;
            boolean any = false;
            for (Order o : page) {
                if (!(o.state().dispensable() || o.state() == State.DISPENSED)) continue;
                for (Line l : o.lines()) if (l.medicationId().equals(medicationId)) { any = true; remaining += l.remaining(); }
            }
            return any ? java.util.Optional.of(remaining) : java.util.Optional.<Integer>empty();
        });
    }

    private String checkScan(TenantContext ctx, Order o, Line l, ConfirmedItem i) {
        String code = DispenseSafety.normaliseBarcode(i.barcode());
        if (code == null) {
            int min = safety == null ? 5 : safety.settings().minReasonLength();
            if (i.scanSkippedReason() == null || i.scanSkippedReason().trim().length() < min || i.scanSkippedReason().trim().length() > 500)
                throw new StockException(Kind.INVALID, "line " + l.lineNo() + ": scan the product barcode or give the reason the scan was skipped (" + min + "-500 characters)");
            return null;
        }
        requireSafety();
        var lot = safety.lots().findLot(ctx.tenantId(), l.medicationId(), false).orElseThrow(() -> new StockException(Kind.WRONG_PRODUCT, "line " + l.lineNo() + ": the prescribed product has no stock record"));
        var hit = safety.identifiers().findBarcode(ctx.tenantId(), Set.of(o.facilityId()), code);
        if (hit.isEmpty()) throw new StockException(Kind.WRONG_PRODUCT, "line " + l.lineNo() + ": this barcode is not registered for any product");
        if (!hit.get().itemName().equalsIgnoreCase(lot.name())) throw new StockException(Kind.WRONG_PRODUCT, "line " + l.lineNo() + ": the scanned product is " + hit.get().itemName() + ", not " + lot.name());
        return code;
    }

    private void requireSafety() {
        if (safety == null) throw new StockException(Kind.NOT_CONFIGURED, "dispense safety is not wired");
    }

    private List<ActiveMedication> activeMedications(TenantContext ctx, Order o) {
        List<ActiveMedication> out = new ArrayList<>();
        Instant now = now();
        for (State st : List.of(State.PHARMACIST_VERIFIED, State.PARTIALLY_DISPENSED, State.DISPENSED, State.ORDERED)) {
            for (Order other : repo.page(ctx.tenantId(), ctx.allowedFacilityIds(), o.patientId(), null, st, null, 50).items()) {
                if (other.id().equals(o.id())) continue;
                for (Line l : other.lines()) {
                    // a fully dispensed course is active while its stated duration runs; with no duration recorded it is listed (the pharmacist decides), never silently dropped
                    if (st == State.DISPENSED && l.durationDays() > 0 && other.updatedAt().plus(java.time.Duration.ofDays(l.durationDays())).isBefore(now)) continue;
                    out.add(new ActiveMedication(other.id(), other.state().db(), l.medicationName(), l.dosage(), l.frequency(), other.createdAt()));
                }
            }
        }
        return out;
    }

    private record Coded(Line line, List<com.opeshealth.orders_medication.domain.safety.SafetyDataset.Code> codes, String itemName, String genericName) {}

    private Coded coded(TenantContext ctx, Line l) {
        var lot = safety.lots().findLot(ctx.tenantId(), l.medicationId(), false).orElse(null);
        if (lot == null) return new Coded(l, List.of(), null, null);
        var codes = safety.identifiers().forItem(ctx.tenantId(), lot.facilityId(), lot.name()).stream().filter(i -> !i.kind().equals("barcode"))
                .map(i -> new com.opeshealth.orders_medication.domain.safety.SafetyDataset.Code(i.kind().equals("atc") ? "ATC" : "SNOMEDCT", i.value())).toList();
        return new Coded(l, codes, lot.name(), lot.genericName());
    }

    /** Alerts for the order: dataset findings (when a dataset is imported and the gate is on) plus recorded allergies matched by name, plus explicit "not checked" warnings. */
    /**
     * The banner is read in its OWN transaction before the order's (a refusal inside a joined transaction would mark it rollback-only). The order is read first for its patient and facility.
     */
    private RxPorts.Patients.PatientBanner patientOf(TenantContext ctx, String orderId) {
        Order o = tx.execute(ctx, () -> repo.find(ctx.tenantId(), orderId, false)).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "prescription order not found"));
        requireFacility(ctx, o.facilityId());
        try {
            return safety.patients().find(ctx, o.patientId()).orElse(null);
        } catch (StockException e) {
            if (e.kind() == Kind.FORBIDDEN) return null;          // a reviewing role without banner access still sees the order; the banner reads "not available"
            throw e;
        }
    }

    Safety safetyOf(TenantContext ctx, Order o, RxPorts.Patients.PatientBanner patient) {
        Set<String> required = safety.settings().overrideSeverities();
        List<DispenseSafety.Alert> alerts = new ArrayList<>();
        List<String> notChecked = new ArrayList<>();
        List<String> allergies = patient == null || patient.allergies() == null ? List.of() : patient.allergies();
        List<Coded> proposed = o.lines().stream().filter(l -> l.remaining() > 0 || o.state() == State.ORDERED).map(l -> coded(ctx, l)).toList();
        // 1. recorded allergy text that names the product (brand, item or generic name): shown whatever the dataset says
        for (String al : allergies) {
            String a = al == null ? "" : al.trim().toLowerCase();
            if (a.length() < 3) continue;
            for (Coded c : proposed) {
                boolean hit = c.line().medicationName().toLowerCase().contains(a) || (c.itemName() != null && c.itemName().toLowerCase().contains(a)) || (c.genericName() != null && c.genericName().toLowerCase().contains(a));
                if (hit) alerts.add(new DispenseSafety.Alert(DispenseSafety.key("allergy_name", List.of(a, c.line().medicationId())), "allergy_name", "contraindicated",
                        "Recorded allergy \"" + al.trim() + "\" matches " + c.line().medicationName() + ".", DispenseSafety.overrideRequired("contraindicated", required)));
            }
        }
        if (patient == null) notChecked.add("allergy: the patient banner could not be read");
        else if (!patient.allergiesRecorded()) notChecked.add("allergy: no allergy status is recorded for this patient (not the same as no known allergies)");
        // 2. dataset checks
        String status;
        String datasetId = null;
        Integer datasetVersion = null;
        var coded = proposed.stream().filter(c -> !c.codes().isEmpty()).toList();
        for (Coded c : proposed) if (c.codes().isEmpty()) notChecked.add("dataset: " + c.line().medicationName() + " has no drug code (ATC / SNOMED CT) registered, so it was not checked");
        try {
            List<com.opeshealth.orders_medication.domain.safety.MedicationSafetyEngine.Line> prop = new ArrayList<>();
            for (Coded c : coded) for (var code : c.codes()) prop.add(new com.opeshealth.orders_medication.domain.safety.MedicationSafetyEngine.Line(code, null, null));
            List<com.opeshealth.orders_medication.domain.safety.MedicationSafetyEngine.Line> cur = new ArrayList<>();
            for (State st : List.of(State.PHARMACIST_VERIFIED, State.PARTIALLY_DISPENSED, State.DISPENSED))
                for (Order other : repo.page(ctx.tenantId(), ctx.allowedFacilityIds(), o.patientId(), null, st, null, 50).items()) {
                    if (other.id().equals(o.id())) continue;
                    for (Line l : other.lines()) for (var code : coded(ctx, l).codes()) cur.add(new com.opeshealth.orders_medication.domain.safety.MedicationSafetyEngine.Line(code, null, null));
                }
            List<com.opeshealth.orders_medication.domain.safety.SafetyDataset.Code> allergyCodes = new ArrayList<>();
            for (String al : allergies) {
                String t = al == null ? "" : al.trim();
                if (t.matches("[A-Z]\\d{2}([A-Z]([A-Z](\\d{2})?)?)?")) allergyCodes.add(new com.opeshealth.orders_medication.domain.safety.SafetyDataset.Code("ATC", t));
                else if (t.matches("\\d{6,18}")) allergyCodes.add(new com.opeshealth.orders_medication.domain.safety.SafetyDataset.Code("SNOMEDCT", t));
                else for (var i : safety.identifiers().forItem(ctx.tenantId(), o.facilityId(), t)) if (!i.kind().equals("barcode"))
                    allergyCodes.add(new com.opeshealth.orders_medication.domain.safety.SafetyDataset.Code(i.kind().equals("atc") ? "ATC" : "SNOMEDCT", i.value()));
            }
            {
                if (prop.isEmpty()) notChecked.add("dataset: no line of this order has a drug code, nothing was compared");
                var out = safety.safetyChecks().check(ctx, new com.opeshealth.orders_medication.domain.safety.MedicationSafetyEngine.Request(prop, cur, allergyCodes, null, null));
                status = "checked";
                datasetId = out.dataset().id();
                datasetVersion = out.dataset().version();
                for (var f : out.result().findings())
                    alerts.add(new DispenseSafety.Alert(DispenseSafety.key(f.type(), f.codes()), f.type(), f.severity(), f.message(), DispenseSafety.overrideRequired(f.severity(), required)));
                notChecked.addAll(out.result().notChecked());
            }
        } catch (StockException e) {
            if (e.kind() == Kind.NOT_CONFIGURED) { status = "not_configured"; notChecked.add("dataset: no medication-safety dataset is imported for this clinic; interactions were NOT checked"); }
            else if (e.kind() == Kind.FORBIDDEN) { status = "not_permitted"; notChecked.add("dataset: this role cannot run the safety check"); }
            else throw e;
        } catch (com.opeshealth.platform.application.FeatureNotEnabledException e) {
            status = "not_enabled";
            notChecked.add("dataset: medication-safety checks are switched off for this clinic; interactions were NOT checked");
        }
        // de-duplicate alerts by key (the same finding found twice)
        java.util.Map<String, DispenseSafety.Alert> unique = new java.util.LinkedHashMap<>();
        for (DispenseSafety.Alert a : alerts) unique.putIfAbsent(a.key(), a);
        return new Safety(status, datasetId, datasetVersion, List.copyOf(unique.values()), List.copyOf(new java.util.LinkedHashSet<>(notChecked)),
                com.opeshealth.orders_medication.domain.safety.MedicationSafetyEngine.REVIEW);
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

    private Supplied supply(TenantContext ctx, Order o, Line l, int quantity, String dispId, boolean postInvoice, String externalBillingRef) {
        return supply(ctx, o, l, quantity, dispId, postInvoice, externalBillingRef, null, null, null, null);
    }

    private Supplied supply(TenantContext ctx, Order o, Line l, int quantity, String dispId, boolean postInvoice, String externalBillingRef, String chosenLotId, String lotOverrideReason,
                            String scanBarcode, String scanSkippedReason) {
        String stockRef = "rxd:" + dispId;
        var d = chosenLotId == null || chosenLotId.isBlank() ? stock.dispense(ctx, o.facilityId(), l.medicationId(), quantity, stockRef)
                : stock.dispense(ctx, o.facilityId(), l.medicationId(), quantity, stockRef, chosenLotId, lotOverrideReason);
        if (d.deducted() <= 0) return new Supplied(null, d.missing(), false, d.name(), d.unit());
        if (o.walkIn()) postInvoice = false;   // a walk-in has no patient invoice: the counter sale is invoiced to the walk-in customer (POST /revenue-cycle/invoices with customerName)
        String billingRef = postInvoice ? "rxbill:" + dispId : externalBillingRef;
        boolean unpriced = false;
        if (postInvoice) {
            var posted = billing.post(ctx, o.patientId(), List.of(d.name() == null ? l.medicationName() : d.name(), l.medicationId()), "Dispensed: " + (d.name() == null ? l.medicationName() : d.name()), d.deducted(), billingRef);
            unpriced = posted.unpriced();
        }
        Rx.Dispensing rec = new Rx.Dispensing(dispId, o.id(), l.lineNo(), o.facilityId(), Rx.DispensingKind.DISPENSE, d.deducted(), quantity, d.lotId(), stockRef, billingRef, null, ctx.actorId(), now());
        if (scanBarcode == null && scanSkippedReason == null) repo.insertDispensing(ctx.tenantId(), rec);
        else repo.insertDispensing(ctx.tenantId(), rec, scanBarcode, scanSkippedReason, null);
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
