package com.opeshealth.control_plane.domain;

import com.opeshealth.control_plane.domain.ControlPlane.BillingCycle;
import com.opeshealth.control_plane.domain.ControlPlane.ControlPlaneValidationException;
import com.opeshealth.platform.domain.ApiModules;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.Duration;
import java.util.List;

/**
 * Pure SaaS pricing rules (D360-D369, W5 policy D1075). NO price, limit or discount is defined here: the allowed band, cycle discounts and trial length are database settings
 * ({@code platform.cp_pricing_settings}, owner-configurable), plan limits and modules are per-plan database rows. Whole XAF only (long arithmetic, no float).
 */
public final class Pricing {
    private Pricing() {}

    /** Fee outside the configured band (422, not a malformed request). */
    public static class PriceBandException extends ControlPlaneValidationException {
        public PriceBandException(String m) { super(m); }
    }

    /**
     * The owner-configurable settings row. A null component is UNCONFIGURED (W5 policy: never a guessed number): no band is enforced, no cycle discount is applied and no
     * trial end is computed until a platform admin sets it. {@link #unconfigured()} names what is missing so previews and readiness can show it.
     */
    public record Settings(Long minMonthlyFeeXaf, Long maxMonthlyFeeXaf, Integer quarterlyDiscountPct, Integer annualDiscountPct, Integer trialMonths) {
        public Settings {
            if (minMonthlyFeeXaf != null && minMonthlyFeeXaf < 0) throw new ControlPlaneValidationException("minMonthlyFeeXaf must not be negative (whole XAF)");
            if (maxMonthlyFeeXaf != null && minMonthlyFeeXaf != null && maxMonthlyFeeXaf < minMonthlyFeeXaf) throw new ControlPlaneValidationException("maxMonthlyFeeXaf must be at least minMonthlyFeeXaf");
            if ((maxMonthlyFeeXaf == null) != (minMonthlyFeeXaf == null)) throw new ControlPlaneValidationException("the price band needs both minMonthlyFeeXaf and maxMonthlyFeeXaf");
            if (quarterlyDiscountPct != null && (quarterlyDiscountPct < 0 || quarterlyDiscountPct > 100)) throw new ControlPlaneValidationException("quarterlyDiscountPct must be 0-100");
            if (annualDiscountPct != null && (annualDiscountPct < 0 || annualDiscountPct > 100)) throw new ControlPlaneValidationException("annualDiscountPct must be 0-100");
            if (trialMonths != null && (trialMonths < 0 || trialMonths > 24)) throw new ControlPlaneValidationException("trialMonths must be 0-24");
        }

        public Settings(long min, long max, int quarterly, int annual, int trial) {
            this(Long.valueOf(min), Long.valueOf(max), Integer.valueOf(quarterly), Integer.valueOf(annual), Integer.valueOf(trial));
        }

        public static Settings unconfigured() { return new Settings(null, null, null, null, null); }

        /** Names of the settings nobody has configured yet (empty when everything is set). */
        public List<String> missing() {
            List<String> l = new java.util.ArrayList<>();
            if (minMonthlyFeeXaf == null || maxMonthlyFeeXaf == null) l.add("priceBand");
            if (quarterlyDiscountPct == null) l.add("quarterlyDiscountPct");
            if (annualDiscountPct == null) l.add("annualDiscountPct");
            if (trialMonths == null) l.add("trialMonths");
            return List.copyOf(l);
        }

        /** Discount for a cycle; an UNCONFIGURED discount applies nothing (and is reported by {@link #missing()}). */
        public int discountPct(BillingCycle c) {
            return switch (c) { case MONTHLY -> 0; case QUARTERLY -> quarterlyDiscountPct == null ? 0 : quarterlyDiscountPct; case ANNUAL -> annualDiscountPct == null ? 0 : annualDiscountPct; };
        }
    }

