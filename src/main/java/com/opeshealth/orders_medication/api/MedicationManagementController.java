package com.opeshealth.orders_medication.api;

import com.opeshealth.orders_medication.application.MedicationManagementService;
import com.opeshealth.orders_medication.application.MedicationManagementService.RefillResult;
import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.domain.Ordering.ReconLine;
import com.opeshealth.orders_medication.domain.Ordering.Reconciliation;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Module 9 (D1338-D1341): medication reconciliation and the refill / renewal worklist. Flag api.orders_medication (default OFF => 404). Roles before the body. */
@RestController
@RequestMapping("/api/v1/orders-medication")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MedicationManagementController {
    public record LineRequest(String medicationName, String dose, String frequency, String source, String decision, String note) {}
    public record ReconRequest(String facilityId, String patientId, String encounterId, String context, List<LineRequest> lines) {}
    public record ReconLinesRequest(List<LineRequest> lines) {}
    public record ReconView(String id, String facilityId, String patientId, String encounterId, String context, String state, List<ReconLine> lines, String completedBy, Instant completedAt, String createdBy,
                            Instant createdAt, Instant updatedAt, long version) {}
    public record ReconPage(List<ReconView> items, String nextCursor) {}
    public record RefillRequestBody(String facilityId, String patientId, String prescriptionOrderId, String medicationName, String kind, String note) {}
    public record ReasonRequest(String reason) {}
    public record RefillView(String id, String facilityId, String patientId, String prescriptionOrderId, String medicationName, String kind, String note, String state, String requestedBy, String decidedBy,
                             Instant decidedAt, String denyReason, Boolean expired, Instant createdAt, Instant updatedAt, long version) {}
    public record RefillPageView(List<RefillView> items, String nextCursor) {}

    private final MedicationManagementService service;
    private final TenantFeatureFlags flags;

    public MedicationManagementController(MedicationManagementService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, StockController.FLAG)) throw new StockException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    @PostMapping("/medication-reconciliations")
    @ResponseStatus(HttpStatus.CREATED)
    public ReconView createRecon(@RequestBody ReconRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return view(service.createRecon(gate(), new MedicationManagementService.ReconInput(in.facilityId(), in.patientId(), in.encounterId(), in.context(), lines(in.lines())), key));
    }

    @GetMapping("/medication-reconciliations")
    public ReconPage listRecon(@RequestParam(required = false) String patientId, @RequestParam(required = false) String state, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.listRecon(gate(), patientId, state, cursor, limit);
        return new ReconPage(p.items().stream().map(MedicationManagementController::view).toList(), p.nextCursor());
    }

    @GetMapping("/medication-reconciliations/{id}")
    public ReconView getRecon(@PathVariable String id) { return view(service.getRecon(gate(), id)); }

    @PutMapping("/medication-reconciliations/{id}")
    public ReconView updateRecon(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody ReconLinesRequest in) { return view(service.updateRecon(gate(), id, ifMatch, lines(in.lines()))); }

    @PostMapping("/medication-reconciliations/{id}/completion")
    public ReconView completeRecon(@PathVariable String id, @RequestHeader("If-Match") long ifMatch) { return view(service.completeRecon(gate(), id, ifMatch)); }

    @PostMapping("/refill-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public RefillView requestRefill(@RequestBody RefillRequestBody in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return view(service.requestRefill(gate(), new MedicationManagementService.RefillInput(in.facilityId(), in.patientId(), in.prescriptionOrderId(), in.medicationName(), in.kind(), in.note()), key));
    }

    @GetMapping("/refill-requests")
    public RefillPageView listRefill(@RequestParam(required = false) String patientId, @RequestParam(required = false) String state, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.listRefill(gate(), patientId, state, cursor, limit);
        return new RefillPageView(p.items().stream().map(MedicationManagementController::view).toList(), p.nextCursor());
    }

    @GetMapping("/refill-requests/{id}")
    public RefillView getRefill(@PathVariable String id) { return view(service.getRefill(gate(), id)); }

    @PostMapping("/refill-requests/{id}/approval")
    public RefillView approve(@PathVariable String id, @RequestHeader("If-Match") long ifMatch) { return view(service.approve(gate(), id, ifMatch)); }

    @PostMapping("/refill-requests/{id}/denial")
    public RefillView deny(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody ReasonRequest in) { return view(service.deny(gate(), id, ifMatch, in.reason())); }

    private static List<MedicationManagementService.LineInput> lines(List<LineRequest> in) {
        return in == null ? null : in.stream().map(l -> l == null ? null : new MedicationManagementService.LineInput(l.medicationName(), l.dose(), l.frequency(), l.source(), l.decision(), l.note())).toList();
    }

    static ReconView view(Reconciliation r) {
        return new ReconView(r.id(), r.facilityId(), r.patientId(), r.encounterId(), r.context(), r.state(), r.lines(), r.completedBy(), r.completedAt(), r.createdBy(), r.createdAt(), r.updatedAt(), r.version());
    }

    static RefillView view(RefillResult x) {
        var r = x.request();
        return new RefillView(r.id(), r.facilityId(), r.patientId(), r.prescriptionOrderId(), r.medicationName(), r.kind(), r.note(), r.state(), r.requestedBy(), r.decidedBy(), r.decidedAt(), r.denyReason(), x.expired(),
                r.createdAt(), r.updatedAt(), r.version());
    }
}
