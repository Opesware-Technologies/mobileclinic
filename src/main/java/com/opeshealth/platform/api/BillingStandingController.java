package com.opeshealth.platform.api;

import com.opeshealth.platform.application.BillingStandingService;
import com.opeshealth.platform.application.TenantContextHolder;
import java.time.Instant;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** The caller's own tenant's platform billing standing (for a banner). Staff read only; the terms themselves are set by the platform operator in the control plane. */
@RestController
@RequestMapping("/api/v1/platform/billing-standing")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class BillingStandingController {
    public record StandingView(String state, Instant graceEndsAt, Instant overdueSince, boolean restrictsWrites) {}

    public static final Set<String> READ_ROLES = Set.of("admin", "saas_admin", "clinician");
    private final BillingStandingService service;

    public BillingStandingController(BillingStandingService service) { this.service = service; }

    @GetMapping
    public StandingView get() {
        var ctx = TenantContextHolder.require();
        if (ctx.roles().stream().noneMatch(READ_ROLES::contains)) throw new RoleNotPermittedException();
        var s = service.current(ctx);
        return new StandingView(s.state().name(), s.graceEndsAt(), s.overdueSince(), s.restrictsWrites());
    }
}
