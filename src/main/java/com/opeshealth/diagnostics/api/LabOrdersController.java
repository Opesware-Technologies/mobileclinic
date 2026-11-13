package com.opeshealth.diagnostics.api;

import com.opeshealth.diagnostics.api.DiagnosticsDtos.*;
import com.opeshealth.diagnostics.application.LabService;
import com.opeshealth.diagnostics.domain.LabOrder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/diagnostics/lab-orders")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class LabOrdersController extends DiagnosticsApi {
    private final LabService service;

    public LabOrdersController(LabService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public LabOrderPage list(@RequestParam(required = false) String patientId, @RequestParam(required = false) String status, @RequestParam(required = false) String urgency,
                             @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.list(gate(), patientId, parse(status, LabOrder.Status::fromDb, "status"), parse(urgency, LabOrder.Urgency::fromDb, "urgency"), cursor, bounded(limit));
        return new LabOrderPage(page.items().stream().map(DiagnosticsDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public LabOrderView get(@PathVariable String id) { return DiagnosticsDtos.view(service.get(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public LabOrderView order(@RequestBody LabOrderRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        var input = new LabService.OrderInput(in.patientId(), parse(in.testCategory(), LabOrder.Category::fromDb, "testCategory"), in.testName(), parse(in.specimenType(), LabOrder.SpecimenType::fromDb, "specimenType"),
                parse(in.specimenStatus(), LabOrder.SpecimenStatus::fromDb, "specimenStatus"), parse(in.urgency(), LabOrder.Urgency::fromDb, "urgency"), in.clinicalIndication(), in.requestedBy());
        return DiagnosticsDtos.view(service.order(ctx, input, key));
    }

    @PostMapping("/{id}/specimen")
    public LabOrderView specimen(@PathVariable String id, @RequestBody SpecimenRequest in) {
        return DiagnosticsDtos.view(service.updateSpecimen(gate(), id, parse(in.specimenStatus(), LabOrder.SpecimenStatus::fromDb, "specimenStatus"), in.note()));
    }

    @PostMapping("/{id}/results")
    public LabOrderView results(@PathVariable String id, @RequestBody ResultsRequest in) {
        List<LabOrder.Result> rs = in.results() == null ? List.of() : in.results().stream()
                .map(r -> new LabOrder.Result(r.parameter(), r.value(), r.unit(), r.referenceRange(), parse(r.flag(), LabOrder.Flag::fromDb, "flag"))).toList();
        return DiagnosticsDtos.view(service.recordResults(gate(), id, rs, in.interpretation(), in.performedBy()));
    }

    @PostMapping("/{id}/cancel")
    public LabOrderView cancel(@PathVariable String id, @RequestBody CancelRequest in) { return DiagnosticsDtos.view(service.cancel(gate(), id, in.reason())); }
}
