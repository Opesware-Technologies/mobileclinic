package com.opeshealth.orders_medication.api;

import com.opeshealth.orders_medication.application.RxService;
import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.domain.DispenseSafety;
import com.opeshealth.orders_medication.domain.Rx;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Prescription order lifecycle (W1): order -> pharmacist verification -> partial or full dispensing, return, cancel, amend. Flag api.orders_medication (default OFF => 404). Roles are checked
 * before the body: only a licensed prescriber (clinician) orders, amends and cancels; only a pharmacist verifies, rejects, dispenses and takes returns.
 */
@RestController
@RequestMapping("/api/v1/orders-medication/prescription-orders")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class RxController {
    public record LineRequest(String medicationId, String medicationName, String dosage, String frequency, Integer durationDays, Integer quantity, String instructions) {}
    public record CreateRequest(String encounterId, List<LineRequest> lines, String prescriberLicenceNumber, String signatureRef) {}
    public record AmendRequest(List<LineRequest> lines, String prescriberLicenceNumber, String signatureRef) {}
    /** Pharmacy audit: a prescription written outside the facility, entered by the pharmacist. Exactly one of patientId / walkInName; prescriptionDate is an ISO date. */
    public record ExternalRequest(String facilityId, String patientId, String walkInName, String prescriberName, String prescriberLicenceNumber, String prescriberFacility, String prescriptionDate,
                                  List<LineRequest> lines) {}
    public record ReasonRequest(String reason) {}
    public record DispenseLineRequest(Integer lineNo, Integer quantity) {}
    public record DispenseRequest(List<DispenseLineRequest> items) {}
    public record ReturnLineRequest(Integer lineNo, Integer quantity, String reason) {}
    public record ReturnRequest(List<ReturnLineRequest> items) {}

    public record LineView(int lineNo, String medicationId, String medicationName, String dosage, String frequency, int durationDays, int quantityOrdered, int quantityDispensed, int quantityReturned,
                           String instructions) {}
    public record OrderView(String id, String facilityId, String patientId, String encounterId, String state, String origin, String prescriberId, String prescriberLicenceNumber, String signatureRef,
                            String verifiedBy, Instant verifiedAt, String rejectReason, String cancelReason, String legacyRef, Instant createdAt, Instant updatedAt, long version, List<LineView> lines,
                            String source, String externalPrescriberName, String externalPrescriberFacility, java.time.LocalDate prescriptionDate, String walkInName, boolean walkIn) {}
    public record OrderPage(List<OrderView> items, String nextCursor) {}
    public record DispensingView(String id, String orderId, int lineNo, String kind, int quantity, int requested, String lotId, String billingRef, String reason, String actor, Instant occurredAt) {}
    public record DispensingPage(List<DispensingView> items, String nextCursor) {}
    public record OverrideRequest(String alertKey, String reason) {}
    public record VerifyRequest(List<OverrideRequest> overrides) {}
    public record ConfirmedLineRequest(Integer lineNo, Integer quantity, String barcode, String scanSkippedReason, String lotId, String lotOverrideReason) {}
    public record ConfirmedDispenseRequest(List<ConfirmedLineRequest> items) {}
    public record PatientView(String patientId, String fullName, Integer ageYears, String sex, String mrn, List<String> allergies, boolean allergiesRecorded, Double weightKg) {}
    public record ActiveMedicationView(String orderId, String state, String medicationName, String dosage, String frequency, Instant orderedAt) {}
    public record AlertView(String key, String type, String severity, String message, boolean overrideRequired) {}
    public record SafetyView(String status, String datasetId, Integer datasetVersion, List<AlertView> alerts, List<String> notChecked, String review) {}
    public record LotView(String lotId, String batchNumber, java.time.LocalDate expiryDate, int onHand) {}
    public record ReviewLineView(int lineNo, String itemName, String unit, int remaining, LotView suggestedLot, int usableLots, Long unitPriceXaf, List<String> barcodes, List<String> drugCodes) {}
    public record OverrideView(String alertKey, String alertType, String severity, String message, String reason, String actor, Instant occurredAt) {}
    public record ReviewView(OrderView order, PatientView patient, List<ActiveMedicationView> activeMedications, SafetyView safety, List<ReviewLineView> lines, long voidWindowMinutes,
                             List<OverrideView> overrides, List<DispensingView> voidable) {}
    public record DispenseOutcomeView(OrderView order, List<DispensingView> dispensings, int missing, boolean unpriced, boolean replay) {}

    private final RxService service;
    private final TenantFeatureFlags flags;

    public RxController(RxService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, StockController.FLAG)) throw new StockException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderView create(@RequestBody CreateRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        return view(service.create(ctx, new RxService.CreateInput(in.encounterId(), lines(in.lines()), in.prescriberLicenceNumber(), in.signatureRef()), key));
    }

    /** Pharmacy audit (standalone pharmacy): a pharmacist (or admin) enters a paper prescription written outside the facility; it starts ordered and is verified and dispensed as usual. */
    @PostMapping("/external")
    @ResponseStatus(HttpStatus.CREATED)
    public OrderView createExternal(@RequestBody(required = false) ExternalRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        service.requireExternalEntry(ctx);   // the role check runs before the body is read
        if (in == null) throw new StockException(Kind.INVALID, "a body is required");
        java.time.LocalDate date;
        try {
            date = in.prescriptionDate() == null || in.prescriptionDate().isBlank() ? null : java.time.LocalDate.parse(in.prescriptionDate());
        } catch (java.time.format.DateTimeParseException e) {
            throw new StockException(Kind.INVALID, "invalid prescriptionDate (expected YYYY-MM-DD)");
        }
        return view(service.createExternal(ctx, new RxService.ExternalInput(in.facilityId(), in.patientId(), in.walkInName(), in.prescriberName(), in.prescriberLicenceNumber(), in.prescriberFacility(),
                date, lines(in.lines())), key));
    }

    @GetMapping
    public OrderPage list(@RequestParam(required = false) String patientId, @RequestParam(required = false) String encounterId, @RequestParam(required = false) String state,
                          @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var ctx = gate();
        Rx.State s;
        try {
            s = state == null ? null : Rx.State.fromDb(state);
        } catch (IllegalArgumentException e) {
            throw new StockException(Kind.INVALID, "invalid state");
        }
        var page = service.list(ctx, patientId, encounterId, s, cursor, limit);
        return new OrderPage(page.items().stream().map(RxController::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public OrderView get(@PathVariable String id) { return view(service.get(gate(), id)); }

    @PutMapping("/{id}")
    public OrderView amend(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody AmendRequest in) {
        return view(service.amend(gate(), id, ifMatch, new RxService.AmendInput(lines(in.lines()), in.prescriberLicenceNumber(), in.signatureRef())));
    }

    /** C-14: optional body {overrides:[{alertKey, reason}]}; every alert of the dispense review that needs a reason must have one (422 OVERRIDE_REQUIRED otherwise). */
    @PostMapping("/{id}/verification")
    public OrderView verify(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) VerifyRequest in) {
        var ctx = gate();
        List<DispenseSafety.Override> overrides = in == null || in.overrides() == null ? List.of() : in.overrides().stream().map(o -> o == null ? null : new DispenseSafety.Override(o.alertKey(), o.reason())).toList();
        return view(service.verify(ctx, id, ifMatch, overrides));
    }

    /** C-14: the pharmacist's order detail page (patient banner, active medications, safety alerts, FEFO lot, price, barcodes, undoable dispensings). */
    @GetMapping("/{id}/dispense-review")
    public ReviewView review(@PathVariable String id) {
        var r = service.review(gate(), id);
        var p = r.patient();
        return new ReviewView(view(r.order()), p == null ? null : new PatientView(p.patientId(), p.fullName(), p.ageYears(), p.sex(), p.mrn(), p.allergies(), p.allergiesRecorded(), p.weightKg()),
                r.activeMedications().stream().map(a -> new ActiveMedicationView(a.orderId(), a.state(), a.medicationName(), a.dosage(), a.frequency(), a.orderedAt())).toList(),
                new SafetyView(r.safety().status(), r.safety().datasetId(), r.safety().datasetVersion(),
                        r.safety().alerts().stream().map(a -> new AlertView(a.key(), a.type(), a.severity(), a.message(), a.overrideRequired())).toList(), r.safety().notChecked(), r.safety().review()),
                r.lines().stream().map(l -> new ReviewLineView(l.line().lineNo(), l.itemName(), l.unit(), l.line().remaining(),
                        l.suggestedLot() == null ? null : new LotView(l.suggestedLot().lotId(), l.suggestedLot().batchNumber(), l.suggestedLot().expiryDate(), l.suggestedLot().onHand()),
                        l.usableLots(), l.unitPriceXaf(), l.barcodes(), l.drugCodes())).toList(),
                r.voidWindowMinutes(),
                r.overrides().stream().map(o -> new OverrideView(o.alertKey(), o.alertType(), o.severity(), o.message(), o.reason(), o.actor(), o.occurredAt())).toList(),
                r.voidable().stream().map(RxController::view).toList());
    }

    /** C-14: dispensing from the confirm sheet: per line quantity (partial allowed), scanned barcode or skip reason, optional lot choice with reason. */
    @PostMapping("/{id}/confirmed-dispensings")
    public DispenseOutcomeView dispenseConfirmed(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                                 @RequestBody ConfirmedDispenseRequest in) {
        var ctx = gate();
        List<RxService.ConfirmedItem> items = in == null || in.items() == null ? null
                : in.items().stream().map(i -> i == null ? null : new RxService.ConfirmedItem(i.lineNo(), i.quantity(), i.barcode(), i.scanSkippedReason(), i.lotId(), i.lotOverrideReason())).toList();
        return view(service.dispenseConfirmed(ctx, id, ifMatch, items, key));
    }

    /** C-14: undo of one dispensing within the configured window: stock and charge reversed atomically, audited. */
    @PostMapping("/{id}/dispensings/{dispensingId}/void")
    public DispenseOutcomeView voidDispensing(@PathVariable String id, @PathVariable String dispensingId, @RequestHeader("If-Match") long ifMatch,
                                              @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody ReasonRequest in) {
        var ctx = gate();
        return view(service.voidDispensing(ctx, id, dispensingId, ifMatch, in == null ? null : in.reason(), key));
    }

    @PostMapping("/{id}/rejection")
    public OrderView reject(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody ReasonRequest in) { return view(service.reject(gate(), id, ifMatch, in.reason())); }

    @PostMapping("/{id}/cancellation")
    public OrderView cancel(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody ReasonRequest in) { return view(service.cancel(gate(), id, ifMatch, in.reason())); }

    @PostMapping("/{id}/dispensings")
    public DispenseOutcomeView dispense(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                        @RequestBody DispenseRequest in) {
        var ctx = gate();
        List<RxService.DispenseItem> items = in.items() == null ? null : in.items().stream().map(i -> new RxService.DispenseItem(i.lineNo(), i.quantity())).toList();
        return view(service.dispense(ctx, id, ifMatch, items, key));
    }

    @PostMapping("/{id}/returns")
    public DispenseOutcomeView returns(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                       @RequestBody ReturnRequest in) {
        var ctx = gate();
        List<RxService.ReturnItem> items = in.items() == null ? null : in.items().stream().map(i -> new RxService.ReturnItem(i.lineNo(), i.quantity(), i.reason())).toList();
        return view(service.returnItems(ctx, id, ifMatch, items, key));
    }

    @GetMapping("/{id}/dispensings")
    public DispensingPage dispensings(@PathVariable String id, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.dispensings(gate(), id, cursor, limit);
        return new DispensingPage(page.items().stream().map(RxController::view).toList(), page.nextCursor());
    }

    private static List<RxService.LineInput> lines(List<LineRequest> in) {
        return in == null ? null : in.stream().map(l -> l == null ? null : new RxService.LineInput(l.medicationId(), l.medicationName(), l.dosage(), l.frequency(), l.durationDays(), l.quantity(), l.instructions())).toList();
    }

    static OrderView view(Rx.Order o) {
        return new OrderView(o.id(), o.facilityId(), o.patientId(), o.encounterId(), o.state().db(), o.origin().db(), o.prescriberId(), o.prescriberLicenceNumber(), o.signatureRef(), o.verifiedBy(), o.verifiedAt(),
                o.rejectReason(), o.cancelReason(), o.legacyRef(), o.createdAt(), o.updatedAt(), o.version(),
                o.lines().stream().map(l -> new LineView(l.lineNo(), l.medicationId(), l.medicationName(), l.dosage(), l.frequency(), l.durationDays(), l.quantityOrdered(), l.quantityDispensed(), l.quantityReturned(), l.instructions())).toList(),
                o.origin() == Rx.Origin.EXTERNAL ? "external" : "internal", o.external() == null ? null : o.external().prescriberName(), o.external() == null ? null : o.external().prescriberFacility(),
                o.external() == null ? null : o.external().prescriptionDate(), o.external() == null ? null : o.external().walkInName(), o.walkIn());
    }

    static DispensingView view(Rx.Dispensing d) {
        return new DispensingView(d.id(), d.orderId(), d.lineNo(), d.kind().db(), d.quantity(), d.requested(), d.lotId(), d.billingRef(), d.reason(), d.actor(), d.occurredAt());
    }

    private static DispenseOutcomeView view(RxService.DispenseResult r) {
        return new DispenseOutcomeView(view(r.order()), r.dispensings().stream().map(RxController::view).toList(), r.missing(), r.unpriced(), r.replay());
    }
}
