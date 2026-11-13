package com.opeshealth.outpatient_clinical.api;

import com.opeshealth.outpatient_clinical.api.OutpatientDtos.*;
import com.opeshealth.outpatient_clinical.application.EncounterService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/outpatient-clinical/encounters")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class EncountersController extends OutpatientApi {
    private final EncounterService service;

    public EncountersController(EncounterService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RecordedView record(@RequestBody EncounterRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        var r = service.record(ctx, OutpatientDtos.encounter(in), requireKey(key));
        return new RecordedView(OutpatientDtos.view(r.encounter()), OutpatientDtos.view(r.followUp()), r.closedVisits());
    }

    @GetMapping
    public EncounterPage listForPatient(@RequestParam String patientId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.listForPatient(gate(), patientId, cursor, bounded(limit));
        return new EncounterPage(page.items().stream().map(OutpatientDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public EncounterView get(@PathVariable String id) { return OutpatientDtos.view(service.get(gate(), id)); }
}
