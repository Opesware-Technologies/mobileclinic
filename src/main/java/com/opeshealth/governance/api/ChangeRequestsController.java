package com.opeshealth.governance.api;

import com.opeshealth.governance.api.GovernanceDtos.*;
import com.opeshealth.governance.application.GovernanceService;
import com.opeshealth.governance.domain.Governance.CrStatus;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/governance/change-requests")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ChangeRequestsController extends GovernanceApi {
    private final GovernanceService service;

    public ChangeRequestsController(GovernanceService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public ChangeRequestPage list(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.changes(gate(), parse(status, CrStatus::fromDb, "status"), cursor, bounded(limit));
        return new ChangeRequestPage(page.items().stream().map(GovernanceDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public ChangeRequestView get(@PathVariable String id) { return GovernanceDtos.view(service.getChange(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ChangeRequestView request(@RequestBody ChangeRequestRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return GovernanceDtos.view(service.requestChange(ctx, new GovernanceService.ChangeInput(in.title(), in.waveOrPhase(), in.modulesAffected(), Boolean.TRUE.equals(in.additiveOnlyVerified()), in.backupSnapshotId(), in.featureFlagKey(),
                in.pilotTenantId(), in.rollbackPlan(), Boolean.TRUE.equals(in.submit())), key));
    }

    /** draft -> pending_approval -> approved_deployed (approver must differ from the requester) -> rolled_back. */
    @PostMapping("/{id}/transitions")
    public ChangeRequestView transition(@PathVariable String id, @RequestBody TransitionRequest in) {
        return GovernanceDtos.view(service.transitionChange(gate(), id, parse(in.status(), CrStatus::fromDb, "status")));
    }
}
