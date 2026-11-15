package com.opeshealth.revenue_cycle.application;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Port for the read models behind the pricing-readiness check, the price export and the per-tenant pricing settings. Runs inside the service's tenant-scoped transaction (RLS scopes every query). */
public interface PricingRepository {
    /** One catalogue item with the tariff it points at (null tariff fields when none is linked or the code names no tariff). */
    record PricedItem(String kind, String code, String name, String tariffCode, boolean active, String tariffCategory, Long standardPriceXaf, Long subsidizedPriceXaf, Integer cnpsCoPayPct,
                      Boolean taxExempt, String ledgerAccountCode, String ledgerAccountName) {}
    /** A tariff no active catalogue item points at. */
    record LooseTariff(String tariffCode, String name, String category, long standardPriceXaf, long subsidizedPriceXaf, int cnpsCoPayPct, boolean taxExempt, String ledgerAccountCode, String ledgerAccountName) {}
    record Settings(String currencyCode, String currencySymbol, Integer currencyDecimals, String taxLabel, Integer defaultTaxRateBp, String updatedAt, String updatedBy, long version) {}
    record UnpricedLines(String category, long count) {}

    /** Active catalogue items (all kinds) left-joined to their tariff, ordered by kind and code. */
    List<PricedItem> catalogueWithPrices(String tenantId);
    List<LooseTariff> looseTariffs(String tenantId);
    /** Invoice lines still flagged unpriced (posted by an automatic charge for which no tariff exists), by invoice-line category. */
    List<UnpricedLines> unpricedInvoiceLines(String tenantId);
    Optional<Settings> settings(String tenantId);
    /** Insert or replace the tenant's row (full replace; null clears a field). */
    void saveSettings(String tenantId, Settings s, java.time.Instant at, String actor);
}
