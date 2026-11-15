package com.opeshealth.control_plane.application;

import com.opeshealth.control_plane.application.ControlPlaneRepository.PlanDetail;
import com.opeshealth.control_plane.application.ControlPlaneRepository.TenantRow;
import com.opeshealth.control_plane.application.PlatformPricingRepository.ItemUseRow;
import com.opeshealth.control_plane.application.PlatformPricingRepository.PriceRow;
import com.opeshealth.control_plane.domain.PlatformPricing;
import com.opeshealth.control_plane.domain.PlatformPricing.Charges;
import com.opeshealth.control_plane.domain.PlatformPricing.Price;
import com.opeshealth.control_plane.domain.PlatformPricing.Resolved;
import com.opeshealth.control_plane.domain.PlatformPricing.Use;
import com.opeshealth.control_plane.domain.Pricing;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns what a tenant uses (plan modules, assigned items, metered usage) plus the prices the platform owner configured into invoice lines (D850-D869). Reads ONLY the price
 * catalogue and the tenant's overrides: there is no literal amount here. Must run inside a transaction bound to the verified platform actor.
 */
public class PlatformChargeEngine {
    private final ControlPlaneRepository cp;
    private final PlatformPricingRepository prices;
    private final Clock clock;

    public PlatformChargeEngine(ControlPlaneRepository cp, PlatformPricingRepository prices, Clock clock) { this.cp = cp; this.prices = prices; this.clock = clock; }

    public LocalDate today() { return LocalDate.now(clock.withZone(ZoneOffset.UTC)); }

    /** Catalogue plus the overrides and item uses of one tenant (or of every tenant when {@code tenantId} is null), loaded once. */
    public record Snapshot(List<Price> catalogue, Map<String, List<Price>> overridesByTenant, Map<String, List<ItemUseRow>> usesByTenant, Map<String, PlanDetail> plans) {
        public List<Price> overrides(String tenantId) { return overridesByTenant.getOrDefault(tenantId, List.of()); }
    }

    public Snapshot snapshot(String tenantId) {
        List<Price> cat = prices.catalogue().stream().map(PriceRow::price).toList();
        Map<String, List<Price>> ov = new HashMap<>();
        for (PriceRow r : prices.overrides(tenantId)) ov.computeIfAbsent(r.price().tenantId(), k -> new ArrayList<>()).add(r.price());
        Map<String, List<ItemUseRow>> uses = new HashMap<>();
        for (ItemUseRow u : prices.itemUses(tenantId)) uses.computeIfAbsent(u.tenantId(), k -> new ArrayList<>()).add(u);
        Map<String, PlanDetail> plans = new HashMap<>();
        for (PlanDetail p : cp.planDetails()) plans.put(p.planId(), p);
        return new Snapshot(cat, ov, uses, plans);
    }

    public Resolved lookup(Snapshot s, String tenantId, String kind, String code, LocalDate on) { return PlatformPricing.resolve(s.catalogue(), s.overrides(tenantId), kind, code, on); }

    /** Metering item code for a usage row: source and module, e.g. {@code api_calls.patient_access}. */
    public static String meteringCode(String source, String module) {
        String m = module == null ? "unattributed" : module.toLowerCase().replaceAll("[^a-z0-9_.:-]", "_");
        return source + "." + (m.isEmpty() ? "unattributed" : m);
    }

    /** Everything one tenant uses on {@code today}: its plan's modules, its assigned items (latest version per item, quantity 0 = ended) and this month's metered usage. */
    public List<Use> uses(Snapshot s, TenantRow row, LocalDate today) {
        Map<String, Use> out = new LinkedHashMap<>();
        PlanDetail plan = row.planId() == null ? null : s.plans().get(row.planId());
        if (plan != null && plan.apiModules() != null) for (String m : plan.apiModules()) out.put("module/" + m, new Use("module", m, 1, LocalDate.EPOCH));
        Map<String, ItemUseRow> latest = new HashMap<>();
        for (ItemUseRow u : s.usesByTenant().getOrDefault(row.tenantId(), List.of())) {
            if (u.effectiveFrom().isAfter(today)) continue;
            ItemUseRow cur = latest.get(u.kind() + "/" + u.code());
            if (cur == null || u.effectiveFrom().isAfter(cur.effectiveFrom())) latest.put(u.kind() + "/" + u.code(), u);
        }
        for (Map.Entry<String, ItemUseRow> e : latest.entrySet()) {
            ItemUseRow u = e.getValue();
            if (u.quantity() <= 0) out.remove(e.getKey());
            else out.put(e.getKey(), new Use(u.kind(), u.code(), u.quantity(), u.effectiveFrom()));
        }
        YearMonth ym = YearMonth.from(today);
        Instant from = ym.atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant to = ym.plusMonths(1).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        for (ControlPlaneRepository.UsageRow u : cp.usage(row.tenantId(), from, to)) {
            if (u.count() <= 0) continue;
            String code = meteringCode(u.source(), u.module());
            out.merge("api_metering/" + code, new Use("api_metering", code, u.count(), LocalDate.EPOCH), (a, b) -> new Use("api_metering", code, a.quantity() + b.quantity(), LocalDate.EPOCH));
        }
        return new ArrayList<>(out.values());
    }

    /** The monthly plan fee for the tenant: its own plan override when the owner set one and it is in force, else the subscription fee. */
    public long planFee(Snapshot s, TenantRow row, LocalDate today) {
        if (row.planId() != null) {
            var o = PlatformPricing.effective(s.overrides(row.tenantId()), "plan", row.planId(), today);
            if (o.isPresent() && o.get().active() && o.get().unit().equals("per_month") && o.get().currency().equals(PlatformPricing.INVOICE_CURRENCY)) return o.get().amount();
        }
        return row.monthlyFeeXaf();
    }

    /** Charges beyond the plan fee for one billing period of {@code invoice.periodMonths()} months starting with the current month. */
    public Charges charges(Snapshot s, TenantRow row, Pricing.Invoice invoice, Pricing.Settings settings, LocalDate today) {
        LocalDate start = today.withDayOfMonth(1);
        int months = invoice.periodMonths();
        return PlatformPricing.assemble(invoice.amountDueXaf(), settings.discountPct(com.opeshealth.control_plane.domain.ControlPlane.BillingCycle.fromDb(invoice.billingCycle())), months,
                start, start.plusMonths(months), uses(s, row, today), (k, c) -> lookup(s, row.tenantId(), k, c, today));
    }
}
