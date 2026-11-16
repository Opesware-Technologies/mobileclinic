package com.opeshealth.orders_medication.api;

import com.opeshealth.orders_medication.application.CdsRuleService;
import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.domain.Ordering.CdsRule;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Module 10 (D1342-D1345): the clinic-authored decision-support rule catalogue and the critical-value evaluation against the clinic's own bounds. Flag api.orders_medication (default OFF => 404). */
@RestController
@RequestMapping("/api/v1/orders-medication/cds-rules")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class CdsRuleController {
    public record RuleRequest(String facilityId, String kind, String name, String severity, String message, Map<String, String> params) {}
    public record RuleUpdateRequest(String name, String severity, String message, Map<String, String> params) {}
    public record RuleView(String id, String facilityId, String kind, String name, String severity, String message, Map<String, String> params, String status, int contentRev, String createdBy, String updatedBy,
                           Instant createdAt, Instant updatedAt, long version) {}
    public record RulePage(List<RuleView> items, String nextCursor) {}
    public record EvaluationRequest(String facilityId, String analyte, BigDecimal value) {}
    public record AlertView(String ruleId, String name, String severity, String message, String direction) {}
    public record EvaluationView(boolean configured, List<AlertView> alerts) {}

    private final CdsRuleService service;
    private final TenantFeatureFlags flags;

    public CdsRuleController(CdsRuleService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, StockController.FLAG)) throw new StockException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RuleView create(@RequestBody RuleRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return view(service.create(gate(), new CdsRuleService.RuleInput(in.facilityId(), in.kind(), in.name(), in.severity(), in.message(), in.params()), key));
    }

    @GetMapping
    public RulePage list(@RequestParam(required = false) String kind, @RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.list(gate(), kind, status, cursor, limit);
        return new RulePage(p.items().stream().map(CdsRuleController::view).toList(), p.nextCursor());
    }

    @GetMapping("/{id}")
    public RuleView get(@PathVariable String id) { return view(service.get(gate(), id)); }

    @PutMapping("/{id}")
    public RuleView update(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody RuleUpdateRequest in) {
        return view(service.update(gate(), id, ifMatch, new CdsRuleService.UpdateInput(in.name(), in.severity(), in.message(), in.params())));
    }

    @PostMapping("/{id}/activation")
    public RuleView activate(@PathVariable String id, @RequestHeader("If-Match") long ifMatch) { return view(service.activate(gate(), id, ifMatch)); }

    @PostMapping("/{id}/retirement")
    public RuleView retire(@PathVariable String id, @RequestHeader("If-Match") long ifMatch) { return view(service.retire(gate(), id, ifMatch)); }

    @PostMapping("/evaluations")
    public EvaluationView evaluate(@RequestBody EvaluationRequest in) {
        var e = service.evaluateCriticalValue(gate(), in.facilityId(), in.analyte(), in.value());
        return new EvaluationView(e.configured(), e.alerts().stream().map(a -> new AlertView(a.ruleId(), a.name(), a.severity(), a.message(), a.direction())).toList());
    }

    static RuleView view(CdsRule r) {
        return new RuleView(r.id(), r.facilityId(), r.kind(), r.name(), r.severity(), r.message(), r.params(), r.status(), r.contentRev(), r.createdBy(), r.updatedBy(), r.createdAt(), r.updatedAt(), r.version());
    }
}
