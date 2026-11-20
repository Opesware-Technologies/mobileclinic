package com.opeshealth.diagnostics.api;

import com.opeshealth.diagnostics.application.DiagnosticsPortalService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Patient portal: the caller's own RELEASED lab and imaging results (role patient only). Flag api.diagnostics (default OFF => 404). */
@RestController
@RequestMapping("/api/v1/diagnostics/portal/patients/{patientId}")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class DiagnosticsPortalController extends DiagnosticsApi {
    private final DiagnosticsPortalService service;

    public DiagnosticsPortalController(DiagnosticsPortalService service, TenantFeatureFlags flags) { super(flags); this.service = service; }

    private TenantContext portalGate() { TenantContext ctx = gate(); service.authorize(ctx); return ctx; }

    @GetMapping("/lab-results")
    public DiagnosticsPortalService.Page<DiagnosticsPortalService.LabResult> lab(@PathVariable String patientId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return service.labResults(portalGate(), patientId, cursor, limit);
    }

    @GetMapping("/imaging-results")
    public DiagnosticsPortalService.Page<DiagnosticsPortalService.ImagingResult> imaging(@PathVariable String patientId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return service.imagingResults(portalGate(), patientId, cursor, limit);
    }

    @PostMapping("/lab-results/{id}/seen")
    public DiagnosticsPortalService.Seen labSeen(@PathVariable String patientId, @PathVariable String id) { return service.markSeen(portalGate(), patientId, "lab", id); }

    @PostMapping("/imaging-results/{id}/seen")
    public DiagnosticsPortalService.Seen imagingSeen(@PathVariable String patientId, @PathVariable String id) { return service.markSeen(portalGate(), patientId, "imaging", id); }
}
