package com.opeshealth.platform.api;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.application.telemetry.ClientTelemetryService;
import com.opeshealth.platform.domain.TenantContext;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The app's own telemetry for the caller's own device (source = client; NOT in the audit hash chain). Flag api.mobile_practitioner. Body read after the role check. */
@RestController
@RequestMapping("/api/v1/platform/my-telemetry")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MyTelemetryController {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    public record TelemetryAccepted(String id, String eventType, String receivedAt) {}

    private final ClientTelemetryService service;
    private final TenantFeatureFlags flags;

    public MyTelemetryController(ClientTelemetryService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    @PostMapping
    public ResponseEntity<TelemetryAccepted> post(@RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String raw) {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, PushDevicesController.FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        service.authorize(ctx);
        var saved = service.record(ctx, parse(raw), key);
        return ResponseEntity.status(saved.replay() ? HttpStatus.OK : HttpStatus.CREATED).body(new TelemetryAccepted(saved.id(), saved.eventType(), saved.receivedAt().toString()));
    }

    static Map<String, String> parse(String raw) {
        if (raw == null || raw.isBlank()) throw new Failure(Kind.INVALID, "request body is required");
        if (raw.length() > 4000) throw new Failure(Kind.INVALID, "request body is too large");
        JsonNode b;
        try { b = JSON.readTree(raw); } catch (RuntimeException e) { throw new Failure(Kind.INVALID, "request body is not valid JSON"); }
        if (b == null || !b.isObject() || b.size() > 12) throw new Failure(Kind.INVALID, "request body must be a JSON object");
        Map<String, String> out = new LinkedHashMap<>();
        for (String k : b.propertyNames()) {
            JsonNode v = b.get(k);
            if (v.isNull()) continue;
            if (!v.isString()) throw new Failure(Kind.INVALID, k + " must be a string");
            out.put(k, v.asString());
        }
        return out;
    }
}
