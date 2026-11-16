package com.opeshealth.governance.api;

import com.opeshealth.governance.application.GovernanceException;
import com.opeshealth.governance.application.TerminologyCatalogService;
import com.opeshealth.governance.application.TerminologyCatalogService.*;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Module 90 (D1630-D1639; flag api.governance, default OFF => 404): code systems, concepts, prefix search, concept maps with maker-checker elements. */
@RestController
@RequestMapping("/api/v1/governance/terminology")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class TerminologyCatalogController extends GovernanceApi {
    private final TerminologyCatalogService service;

    public TerminologyCatalogController(TerminologyCatalogService service, TenantFeatureFlags flags) { super(flags); this.service = service; }

    public record SystemRequest(String name, String uri, String version) {}
    public record StatusRequest(String status) {}
    public record ConceptRequest(String code, String display) {}
    public record MapRequest(String name, String sourceSystemId, String targetSystemId) {}
    public record ElementRequest(String sourceCode, String targetCode) {}
    public record DecisionRequest(boolean approve, String note) {}
    public record Items<T>(List<T> items) {}

    @PostMapping("/code-systems") @ResponseStatus(HttpStatus.CREATED)
    public CodeSystem createSystem(@RequestBody(required = false) SystemRequest r, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        return service.createSystem(ctx, r == null ? null : r.name(), r == null ? null : r.uri(), r == null ? null : r.version(), key);
    }

    @GetMapping("/code-systems")
    public Items<CodeSystem> systems(@RequestParam(defaultValue = "50") int limit) { return new Items<>(service.systems(gate(), bounded(limit))); }

    @PostMapping("/code-systems/{id}/status")
    public CodeSystem status(@PathVariable String id, @RequestBody(required = false) StatusRequest r, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        var ctx = gate();
        return service.setSystemStatus(ctx, id, r == null ? null : r.status(), version(ifMatch));
    }

    @PostMapping("/code-systems/{id}/concepts") @ResponseStatus(HttpStatus.CREATED)
    public Concept addConcept(@PathVariable String id, @RequestBody(required = false) ConceptRequest r) {
        var ctx = gate();
        return service.addConcept(ctx, id, r == null ? null : r.code(), r == null ? null : r.display());
    }

    @GetMapping("/concepts/search")
    public Items<Concept> search(@RequestParam(required = false) String q, @RequestParam(required = false) String systemId, @RequestParam(defaultValue = "20") int limit) {
        return new Items<>(service.search(gate(), systemId, q, limit));
    }

    @PostMapping("/concept-maps") @ResponseStatus(HttpStatus.CREATED)
    public ConceptMap createMap(@RequestBody(required = false) MapRequest r, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        return service.createMap(ctx, r == null ? null : r.name(), r == null ? null : r.sourceSystemId(), r == null ? null : r.targetSystemId(), key);
    }

    @GetMapping("/concept-maps")
    public Items<ConceptMap> maps(@RequestParam(defaultValue = "50") int limit) { return new Items<>(service.maps(gate(), bounded(limit))); }

    @PostMapping("/concept-maps/{id}/elements") @ResponseStatus(HttpStatus.CREATED)
    public Element propose(@PathVariable String id, @RequestBody(required = false) ElementRequest r, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        return service.propose(ctx, id, r == null ? null : r.sourceCode(), r == null ? null : r.targetCode(), key);
    }

    @GetMapping("/concept-maps/{id}/elements")
    public Items<Element> elements(@PathVariable String id, @RequestParam(defaultValue = "100") int limit) { return new Items<>(service.elements(gate(), id, bounded(limit))); }

    @PostMapping("/concept-maps/{id}/elements/{elementId}/decision")
    public Element decide(@PathVariable String id, @PathVariable String elementId, @RequestBody(required = false) DecisionRequest r) {
        var ctx = gate();
        return service.decide(ctx, id, elementId, r != null && r.approve(), r == null ? null : r.note());
    }

    private static Long version(String ifMatch) {
        if (ifMatch == null || ifMatch.isBlank()) return null;
        try { return Long.parseLong(ifMatch.replace("\"", "").trim()); } catch (NumberFormatException e) { throw new GovernanceException(GovernanceException.Kind.INVALID, "If-Match must be the code system version"); }
    }
}
