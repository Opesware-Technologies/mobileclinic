package com.opeshealth.governance.api;

import com.opeshealth.governance.api.GovernanceDtos.*;
import com.opeshealth.governance.application.GovernanceService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Registry only: no component evaluates a rule's condition or runs its action (TypeScript did not either). */
@RestController
@RequestMapping("/api/v1/governance/workflow-rules")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class WorkflowRulesController extends GovernanceApi {
    private final GovernanceService service;

    public WorkflowRulesController(GovernanceService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public RulePage list(@RequestParam(required = false) Boolean enabled, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.rules(gate(), enabled, cursor, bounded(limit));
        return new RulePage(page.items().stream().map(GovernanceDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public RuleView get(@PathVariable String id) { return GovernanceDtos.view(service.getRule(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RuleView register(@RequestBody RuleRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return GovernanceDtos.view(service.registerRule(ctx, new GovernanceService.RuleInput(in.ruleCode(), in.nameEn(), in.nameFr(), in.moduleNumber(), in.triggerEvent(), in.conditionExpression(), in.actionType(), in.actionTarget(),
                in.isEnabled() == null || in.isEnabled()), key));
    }

    @PostMapping("/{id}/toggle")
    public RuleView toggle(@PathVariable String id) { return GovernanceDtos.view(service.toggleRule(gate(), id)); }
}
