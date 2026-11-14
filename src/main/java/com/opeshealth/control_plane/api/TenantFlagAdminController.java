package com.opeshealth.control_plane.api;

import com.opeshealth.control_plane.application.ControlPlaneException;
import com.opeshealth.control_plane.application.ControlPlaneException.Kind;
import com.opeshealth.control_plane.application.TenantFlagAdminService;
import com.opeshealth.control_plane.application.TenantFlagAdminService.Result;
import com.opeshealth.control_plane.application.TenantFlagAdminService.TenantFlags;
import com.opeshealth.control_plane.domain.ControlPlane;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Tenant api.&lt;module&gt; flag administration. Product "platform" (no API key reaches it). Flag api.platform_admin on the CALLER's tenant (OFF => 404), then platform_admin (403). */
@RestController
@RequestMapping("/api/v1/platform/control-plane/tenants/{id}/api-flags")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class TenantFlagAdminController {
    public record FlagRequest(Boolean enabled) {}

    private final TenantFlagAdminService service;
    private final TenantFeatureFlags flags;

    public TenantFlagAdminController(TenantFlagAdminService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, ControlPlane.FLAG)) throw new ControlPlaneException(Kind.NOT_FOUND, "control plane is not enabled for this tenant");
        return ctx;
    }

    @GetMapping
    public TenantFlags get(@PathVariable String id) { return service.read(gate(), id); }

    @PutMapping("/{module}")
    public Result set(@PathVariable String id, @PathVariable String module, @RequestBody FlagRequest r, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        if (r == null || r.enabled() == null) throw new ControlPlaneException(Kind.INVALID, "enabled (true or false) is required; use DELETE to clear");
        return service.change(ctx, id, module, r.enabled(), key);
    }

    @DeleteMapping("/{module}")
    public Result clear(@PathVariable String id, @PathVariable String module, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return service.change(gate(), id, module, null, key);
    }
}
