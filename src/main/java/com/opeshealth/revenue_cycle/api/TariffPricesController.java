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

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TariffView create(@RequestBody TariffRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return TariffDtos.view(service.createTariff(ctx, new TariffLedgerService.TariffInput(parse(in.category(), Category::fromDb, "category"), in.minsanteTariffCode(), in.name(), in.standardPriceXaf(),
                in.cnpsCoPayPercentage(), in.subsidizedPriceXaf(), in.ledgerAccountCode(), in.ledgerAccountName(), in.isTaxExempt()), key));
    }

    /** Partial update (omitted fields unchanged); a standard-price change also writes a tariff_adjustment journal entry in the same transaction. */
    @PutMapping("/{id}")
    public TariffView update(@PathVariable String id, @RequestBody TariffUpdateRequest in) {
        return TariffDtos.view(service.updateTariff(gate(), id, new TariffLedgerService.TariffUpdate(in.version(), in.name(), in.standardPriceXaf(), in.cnpsCoPayPercentage(), in.subsidizedPriceXaf(),
                in.ledgerAccountCode(), in.ledgerAccountName(), in.isTaxExempt())));
    }
}
