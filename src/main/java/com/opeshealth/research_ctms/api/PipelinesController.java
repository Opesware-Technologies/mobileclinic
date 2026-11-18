package com.opeshealth.research_ctms.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.research_ctms.api.ResearchDtos.*;
import com.opeshealth.research_ctms.application.ResearchException;
import com.opeshealth.research_ctms.application.ResearchException.Kind;
import com.opeshealth.research_ctms.application.ResearchService;
import com.opeshealth.research_ctms.domain.DeidPipelines.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** De-identification pipeline CONFIGURATION only; running a pipeline is not part of this API. The pseudonym salt is write-only and never returned. */
@RestController
@RequestMapping("/api/v1/research-ctms/pipelines")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PipelinesController extends ResearchApi {
    private final ResearchService service;

    public PipelinesController(ResearchService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    private static ResearchService.PipelineInput input(PipelineRequest in) {
        if (in.standardRules() == null) throw new ResearchException(Kind.INVALID, "standardRules is required");
        var r = in.standardRules();
        return new ResearchService.PipelineInput(in.name(), in.description(), parse(in.presetOrigin(), Origin::fromDb, "presetOrigin"), in.pseudonymSalt(), in.pseudonymPrefix(), parse(in.ageStrategy(), Age::fromDb, "ageStrategy"),
                parse(in.temporalStrategy(), Temporal::fromDb, "temporalStrategy"), parse(in.geoStrategy(), Geo::fromDb, "geoStrategy"),
                new StandardRules(r.scrubNames(), r.scrubPhones(), r.scrubEmails(), r.scrubDates(), r.scrubNationalIds(), r.scrubLocations(), r.clampOver89()),
                in.customRules() == null ? null : in.customRules().stream().map(x -> new ResearchService.RuleInput(x.id(), x.name(), x.description(), parse(x.ruleType(), RuleType::fromDb, "ruleType"), x.pattern(), x.replacement(),
                        parse(x.scope(), Scope::fromDb, "scope"), x.caseSensitive() != null && x.caseSensitive(), x.enabled() == null || x.enabled())).toList());
    }

    @GetMapping
    public PipelinePage list(@RequestParam(required = false) String presetOrigin, @RequestParam(defaultValue = "false") boolean includeRetired, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.pipelines(gate(), parse(presetOrigin, Origin::fromDb, "presetOrigin"), includeRetired, cursor, bounded(limit));
        return new PipelinePage(page.items().stream().map(ResearchDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public PipelineView get(@PathVariable String id) { return ResearchDtos.view(service.getPipeline(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PipelineView create(@RequestBody PipelineRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return ResearchDtos.view(service.savePipeline(ctx, input(in), key));
    }

    /** Role first (before the body is validated), then If-Match (the pipeline version; 428 without it, 412 on mismatch). */
    @PutMapping("/{id}")
    public PipelineView update(@PathVariable String id, @RequestBody PipelineRequest in, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        var ctx = gate();
        ResearchService.requirePipelineManager(ctx);
        Long expected = null;
        if (ifMatch != null && !ifMatch.isBlank()) {
            try { expected = Long.parseLong(ifMatch.replace("W/", "").replace("\"", "").trim()); } catch (NumberFormatException e) { throw new ResearchException(Kind.PRECONDITION_FAILED, "invalid If-Match"); }
        }
        return ResearchDtos.view(service.updatePipeline(ctx, id, input(in), expected));
    }

    /** Replaces the TypeScript hard delete; only custom pipelines can be retired. */
    @PostMapping("/{id}/retirement")
    public PipelineView retire(@PathVariable String id) { return ResearchDtos.view(service.retirePipeline(gate(), id)); }
}
