package com.opeshealth.control_plane.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Pure control-plane rules (platform administration of tenants and subscriptions). Sources: TypeScript TenantHospital / TenantSubscriptionStatus
 * (types/index.ts) and offlineSqlEngine.getPlatformMetrics. Money is whole XAF (long). No plan price is defined here.
 */
public final class ControlPlane {
    private ControlPlane() {}

    /** New placeholder role (owner decision, docs/CLINICAL_REVIEW_TODO.md). Distinct from the tenant-scoped roles; never granted to API keys. */
    public static final String PLATFORM_ADMIN_ROLE = "platform_admin";
    public static final String FLAG = "api.platform_admin";

    public static class ControlPlaneValidationException extends RuntimeException {
        public ControlPlaneValidationException(String m) { super(m); }
    }

    /** TypeScript TenantSubscriptionStatus plus DEPROVISIONED (replaces the hard delete; final). */
    public enum SubscriptionStatus {
        ACTIVE, SUSPENDED, PENDING, TRIAL, PAST_DUE, DEPROVISIONED;
        public String db() { return name().toLowerCase(); }
        public static SubscriptionStatus fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum BillingCycle {
        MONTHLY, QUARTERLY, ANNUAL;
        public String db() { return name().toLowerCase(); }
        public static BillingCycle fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    /** TypeScript TenantHospital.category, verbatim. */
    public static final Set<String> CATEGORIES = Set.of("National Referral", "Regional Hospital", "District Hospital", "Sub-Divisional (CMA)",
            "Integrated Health Centre (CSI)", "Mobile Outreach Fleet", "Faith-Based Mission",
            "Clinic", "Pharmacy", "Laboratory", "Imaging Centre", "Diagnostic Centre");   // feat/workspaces: non-hospital categories (V60761)

    private static final Pattern ID = Pattern.compile("^[a-z0-9][a-z0-9_-]{2,62}$");
    private static final Pattern PLAN = Pattern.compile("^[a-z0-9-]{3,40}$");

    public static String tenantId(String v) {
        if (v == null || !ID.matcher(v).matches()) throw new ControlPlaneValidationException("tenantId must be 3-63 chars of a-z, 0-9, _ or -");
        return v;
    }

    public static String facilityId(String v) {
        if (v == null || !ID.matcher(v).matches()) throw new ControlPlaneValidationException("facilityId must be 3-63 chars of a-z, 0-9, _ or -");
        return v;
    }

    public static String planId(String v) {
        if (v == null || !PLAN.matcher(v).matches()) throw new ControlPlaneValidationException("invalid plan id");
        return v;
    }

    public static String required(String v, String what, int max) {
        if (v == null || v.isBlank()) throw new ControlPlaneValidationException(what + " is required");
        String t = v.trim();
        if (t.length() > max) throw new ControlPlaneValidationException(what + " is limited to " + max + " characters");
        return t;
    }

    public static String optional(String v, String what, int max) {
        if (v == null || v.isBlank()) return null;
        return required(v, what, max);
    }

    /** Whole XAF only: no negatives (TypeScript used a silent 250000 fallback for a missing or zero fee; here a missing fee is an error). */
    public static long fee(Long v, String what) {
        if (v == null) throw new ControlPlaneValidationException(what + " is required");
        if (v < 0) throw new ControlPlaneValidationException(what + " must not be negative (whole XAF)");
        return v;
    }

    public static String email(String v, String what) {
        String t = required(v, what, 200);
        if (!t.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) throw new ControlPlaneValidationException(what + " is not a valid email address");
        return t;
    }

    public static int beds(Integer v) {
        if (v == null || v < 0) throw new ControlPlaneValidationException("bedCapacity must be a whole number >= 0");
        return v;
    }

    /**
     * Impersonation policy (all values are PLACEHOLDERS awaiting an owner decision): reason of at least {@code minReasonLength} characters (database also enforces 10),
     * default {@code defaultMinutes}, never more than {@code maxMinutes}; the roles the impersonated context carries.
     */
    public record ImpersonationPolicy(int minReasonLength, int defaultMinutes, int maxMinutes, Set<String> grantedRoles) {
        public static final ImpersonationPolicy PLACEHOLDER = new ImpersonationPolicy(10, 30, 120, Set.of("admin"));

        public ImpersonationPolicy {
            if (minReasonLength < 10 || minReasonLength > 500) throw new IllegalArgumentException("minReasonLength must be 10-500");
            if (defaultMinutes < 1 || maxMinutes < defaultMinutes || maxMinutes > 480) throw new IllegalArgumentException("minutes must satisfy 1 <= default <= max <= 480");
            grantedRoles = Set.copyOf(grantedRoles);
        }

        public String reason(String v) {
            if (v == null || v.trim().length() < minReasonLength) throw new ControlPlaneValidationException("reason is required (at least " + minReasonLength + " characters)");
            String t = v.trim();
            if (t.length() > 300) throw new ControlPlaneValidationException("reason is limited to 300 characters");
            return t;
        }

        /** Requested minutes (null = default); anything outside 1..max is rejected, never silently clamped. */
        public Duration duration(Integer minutes) {
            int m = minutes == null ? defaultMinutes : minutes;
            if (m < 1 || m > maxMinutes) throw new ControlPlaneValidationException("ttlMinutes must be between 1 and " + maxMinutes);
            return Duration.ofMinutes(m);
        }
    }

    public record Session(String sessionId, String adminActor, String targetTenantId, String reason, Instant startedAt, Instant expiresAt, Instant endedAt) {
        public boolean ended() { return endedAt != null; }
        /** Usable only strictly before expiry and before being ended. */
        public boolean activeAt(Instant now) { return endedAt == null && now.isBefore(expiresAt); }
    }

    /** Subscription row used by the pure metrics port. */
    public record SubscriptionFacts(SubscriptionStatus status, int bedCapacity, long monthlyFeeXaf) {}

    /**
     * Port of TypeScript getPlatformMetrics for the stored fields: counts by status, total beds, total monthly fees. Like TypeScript the fee total sums EVERY
     * registered tenant regardless of status (owner decision: whether suspended/pending tenants belong in recurring revenue). Deprovisioned tenants are excluded
     * (TypeScript deleted them). TypeScript's staff/patient/sync-health/uptime figures were simulated or hard-coded and are not reproduced.
     */
    public record Metrics(long totalHospitals, long activeHospitals, long trialHospitals, long pastDueHospitals, long totalBeds, long totalMrrXaf) {
        public static Metrics of(List<SubscriptionFacts> rows) {
            long total = 0, active = 0, trial = 0, pastDue = 0, beds = 0, mrr = 0;
            for (SubscriptionFacts r : rows) {
                if (r.status() == SubscriptionStatus.DEPROVISIONED) continue;
                total++;
                if (r.status() == SubscriptionStatus.ACTIVE) active++;
                if (r.status() == SubscriptionStatus.TRIAL) trial++;
                if (r.status() == SubscriptionStatus.PAST_DUE) pastDue++;
                beds = Math.addExact(beds, r.bedCapacity());
                mrr = Math.addExact(mrr, r.monthlyFeeXaf());
            }
            return new Metrics(total, active, trial, pastDue, beds, mrr);
        }
    }

    /** Record kinds of the cross-tenant observatory (TypeScript getOmniscientMasterRecords: patients, encounters, prescriptions, lab orders, admissions). */
    public static final List<String> MASTER_RECORD_KINDS = List.of("patients", "encounters", "prescriptions", "lab_orders", "admissions");

    /** One cell. {@code count} is null and {@code suppressed} true when the cell is below the minimum cell size (small-cell suppression). */
    public record MasterRecordCount(String tenantId, String facilityId, String kind, Long count, boolean suppressed) {
        public MasterRecordCount(String tenantId, String facilityId, String kind, long count) { this(tenantId, facilityId, kind, count, false); }
    }

    /**
     * {@code totals} has every kind (0 when absent), in the fixed order of {@link #MASTER_RECORD_KINDS}. Totals sum the PUBLISHED cells only, so a suppressed
     * cell cannot be recovered by subtracting the visible cells from a total (no complementary disclosure); {@code suppressedCells} says how many were withheld.
     */
    public record MasterRecords(String scope, String tenantId, String facilityId, java.util.Map<String, Long> totals, List<MasterRecordCount> items,
                                int minCellSize, int suppressedCells) {
        /** No suppression (every cell of 1 or more is published). */
        public static MasterRecords of(String tenantId, String facilityId, List<MasterRecordCount> rows) { return suppressed(tenantId, facilityId, rows, 1); }

        /**
         * Small-cell suppression: a cell with 0 &lt; count &lt; {@code minCellSize} is withheld (count null). Counts come from the stored tenant and facility;
         * the TypeScript's round-robin attribution of demo rows to tenants is NOT reproduced, and demo tenants are excluded upstream (V60261).
         */
        public static MasterRecords suppressed(String tenantId, String facilityId, List<MasterRecordCount> rows, int minCellSize) {
            if (minCellSize < 1) throw new IllegalArgumentException("minimum cell size must be at least 1");
            java.util.Map<String, Long> totals = new java.util.LinkedHashMap<>();
            for (String k : MASTER_RECORD_KINDS) totals.put(k, 0L);
            List<MasterRecordCount> out = new java.util.ArrayList<>(rows.size());
            int hidden = 0;
            for (MasterRecordCount r : rows) {
                long n = r.count() == null ? 0 : r.count();
                if (r.suppressed() || (n > 0 && n < minCellSize)) {
                    hidden++;
                    out.add(new MasterRecordCount(r.tenantId(), r.facilityId(), r.kind(), null, true));
                } else {
                    totals.merge(r.kind(), n, Math::addExact);
                    out.add(new MasterRecordCount(r.tenantId(), r.facilityId(), r.kind(), n, false));
                }
            }
            String scope = tenantId == null ? "all_tenants" : facilityId == null ? "tenant" : "facility";
            return new MasterRecords(scope, tenantId, facilityId, java.util.Collections.unmodifiableMap(totals), List.copyOf(out), minCellSize, hidden);
        }
    }
}
