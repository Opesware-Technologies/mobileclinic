package com.opeshealth.control_plane.api;

import com.opeshealth.control_plane.application.ControlPlaneException;
import com.opeshealth.control_plane.application.ControlPlaneException.Kind;
import com.opeshealth.control_plane.application.ControlPlaneRepository.SubscriptionPaymentRow;
import com.opeshealth.control_plane.application.PlatformApprovalService;
import com.opeshealth.control_plane.application.SubscriptionPaymentService;
import com.opeshealth.control_plane.application.SubscriptionPaymentService.PaymentInput;
import com.opeshealth.control_plane.domain.ControlPlane;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Subscription payment records (module 85, D1450-D1452). Same gate as the rest of the control plane: flag {@code api.platform_admin} on the CALLER's tenant (default OFF => 404), then the
 * platform_admin role (403) BEFORE any body or header is read. Insert-only, so there is no If-Match; POST needs an Idempotency-Key.
 */
@RestController
@RequestMapping("/api/v1/platform/control-plane")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class SubscriptionPaymentController {
    public record PaymentRequest(String planName, Long amount, String currency, String provider) {}

    private final SubscriptionPaymentService service;
    private final TenantFeatureFlags flags;

    public SubscriptionPaymentController(SubscriptionPaymentService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, ControlPlane.FLAG)) throw new ControlPlaneException(Kind.NOT_FOUND, "control plane is not enabled for this tenant");
        PlatformApprovalService.requirePlatformAdmin(ctx);
        return ctx;
    }

    @PostMapping("/tenants/{id}/subscription-payments")
    @ResponseStatus(HttpStatus.CREATED)
    public SubscriptionPaymentRow record(@PathVariable String id, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) PaymentRequest r) {
        var ctx = gate();
        return service.record(ctx, id, r == null ? null : new PaymentInput(r.planName(), r.amount(), r.currency(), r.provider()), key);
    }

    @GetMapping("/tenants/{id}/subscription-payments")
    public List<SubscriptionPaymentRow> forTenant(@PathVariable String id, @RequestParam(defaultValue = "50") int limit) { return service.list(gate(), id, limit); }

    /** Every clinic's payments, newest first (TypeScript getPlatformSubscriptions); bounded. */
    @GetMapping("/subscription-payments")
    public List<SubscriptionPaymentRow> all(@RequestParam(defaultValue = "50") int limit) { return service.list(gate(), null, limit); }
}