    /** Rejects (never clamps) a monthly fee outside the configured band. With no band configured nothing is enforced (the band is UNCONFIGURED). */
    public static long inBand(long fee, Settings s) {
        if (s.minMonthlyFeeXaf() == null || s.maxMonthlyFeeXaf() == null) return fee;
        if (fee < s.minMonthlyFeeXaf() || fee > s.maxMonthlyFeeXaf())
            throw new PriceBandException("monthlyFeeXaf " + fee + " is outside the allowed price band " + s.minMonthlyFeeXaf() + ".." + s.maxMonthlyFeeXaf() + " XAF");
        return fee;
    }

    public static int months(BillingCycle c) {
        return switch (c) { case MONTHLY -> 1; case QUARTERLY -> 3; case ANNUAL -> 12; };
    }

    /**
     * Invoice preview for one billing period: gross = monthly fee x months; discount = floor(gross x pct / 100) (integer, so the customer never gets a fractional XAF
     * discount); amount due = gross - discount. No tax is modelled (owner decision). Whether a tenant on an active trial is invoiced is NOT decided here.
     */
    public record Invoice(String billingCycle, int periodMonths, long monthlyFeeXaf, long grossXaf, int discountPct, long discountXaf, long amountDueXaf, String currency) {}

    public static Invoice preview(long monthlyFeeXaf, BillingCycle cycle, Settings s) {
        if (monthlyFeeXaf < 0) throw new ControlPlaneValidationException("monthlyFeeXaf must not be negative (whole XAF)");
        int m = months(cycle);
        long gross = Math.multiplyExact(monthlyFeeXaf, (long) m);
        int pct = s.discountPct(cycle);
        long discount = Math.multiplyExact(gross, (long) pct) / 100L;
        return new Invoice(cycle.db(), m, monthlyFeeXaf, gross, pct, discount, gross - discount, "XAF");
    }

    /** Trial end = start + trialMonths calendar months (UTC); null when the trial length is UNCONFIGURED (no end date is invented). */
    public static Instant trialEnd(Instant start, Integer trialMonths) {
        return trialMonths == null ? null : start.atZone(ZoneOffset.UTC).plusMonths(trialMonths).toInstant();
    }

    public enum TrialState { NONE, ACTIVE, EXPIRED, CONVERTED }

    /** Trial status for tenant health. EXPIRED = status still 'trial' past the end date (no automatic suspension: owner decision). CONVERTED = had a trial, status moved on. */
    public record TrialHealth(TrialState state, Instant startedAt, Instant endsAt, Long daysRemaining, Long daysOverdue) {}

    public static TrialHealth trialHealth(String status, Instant started, Instant ends, Instant now) {
        if (ends == null) return new TrialHealth(TrialState.NONE, null, null, null, null);
        if (!"trial".equals(status)) return new TrialHealth(TrialState.CONVERTED, started, ends, null, null);
        if (now.isBefore(ends)) return new TrialHealth(TrialState.ACTIVE, started, ends, Duration.between(now, ends).toDays(), null);
        return new TrialHealth(TrialState.EXPIRED, started, ends, null, Duration.between(ends, now).toDays());
    }

    /** One plan's limits (null = unlimited) and included modules. */
    public record Entitlements(Integer maxBeds, Integer maxActiveStaffUsers, Integer maxFacilities, List<String> apiModules) {}

    public static Entitlements entitlements(Integer beds, Integer staff, Integer facilities, List<String> modules) {
        for (Integer v : new Integer[] {beds, staff, facilities}) if (v != null && v < 0) throw new ControlPlaneValidationException("limits must be whole numbers >= 0 or null (unlimited)");
        List<String> mods = modules == null ? List.of() : modules.stream().map(m -> m == null ? "" : m.trim()).distinct().sorted().toList();
        for (String m : mods) if (!ApiModules.isModule(m)) throw new ControlPlaneValidationException("unknown api module '" + m + "'; allowed: " + String.join(", ", ApiModules.ALL));
        return new Entitlements(beds, staff, facilities, mods);
    }
}
