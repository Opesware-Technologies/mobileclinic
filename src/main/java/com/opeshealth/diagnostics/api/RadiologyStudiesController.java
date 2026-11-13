package com.opeshealth.diagnostics.api;

import com.opeshealth.diagnostics.api.DiagnosticsDtos.*;
import com.opeshealth.diagnostics.application.RadiologyService;
import com.opeshealth.diagnostics.domain.RadiologyStudy;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.http.HttpStatus;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/diagnostics/radiology-studies")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class RadiologyStudiesController extends DiagnosticsApi {
    private final RadiologyService service;

    public RadiologyStudiesController(RadiologyService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public RadiologyPage list(@RequestParam(required = false) String patientId, @RequestParam(required = false) String status, @RequestParam(required = false) String cursor,
                              @RequestParam(defaultValue = "50") int limit) {
        var page = service.list(gate(), patientId, parse(status, RadiologyStudy.Status::fromDb, "status"), cursor, bounded(limit));
        return new RadiologyPage(page.items().stream().map(DiagnosticsDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public RadiologyView get(@PathVariable String id) { return DiagnosticsDtos.view(service.get(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RadiologyView order(@RequestBody RadiologyRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return DiagnosticsDtos.view(service.order(ctx, in.patientId(), parse(in.studyType(), RadiologyStudy.Type::fromDb, "studyType"), in.bodyPart(), key));
    }

    @PostMapping("/{id}/complete")
    public RadiologyView complete(@PathVariable String id, @RequestBody RadiologyCompleteRequest in) { return DiagnosticsDtos.view(service.complete(gate(), id, in.findings(), in.interpretation())); }
}
