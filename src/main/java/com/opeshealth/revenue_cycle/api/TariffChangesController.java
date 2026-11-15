package com.opeshealth.revenue_cycle.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.revenue_cycle.api.TariffDtos.*;
import com.opeshealth.revenue_cycle.application.TariffLedgerService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Maker-checker for the clinic price list (D1080-D1083). A different admin than the proposer approves or rejects; approval applies the change in the same transaction. */
@RestController
@RequestMapping("/api/v1/revenue-cycle/tariff-changes")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class TariffChangesController extends RevenueApi {
    private final TariffLedgerService service;

    public TariffChangesController(TariffLedgerService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public TariffChangePage list(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        if (status != null && !java.util.Set.of("draft", "approved", "rejected").contains(status)) throw new com.opeshealth.revenue_cycle.application.RevenueException(com.opeshealth.revenue_cycle.application.RevenueException.Kind.INVALID, "invalid status");
        var page = service.changes(gate(), status, cursor, bounded(limit));
        return new TariffChangePage(page.items().stream().map(TariffDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public TariffChangeView get(@PathVariable String id) { return TariffDtos.view(service.getChange(gate(), id)); }

    @PostMapping("/{id}/approve")
    public TariffChangeView approve(@PathVariable String id, @RequestBody(required = false) DecisionRequest in) { return TariffDtos.view(service.approve(gate(), id, in == null ? null : in.note())); }

    @PostMapping("/{id}/reject")
    public TariffChangeView reject(@PathVariable String id, @RequestBody DecisionRequest in) { return TariffDtos.view(service.reject(gate(), id, in.note())); }
}
