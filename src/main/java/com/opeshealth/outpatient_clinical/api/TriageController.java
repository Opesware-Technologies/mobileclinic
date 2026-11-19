package com.opeshealth.outpatient_clinical.api;

import com.opeshealth.outpatient_clinical.api.OutpatientDtos.*;
import com.opeshealth.outpatient_clinical.application.TriageService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Triage visits, the waiting queue and stateless decision support. CLINICAL-RISK: flag default OFF until clinical sign-off. */
@RestController
@RequestMapping("/api/v1/outpatient-clinical")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class TriageController extends OutpatientApi {
    private final TriageService service;

    public TriageController(TriageService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping("/preconsults")
    @ResponseStatus(HttpStatus.CREATED)
    public TriageOutcomeView record(@RequestBody TriageRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        return OutpatientDtos.view(service.record(ctx, OutpatientDtos.triage(in), requireKey(key)));
    }

    @GetMapping("/preconsults")
    public QueuePage queue(@RequestParam(required = false) String q, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return OutpatientDtos.view(service.queue(gate(), q, cursor, bounded(limit)));
    }

    @GetMapping("/patients/{patientId}/vitals-history")
    public VitalsHistoryPage vitalsHistory(@PathVariable String patientId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.vitalsHistory(gate(), patientId, cursor, bounded(limit));
        return new VitalsHistoryPage(page.items().stream().map(p -> new VitalsHistoryPointView(p.source(), p.id(), p.facilityId(), p.patientId(), p.recordedBy(), p.recordedByRole(),
                p.recordedAt().toString(), OutpatientDtos.dto(p.vitals()), OutpatientDtos.dto(p.observations()), OutpatientDtos.view(p.news2()))).toList(), page.nextCursor());
    }

    @PostMapping("/decision-support/alerts")
    public AlertsView alerts(@RequestBody AlertRequest in) {
        var ctx = gate();
        var r = service.evaluateAlertsWithPolicy(ctx, OutpatientDtos.vitals(in.vitals()) == null ? com.opeshealth.outpatient_clinical.domain.VitalSigns.none() : OutpatientDtos.vitals(in.vitals()), in.age());
        return new AlertsView(r.alerts().stream().map(OutpatientDtos::view).toList(), r.policyVersion(), r.policyLabel());
    }
}
