package com.opeshealth.diagnostics.api;

import static com.opeshealth.diagnostics.api.W3Body.*;

import com.opeshealth.diagnostics.api.DiagnosticsDtos.RadiologyView;
import com.opeshealth.diagnostics.application.RadiologyService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

/** Signed final radiology report and the study's source and signature (D1058-D1060). Gate {@code radiology_signed_reports} (default OFF => 403 FEATURE_NOT_ENABLED). */
@RestController
@RequestMapping("/api/v1/diagnostics/radiology-studies/{id}")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class RadiologyReportController extends DiagnosticsApi {
    /** completionTimeKnown=false for a legacy-import study: its completion time is UNKNOWN (null), never the order time. */
    public record ProvenanceView(String source, String legacySource, boolean completionTimeKnown, String signedBy, String signerKind, String signedAt) {}

    private final RadiologyService service;

    public RadiologyReportController(RadiologyService service, TenantFeatureFlags flags) { super(flags); this.service = service; }

    @PostMapping("/final-report")
    public RadiologyView finalReport(@PathVariable String id, @RequestBody(required = false) String raw, @RequestHeader(value = "If-Match", required = false) String ifMatch,
                                     @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        service.requireSigner(ctx);
        JsonNode b = body(raw);
        return DiagnosticsDtos.view(service.finalReport(ctx, id, text(b, "findings"), text(b, "interpretation"), W3Body.ifMatch(ifMatch), key));
    }

    @GetMapping("/provenance")
    public ProvenanceView provenance(@PathVariable String id) {
        var ctx = gate();
        var info = service.signature(ctx, id);
        var study = service.get(ctx, id);
        return new ProvenanceView(info.source(), info.legacySource(), study.completedAt() != null || study.status() != com.opeshealth.diagnostics.domain.RadiologyStudy.Status.COMPLETED,
                info.signedBy(), info.signerKind(), info.signedAt() == null ? null : info.signedAt().toString());
    }
}
