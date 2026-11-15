package com.opeshealth.revenue_cycle.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.revenue_cycle.api.PricingDtos.*;
import com.opeshealth.revenue_cycle.application.PricingService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Easy pricing configuration for the clinic (D801-D809; flag api.revenue_cycle, default OFF => 404): readiness (what has no price yet), the price list as CSV out and back in
 * (dry run, then apply), a names-only starter template, and the currency / tax display settings. The role is checked before any body is read.
 */
@RestController
@RequestMapping("/api/v1/revenue-cycle/pricing")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PricingController extends RevenueApi {
    private final PricingService service;

    public PricingController(PricingService service, TenantFeatureFlags flags) { super(flags); this.service = service; }

    /** Every catalogued item, ward category and posted invoice line that has no price, with counts per category and a {@code ready} flag. */
    @GetMapping("/readiness")
    public ReadinessView readiness() { return PricingDtos.view(service.readiness(gate())); }

    /** The whole price list as CSV (header kind,code,name,tariffCode,category,standardPriceXaf,...): edit the price column and import it back. */
    @GetMapping(value = "/export", produces = "text/csv")
    public ResponseEntity<String> export() {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv;charset=UTF-8")).header("Content-Disposition", "attachment; filename=\"price-list.csv\"").body(service.exportCsv(gate()));
    }

    /** Dry run (dryRun=true) or apply the price list CSV; see PricingService.importPrices for the columns. Idempotent. */
    @PostMapping("/import")
    public PriceImportView importPrices(@RequestBody PricingCsvRequest in) {
        var ctx = gate();
        service.requireWriteRole(ctx);
        return PricingDtos.view(service.importPrices(ctx, in == null ? null : in.csv(), in != null && Boolean.TRUE.equals(in.dryRun())));
    }

    /** Loads a CSV of item names only (kind,name[,code]) into the catalogue with no price; the clinic then fills the prices. */
    @PostMapping("/starter-template")
    public StarterImportView starter(@RequestBody PricingCsvRequest in) {
        var ctx = gate();
        service.requireWriteRole(ctx);
        return PricingDtos.view(service.importStarter(ctx, in == null ? null : in.csv(), in != null && Boolean.TRUE.equals(in.dryRun())));
    }

    @GetMapping("/settings")
    public PricingSettingsView settings() { return PricingDtos.view(service.settings(gate())); }

    @PutMapping("/settings")
    public PricingSettingsView saveSettings(@RequestBody PricingSettingsRequest in) {
        var ctx = gate();
        service.requireWriteRole(ctx);
        return PricingDtos.view(service.saveSettings(ctx, new PricingService.SettingsInput(in.currencyCode(), in.currencySymbol(), in.currencyDecimals(), in.taxLabel(), in.defaultTaxRateBp())));
    }
}
