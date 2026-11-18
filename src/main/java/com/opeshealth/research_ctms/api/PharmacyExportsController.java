package com.opeshealth.research_ctms.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.research_ctms.application.PharmacyExportRepository.JobRow;
import com.opeshealth.research_ctms.application.PharmacyExportService;
import com.opeshealth.research_ctms.application.PharmacyExportService.AuditReport;
import com.opeshealth.research_ctms.application.PharmacyExportService.Preview;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Pharmacy research exports over FHIR-ingested dispensations (D1651-D1655): category dataset jobs, the category privacy audit and the aggregate preview. Flag {@code api.research_ctms} (default OFF => 404); role
 * RESEARCH_DEID_EXPORT is checked before the body or any parameter is read. NO payload, download or release route exists (D139): the job shows the artefact record only.
 */
@RestController
@RequestMapping("/api/v1/research-ctms/pharmacy-exports")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PharmacyExportsController extends ResearchApi {
    public record ExportRequest(String exportCategory, String irbProtocol, String intendedUse, Integer kAnonymityThreshold, List<String> facilityIds) {}
    public record AuditRequest(String exportCategory, String outputFormat, String irbProtocol, List<String> facilityIds) {}
    public record JobView(String id, String status, String exportCategory, String irbProtocol, int studySaltKeyVersion, String intendedUse, int kAnonymityThreshold, List<String> requestedFacilityIds, List<String> includedFacilityIds,
                          List<String> excludedFacilityIds, String requestedBy, Instant requestedAt, String errorCode, String errorMessage, long recordCount, long sourceRecordCount, long removedByKAnonymity, String checksumSha256,
                          Long byteSize, boolean zeroPhiAttested, String certificateId, String scrubbingLogId) {}
    public record JobPage(List<JobView> items, String nextCursor) {}

    private final PharmacyExportService service;

    public PharmacyExportsController(PharmacyExportService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    private TenantContext secured() {
        TenantContext ctx = gate();
        PharmacyExportService.requireRole(ctx);   // role BEFORE the body or any parameter is read
        return ctx;
    }

    static JobView view(JobRow j) {
        return new JobView(j.id(), j.status(), j.category(), j.protocolId(), j.saltKeyVersion(), j.intendedUse(), j.kThreshold(), j.requestedFacilityIds(), j.includedFacilityIds(), j.excludedFacilityIds(), j.requestedBy(), j.requestedAt(),
                j.errorCode(), j.errorMessage(), j.recordCount(), j.sourceRecordCount(), j.removedByK(), j.checksum(), j.byteSize(), j.zeroPhiAttested(), j.certificateId(), j.scrubbingLogId());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public JobView create(@RequestBody ExportRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = secured();
        requireKey(key);
        if (in == null) throw new com.opeshealth.research_ctms.application.ResearchException(com.opeshealth.research_ctms.application.ResearchException.Kind.INVALID, "request body is required");
        var req = PharmacyExportService.request(in.exportCategory(), in.irbProtocol(), in.intendedUse(), in.kAnonymityThreshold(), in.facilityIds() == null ? null : new LinkedHashSet<>(in.facilityIds()));
        return view(service.create(ctx, req, key));
    }

    @GetMapping
    public JobPage list(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var ctx = secured();
        int n = bounded(limit);
        var items = service.list(ctx, cursor, n + 1);
        boolean more = items.size() > n;
        var page = more ? items.subList(0, n) : items;
        return new JobPage(page.stream().map(PharmacyExportsController::view).toList(), more ? page.get(page.size() - 1).id() : null);
    }

    @GetMapping("/{id}")
    public JobView get(@PathVariable String id) { return view(service.get(secured(), id)); }

    @PostMapping("/privacy-audit")
    public AuditReport privacyAudit(@RequestBody AuditRequest in) {
        var ctx = secured();
        if (in == null) throw new com.opeshealth.research_ctms.application.ResearchException(com.opeshealth.research_ctms.application.ResearchException.Kind.INVALID, "request body is required");
        return service.privacyAudit(ctx, in.exportCategory(), in.outputFormat(), in.facilityIds() == null ? null : new LinkedHashSet<>(in.facilityIds()), in.irbProtocol());
    }

    @GetMapping("/preview")
    public Preview preview(@RequestParam String facilityIds, @RequestParam(required = false) String drugCategory) {
        var ctx = secured();
        return service.preview(ctx, new LinkedHashSet<>(Arrays.stream(facilityIds.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList()), drugCategory);
    }
}
