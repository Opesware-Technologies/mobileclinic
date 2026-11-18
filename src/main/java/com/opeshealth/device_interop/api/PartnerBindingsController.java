package com.opeshealth.device_interop.api;

import com.opeshealth.device_interop.application.DeviceInteropException;
import com.opeshealth.device_interop.application.DeviceInteropException.Kind;
import com.opeshealth.device_interop.application.DeviceInteropRepository.Binding;
import com.opeshealth.device_interop.application.PartnerBindingService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

/** Partner bindings: authenticates device/middleware callers against the module 86 interop partner registry, and configures the tenant's allowed DICOMweb hosts. Admin only. */
@RestController
@RequestMapping("/api/v1/device-interop/partner-bindings")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PartnerBindingsController extends DeviceInteropApi {
    public record BindingView(String id, long partnerId, String channel, String actorId, String facilityId, boolean active, String createdBy, String createdAt, String updatedAt, long version) {}
    public record BindingPage(List<BindingView> items, String nextCursor) {}

    private final PartnerBindingService service;

    public PartnerBindingsController(PartnerBindingService service, TenantFeatureFlags flags) { super(flags); this.service = service; }

    static BindingView view(Binding b) {
        return new BindingView(b.id(), b.partnerId(), b.channel(), b.actorId(), b.facilityId(), b.active(), b.createdBy(), b.createdAt().toString(), b.updatedAt().toString(), b.version());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BindingView create(@RequestBody(required = false) String body, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = role(gate(), PartnerBindingService.ROLES);
        requireKey(key);
        JsonNode b = object(body);
        JsonNode pid = b.get("partnerId");
        if (pid != null && !pid.isNull() && !pid.isIntegralNumber()) throw new DeviceInteropException(Kind.INVALID, "partnerId must be an integer");
        Long partnerId = pid == null || pid.isNull() ? null : pid.asLong();
        return view(service.create(ctx, new PartnerBindingService.Input(partnerId, str(b, "channel"), str(b, "actorId"), str(b, "facilityId")), key));
    }

    @GetMapping
    public BindingPage list(@RequestParam(required = false) String channel, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.list(role(gate(), PartnerBindingService.ROLES), channel, cursor, bounded(limit));
        return new BindingPage(p.items().stream().map(PartnerBindingsController::view).toList(), p.nextCursor());
    }

    @GetMapping("/{id}")
    public BindingView get(@PathVariable String id) { return view(service.get(role(gate(), PartnerBindingService.ROLES), id)); }

    /** Body {@code {"active": false}} deactivates (bindings are never deleted, for provenance of what they let in). */
    @PutMapping("/{id}")
    public BindingView update(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String body) {
        var ctx = role(gate(), PartnerBindingService.ROLES);
        long v = version(ifMatch);
        JsonNode b = object(body);
        JsonNode a = b.get("active");
        if (a == null || !a.isBoolean()) throw new DeviceInteropException(Kind.INVALID, "active (boolean) is required");
        return view(service.setActive(ctx, id, v, a.asBoolean()));
    }
}
