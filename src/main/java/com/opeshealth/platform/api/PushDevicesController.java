package com.opeshealth.platform.api;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.application.push.PushDeviceRepository.Device;
import com.opeshealth.platform.application.push.PushDeviceService;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Mobile practitioner app: the caller's own Expo push-token registrations. Flag api.mobile_practitioner (default OFF => 404). Headers and body are read only
 * after the role check. The token is never echoed back in full.
 */
@RestController
@RequestMapping("/api/v1/platform/push-devices")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PushDevicesController {
    public static final String FLAG = "api.mobile_practitioner";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    public record DeviceView(String deviceId, String platform, String pushTokenMasked, String appVersion, String registeredAt, String updatedAt, long version) {}
    public record DeviceList(List<DeviceView> items) {}

    private final PushDeviceService service;
    private final TenantFeatureFlags flags;

    public PushDevicesController(PushDeviceService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    static DeviceView view(Device d) {
        return new DeviceView(d.deviceId(), d.platform(), PushDeviceService.mask(d.pushToken()), d.appVersion(), d.registeredAt().toString(), d.updatedAt().toString(), d.version());
    }

    @GetMapping
    public DeviceList mine() { return new DeviceList(service.mine(gate()).stream().map(PushDevicesController::view).toList()); }

    @PutMapping("/{deviceId}")
    public ResponseEntity<DeviceView> register(@PathVariable String deviceId, @RequestHeader(value = "If-Match", required = false) String ifMatch,
                                               @RequestBody(required = false) String body) {
        TenantContext ctx = gate();
        service.authorize(ctx);
        Long v = null;
        if (ifMatch != null && !ifMatch.isBlank()) {
            try { v = Long.parseLong(ifMatch.replace("W/", "").replace("\"", "").trim()); } catch (NumberFormatException e) { throw new Failure(Kind.INVALID, "invalid If-Match"); }
        }
        var saved = service.register(ctx, deviceId, input(body), v);
        return ResponseEntity.status(saved.created() ? HttpStatus.CREATED : HttpStatus.OK).body(view(saved.device()));
    }

    @DeleteMapping("/{deviceId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable String deviceId) { service.remove(gate(), deviceId); }

    static PushDeviceService.Registration input(String raw) {
        if (raw == null || raw.isBlank()) return null;
        JsonNode b;
        try { b = JSON.readTree(raw); } catch (RuntimeException e) { throw new Failure(Kind.INVALID, "request body is not valid JSON"); }
        if (b == null || !b.isObject()) throw new Failure(Kind.INVALID, "request body must be a JSON object");
        return new PushDeviceService.Registration(str(b, "platform"), str(b, "pushToken"), str(b, "appVersion"));
    }

    private static String str(JsonNode b, String f) {
        JsonNode n = b.get(f);
        if (n == null || n.isNull()) return null;
        if (!n.isString()) throw new Failure(Kind.INVALID, f + " must be a string");
        return n.asString();
    }
}
