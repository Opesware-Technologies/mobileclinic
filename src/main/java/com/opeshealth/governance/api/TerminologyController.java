package com.opeshealth.governance.api;

import com.opeshealth.governance.api.GovernanceDtos.*;
import com.opeshealth.governance.application.GovernanceService;
import com.opeshealth.governance.domain.Governance.*;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/governance/terminology-concepts")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class TerminologyController extends GovernanceApi {
    private final GovernanceService service;

    public TerminologyController(GovernanceService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public ConceptPage list(@RequestParam(required = false) String domain, @RequestParam(required = false) String system, @RequestParam(required = false) String q, @RequestParam(required = false) String cursor,
                            @RequestParam(defaultValue = "50") int limit) {
        var page = service.concepts(gate(), parse(domain, Domain::fromDb, "domain"), parse(system, CodeSystem::fromDb, "system"), q, cursor, bounded(limit));
        return new ConceptPage(page.items().stream().map(GovernanceDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public ConceptView get(@PathVariable String id) { return GovernanceDtos.view(service.getConcept(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ConceptView add(@RequestBody ConceptRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        List<com.opeshealth.governance.domain.Governance.Mapping> mappings;
        try {
            mappings = in.mappings() == null ? List.of() : in.mappings().stream().map(m -> new com.opeshealth.governance.domain.Governance.Mapping(parse(m.system(), CodeSystem::fromDb, "mapping system"), m.code(), m.display(), parse(m.equivalence(), Equivalence::fromDb, "equivalence"))).toList();
        } catch (GovernanceValidationException e) {
            throw new com.opeshealth.governance.application.GovernanceException(com.opeshealth.governance.application.GovernanceException.Kind.INVALID, e.getMessage());
        }
        return GovernanceDtos.view(service.addConcept(ctx, new GovernanceService.ConceptInput(parse(in.domain(), Domain::fromDb, "domain"), in.primaryCode(), parse(in.primarySystem(), CodeSystem::fromDb, "primarySystem"), in.displayEn(),
                in.displayFr(), in.minsanteCategory(), mappings), key));
    }
}
