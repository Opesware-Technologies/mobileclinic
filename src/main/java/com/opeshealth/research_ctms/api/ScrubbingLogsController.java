package com.opeshealth.research_ctms.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.research_ctms.api.ResearchDtos.*;
import com.opeshealth.research_ctms.application.ResearchException;
import com.opeshealth.research_ctms.application.ResearchException.Kind;
import com.opeshealth.research_ctms.application.ResearchService;
import com.opeshealth.research_ctms.domain.ScrubbingLogs.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Non-sensitive export audit trail. Insert-only: entries are never updated or deleted. Holders of the existing RESEARCH_DEID_EXPORT permission may read and append. */
@RestController
@RequestMapping("/api/v1/research-ctms/scrubbing-logs")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ScrubbingLogsController extends ResearchApi {
    private final ResearchService service;

    public ScrubbingLogsController(ResearchService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public ScrubbingPage list(@RequestParam(required = false) String category, @RequestParam(required = false) String operationType, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.scrubbingLog(gate(), parse(category, Category::fromDb, "category"), parse(operationType, Operation::valueOf, "operationType"), cursor, bounded(limit));
        return new ScrubbingPage(page.items().stream().map(ResearchDtos::view).toList(), page.nextCursor());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ScrubbingView record(@RequestBody ScrubbingRequest in) {
        var ctx = gate();
        if (in.recordCount() == null || in.piiFieldsScrubbedCount() == null || in.zeroPhiAttested() == null) throw new ResearchException(Kind.INVALID, "recordCount, piiFieldsScrubbedCount and zeroPhiAttested are required");
        return ResearchDtos.view(service.recordScrubbing(ctx, new ResearchService.ScrubbingInput(parse(in.operationType(), Operation::valueOf, "operationType"), parse(in.selectedCategory(), Category::fromDb, "selectedCategory"), in.categoryLabel(),
                parse(in.outputFormat(), Format::fromDb, "outputFormat"), in.recordCount(), in.piiFieldsScrubbedCount(), in.complianceStandard(), in.rulesApplied(), parse(in.schemaValidationStatus(), Validation::valueOf, "schemaValidationStatus"),
                in.certificateDigestShort(), in.zeroPhiAttested(), instant(in.timestamp(), "timestamp"))));
    }
}
