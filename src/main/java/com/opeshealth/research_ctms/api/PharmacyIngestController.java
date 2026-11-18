package com.opeshealth.research_ctms.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.research_ctms.application.PharmacyIngestService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

/** Module 81: pharmacy dispensation ingest, study-salt rotation and scrubbing-log export. Role is checked before the body is used; gated by api.research_ctms and the research_data trial gate (default OFF). */
@RestController
@RequestMapping("/api/v1/research-ctms")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PharmacyIngestController extends ResearchApi {
    public record IngestRequest(JsonNode bundle, String facilityId) {}
    public record IngestResponse(int ingestedCount, int skippedDuplicatesCount, boolean deadLettered, java.util.List<String> errors) {}
    public record RotationResponse(String protocolId, int keyVersion, String rotatedAt) {}

    private final PharmacyIngestService service;

    public PharmacyIngestController(PharmacyIngestService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping("/pharmacy-dispensations/ingest")
    @ResponseStatus(HttpStatus.OK)
    public IngestResponse ingest(@RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody IngestRequest in) {
        var ctx = gate();
        var r = service.ingest(ctx, in.bundle(), in.facilityId(), requireKey(key));
        return new IngestResponse(r.ingestedCount(), r.skippedDuplicatesCount(), r.deadLettered(), r.errors());
    }

    @PostMapping("/study-salts/{protocolId}/rotation")
    public RotationResponse rotate(@RequestHeader(value = "Idempotency-Key", required = false) String key, @PathVariable String protocolId) {
        var ctx = gate();
        var r = service.rotate(ctx, protocolId, requireKey(key));
        return new RotationResponse(r.protocolId(), r.keyVersion(), r.rotatedAt().toString());
    }

    @GetMapping("/scrubbing-logs/export")
    public ResponseEntity<String> export(@RequestParam(defaultValue = "csv") String format) {
        var ctx = gate();
        boolean csv = "csv".equalsIgnoreCase(format);
        if (!csv && !"json".equalsIgnoreCase(format)) throw new com.opeshealth.research_ctms.application.ResearchException(com.opeshealth.research_ctms.application.ResearchException.Kind.INVALID, "format must be csv or json");
        return ResponseEntity.ok().contentType(csv ? MediaType.parseMediaType("text/csv;charset=utf-8") : MediaType.APPLICATION_JSON).body(service.exportScrubbing(ctx, csv));
    }
}
