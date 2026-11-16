package com.opeshealth.orders_medication.api;

import com.opeshealth.orders_medication.application.RxService;
import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.application.StockException.Kind;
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
    public record ReasonRequest(String reason) {}
    public record DispenseLineRequest(Integer lineNo, Integer quantity) {}
    public record DispenseRequest(List<DispenseLineRequest> items) {}
    public record ReturnLineRequest(Integer lineNo, Integer quantity, String reason) {}
    public record ReturnRequest(List<ReturnLineRequest> items) {}

    public record LineView(int lineNo, String medicationId, String medicationName, String dosage, String frequency, int durationDays, int quantityOrdered, int quantityDispensed, int quantityReturned,
                           String instructions) {}
    public record OrderView(String id, String facilityId, String patientId, String encounterId, String state, String origin, String prescriberId, String prescriberLicenceNumber, String signatureRef,
                            String verifiedBy, Instant verifiedAt, String rejectReason, String cancelReason, String legacyRef, Instant createdAt, Instant updatedAt, long version, List<LineView> lines) {}
    public record OrderPage(List<OrderView> items, String nextCursor) {}
    public record DispensingView(String id, String orderId, int lineNo, String kind, int quantity, int requested, String lotId, String billingRef, String reason, String actor, Instant occurredAt) {}
    public record DispensingPage(List<DispensingView> items, String nextCursor) {}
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

    @PostMapping("/{id}/verification")
    public OrderView verify(@PathVariable String id, @RequestHeader("If-Match") long ifMatch) { return view(service.verify(gate(), id, ifMatch)); }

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
                o.lines().stream().map(l -> new LineView(l.lineNo(), l.medicationId(), l.medicationName(), l.dosage(), l.frequency(), l.durationDays(), l.quantityOrdered(), l.quantityDispensed(), l.quantityReturned(), l.instructions())).toList());
    }

    static DispensingView view(Rx.Dispensing d) {
        return new DispensingView(d.id(), d.orderId(), d.lineNo(), d.kind().db(), d.quantity(), d.requested(), d.lotId(), d.billingRef(), d.reason(), d.actor(), d.occurredAt());
    }

    private static DispenseOutcomeView view(RxService.DispenseResult r) {
        return new DispenseOutcomeView(view(r.order()), r.dispensings().stream().map(RxController::view).toList(), r.missing(), r.unpriced(), r.replay());
    }
}
