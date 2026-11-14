package com.opeshealth.platform.api;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Read-only view of the caller's OWN tenant's {@code api.<module>} switches, so the browser knows which modules to call.
 * The tenant comes only from the verified token; nothing here can read or change another tenant. Absent flag = false.
 */
@RestController
@RequestMapping("/api/v1/platform/api-flags")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ApiFlagsController {
    /** The modules of the v1 contract; a fixed list so the response never exposes arbitrary flag names. */
    static final List<String> MODULES = List.of(
            "patient_access", "outpatient_clinical", "orders_medication", "diagnostics", "inpatient_acute", "specialties",
            "public_health", "patient_engagement", "revenue_cycle", "hospital_operations", "workforce", "governance",
            "research_ctms", "analytics_ai", "platform_admin", "keys", "webhooks");

    public record ApiFlagsView(Map<String, Boolean> flags) {}

    private final TenantFeatureFlags flags;

    public ApiFlagsController(TenantFeatureFlags flags) { this.flags = flags; }

    @GetMapping
    public ApiFlagsView get() {
        var ctx = TenantContextHolder.require();
        Map<String, Boolean> out = new LinkedHashMap<>();
        for (String m : MODULES) out.put(m, flags.isEnabled(ctx, "api." + m));
        return new ApiFlagsView(out);
    }
}
