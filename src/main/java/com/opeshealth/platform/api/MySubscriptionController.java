package com.opeshealth.platform.api;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.Array;
import java.sql.Timestamp;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * D1580: the calling tenant's own platform subscription, read only. Admin role is checked first; per-tenant flag {@code api.platform_subscription}
 * (default OFF => 404). Values are exactly what the platform admin configured; anything unset is the literal string UNCONFIGURED (numbers: null +
 * the field name in {@code unconfigured}). Billing standing is a separate endpoint and is not duplicated here.
 */
@RestController
@RequestMapping("/api/v1/platform/my-subscription")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MySubscriptionController {
    static final String FLAG = "api.platform_subscription";
    public static final String UNCONFIGURED = "UNCONFIGURED";

    public record Entitlements(Integer maxBeds, Integer maxActiveStaffUsers, Integer maxFacilities, List<String> apiModules) {}
    public record SubscriptionView(String planId, String planName, String status, String billingCycle, Long monthlyFeeXaf, String currency,
                                   String trialStartedAt, String trialEndsAt, Entitlements entitlements, List<String> unconfigured) {}

    private final JdbcTemplate jdbc;
    private final TenantFeatureFlags flags;

    public MySubscriptionController(JdbcTemplate jdbc, TenantFeatureFlags flags) {
        this.jdbc = jdbc;
        this.flags = flags;
    }

    @GetMapping
    public SubscriptionView get() {
        TenantContext ctx = TenantContextHolder.require();
        if (!ctx.hasRole("admin")) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "admin role required");
        if (!flags.isEnabled(ctx, FLAG)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "module API not enabled for this tenant");
        List<SubscriptionView> rows = jdbc.query("select plan_id, plan_name, status, billing_cycle, monthly_fee_xaf, trial_started_at, trial_ends_at, max_beds, "
                + "max_active_staff_users, max_facilities, api_modules from platform.tenant_subscription()", (rs, i) -> {
            List<String> missing = new java.util.ArrayList<>();
            Long fee = rs.getObject(5) == null ? null : rs.getLong(5);
            if (fee == null) missing.add("monthlyFeeXaf");
            Timestamp ts = rs.getTimestamp(6), te = rs.getTimestamp(7);
            Integer beds = (Integer) rs.getObject(8), staff = (Integer) rs.getObject(9), fac = (Integer) rs.getObject(10);
            if (beds == null) missing.add("entitlements.maxBeds");
            if (staff == null) missing.add("entitlements.maxActiveStaffUsers");
            if (fac == null) missing.add("entitlements.maxFacilities");
            Array a = rs.getArray(11);
            List<String> modules = List.of();
            try { if (a != null) modules = List.of((String[]) a.getArray()); } catch (java.sql.SQLException e) { throw new IllegalStateException(e); }
            if (modules.isEmpty()) missing.add("entitlements.apiModules");
            return new SubscriptionView(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), fee, "XAF",
                    ts == null ? null : ts.toInstant().toString(), te == null ? null : te.toInstant().toString(), new Entitlements(beds, staff, fac, modules), missing);
        });
        if (rows.isEmpty()) return new SubscriptionView(UNCONFIGURED, UNCONFIGURED, UNCONFIGURED, UNCONFIGURED, null, "XAF", null, null,
                new Entitlements(null, null, null, List.of()), List.of("subscription"));
        return rows.get(0);
    }
}
