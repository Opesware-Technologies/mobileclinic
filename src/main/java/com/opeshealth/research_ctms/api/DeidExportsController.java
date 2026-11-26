package com.opeshealth.research_ctms.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.research_ctms.api.ResearchDtos.*;
import com.opeshealth.research_ctms.application.ExportService;
import com.opeshealth.research_ctms.application.ResearchException;
import com.opeshealth.research_ctms.application.ResearchException.Kind;
import com.opeshealth.research_ctms.application.ResearchRepository.ExportJobsStatusFilter;
import java.util.LinkedHashSet;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * De-identified research export jobs. A job generates the payload ARTEFACT RECORD (counts, checksum, attestation) only: there is no download, no payload field and no release route, by design (owner decision, D139).
 * Holders of RESEARCH_DEID_EXPORT may create and read; more than one facility needs a research role and active licensing consent.
 */
@RestController
@RequestMapping("/api/v1/research-ctms/deid-exports")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class DeidExportsController extends ResearchApi {
    private final ExportService service;

    public DeidExportsController(ExportService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ExportJobView create(@RequestBody ExportJobRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        service.authorize(ctx);   // AUTHZ-2: role before the key and the body
        requireKey(key);
        if (in == null) throw new ResearchException(Kind.INVALID, "request body is required");
        var req = ExportService.request(in.pipelineId(), in.irbProtocol(), in.intendedUse(), in.kAnonymityThreshold(), in.facilityIds() == null ? null : new LinkedHashSet<>(in.facilityIds()));
        var r = service.create(ctx, req, key);
        return ResearchDtos.view(r.job(), r.artefact());
    }

    @GetMapping
    public ExportJobPage list(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.list(gate(), parse(status, s -> ExportJobsStatusFilter.valueOf(s.toUpperCase()), "status"), cursor, bounded(limit));
        return new ExportJobPage(page.items().stream().map(j -> ResearchDtos.view(j, null)).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public ExportJobView get(@PathVariable String id) {
        var r = service.get(gate(), id);
        return ResearchDtos.view(r.job(), r.artefact());
    }
}
