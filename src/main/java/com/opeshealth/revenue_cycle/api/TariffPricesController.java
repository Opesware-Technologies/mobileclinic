package com.opeshealth.revenue_cycle.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.revenue_cycle.api.TariffDtos.*;
import com.opeshealth.revenue_cycle.application.TariffLedgerService;
import com.opeshealth.revenue_cycle.domain.Tariffs.Category;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/revenue-cycle/tariff-prices")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class TariffPricesController extends RevenueApi {
    private final TariffLedgerService service;

    public TariffPricesController(TariffLedgerService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public TariffPage list(@RequestParam(required = false) String category, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.tariffs(gate(), parse(category, Category::fromDb, "category"), cursor, bounded(limit));
        return new TariffPage(page.items().stream().map(TariffDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public TariffView get(@PathVariable String id) { return TariffDtos.view(service.getTariff(gate(), id)); }

    /** Maker-checker (D1080): proposes a new tariff as a DRAFT change; nothing is priced from it until a different admin approves it. */
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public TariffChangeView create(@RequestBody TariffRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return TariffDtos.view(service.proposeTariff(ctx, new TariffLedgerService.TariffInput(parse(in.category(), Category::fromDb, "category"), in.minsanteTariffCode(), in.name(), in.standardPriceXaf(),
                in.cnpsCoPayPercentage(), in.subsidizedPriceXaf(), in.ledgerAccountCode(), in.ledgerAccountName(), in.isTaxExempt()), key));
    }

    /** Partial update proposed as a DRAFT change (omitted fields unchanged). On approval a standard-price change also writes a tariff_adjustment journal entry in the same transaction. */
    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public TariffChangeView update(@PathVariable String id, @RequestBody TariffUpdateRequest in) {
        return TariffDtos.view(service.proposeUpdate(gate(), id, new TariffLedgerService.TariffUpdate(in.version(), in.name(), in.standardPriceXaf(), in.cnpsCoPayPercentage(), in.subsidizedPriceXaf(),
                in.ledgerAccountCode(), in.ledgerAccountName(), in.isTaxExempt())));
    }

    /** Proposes retiring a tariff (a retired tariff prices no new charge); a different admin approves. */
    @PostMapping("/{id}/retire")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public TariffChangeView retire(@PathVariable String id, @RequestBody RetireRequest in) { return TariffDtos.view(service.proposeRetire(gate(), id, in.reason())); }
}
