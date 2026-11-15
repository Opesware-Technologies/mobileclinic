package com.opeshealth.revenue_cycle.api;

import com.opeshealth.revenue_cycle.application.PricingRepository;
import com.opeshealth.revenue_cycle.application.PricingService;
import java.util.List;

/** Wire format of the pricing configuration endpoints (OpenAPI in openapi/opes-v1.json). Whole XAF; CSV travels as a string. */
public final class PricingDtos {
    private PricingDtos() {}

    /** {@code csv}: the file content; {@code dryRun}: true = validate and count only, nothing written. */
    public record PricingCsvRequest(String csv, Boolean dryRun) {}
    public record PricingReject(int row, String reason) {}
    public record PriceImportView(boolean dryRun, int created, int updated, int unchanged, int linked, int rejected, List<PricingReject> rejects, boolean rejectsTruncated) {}
    public record StarterImportView(boolean dryRun, int created, int unchanged, int rejected, List<PricingReject> rejects, boolean rejectsTruncated, int itemsNeedingPrice) {}
    public record CategoryCountView(String category, int catalogued, int priced, int unpriced, int zeroPriced) {}
    public record GapView(String category, String code, String name, String reason) {}
    public record ReadinessView(boolean ready, int catalogued, int unpricedItems, int zeroPricedItems, long unpricedInvoiceLines, List<String> wardsWithoutBedPrice, List<CategoryCountView> categories,
                                List<GapView> gaps, boolean gapsTruncated, boolean currencyConfigured, boolean taxConfigured) {}
    public record PricingSettingsRequest(String currencyCode, String currencySymbol, Integer currencyDecimals, String taxLabel, Integer defaultTaxRateBp) {}
    public record PricingSettingsView(String currencyCode, String currencySymbol, Integer currencyDecimals, String taxLabel, Integer defaultTaxRateBp, String updatedAt, String updatedBy, long version) {}

    static List<PricingReject> rejects(List<com.opeshealth.revenue_cycle.application.CatalogueService.Reject> r) { return r.stream().map(x -> new PricingReject(x.row(), x.reason())).toList(); }

    static PriceImportView view(PricingService.PriceImportResult r) { return new PriceImportView(r.dryRun(), r.created(), r.updated(), r.unchanged(), r.linked(), r.rejected(), rejects(r.rejects()), r.rejectsTruncated()); }
    static StarterImportView view(PricingService.StarterResult r) { return new StarterImportView(r.dryRun(), r.created(), r.unchanged(), r.rejected(), rejects(r.rejects()), r.rejectsTruncated(), r.itemsNeedingPrice()); }
    static ReadinessView view(PricingService.Readiness r) {
        return new ReadinessView(r.ready(), r.catalogued(), r.unpricedItems(), r.zeroPricedItems(), r.unpricedInvoiceLines(), r.wardsWithoutBedPrice(),
                r.categories().stream().map(c -> new CategoryCountView(c.category(), c.catalogued(), c.priced(), c.unpriced(), c.zeroPriced())).toList(),
                r.gaps().stream().map(g -> new GapView(g.category(), g.code(), g.name(), g.reason())).toList(), r.gapsTruncated(), r.currencyConfigured(), r.taxConfigured());
    }
    static PricingSettingsView view(PricingRepository.Settings s) { return new PricingSettingsView(s.currencyCode(), s.currencySymbol(), s.currencyDecimals(), s.taxLabel(), s.defaultTaxRateBp(), s.updatedAt(), s.updatedBy(), s.version()); }
}
