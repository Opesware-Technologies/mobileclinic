package com.opeshealth.platform.api;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.application.mobileshell.MobileShellRepository.PrivacyRequest;
import com.opeshealth.platform.application.mobileshell.MobileShellService;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Mobile app shell: the caller's own policy acceptance, privacy-rights requests and facility names. Flag api.mobile_practitioner (default OFF => 404).
 * The role check runs before any header or body is read.
 */
@RestController
@RequestMapping("/api/v1/platform")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MobileShellController {
    public static final String FLAG = "api.mobile_practitioner";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    public record RequestView(String id, String type, String status, String note, String createdAt, String updatedAt, long version) {}
    public record RequestList(List<RequestView> items) {}
    public record FacilityView(String facilityId, String name, String publicCode) {}
    public record FacilityList(List<FacilityView> items) {}

    private final MobileShellService service;
    private final TenantFeatureFlags flags;

    public MobileShellController(MobileShellService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    static RequestView view(PrivacyRequest r) {
        return new RequestView(r.id(), r.type(), r.status(), r.note(), r.createdAt().toString(), r.updatedAt().toString(), r.version());
    }

    @GetMapping("/my-policy-acceptance")
    public MobileShellService.Policy policy() { return service.policy(gate()); }

    @PostMapping("/my-policy-acceptance")
    public ResponseEntity<MobileShellService.Policy> accept(@RequestBody(required = false) String body) {
        TenantContext ctx = gate();
        service.authorizeAny(ctx);
        JsonNode b = object(body);
        var r = service.accept(ctx, str(b, "version"), str(b, "appVersion"));
        return ResponseEntity.status(r.created() ? HttpStatus.CREATED : HttpStatus.OK).body(r.policy());
    }

    @GetMapping("/my-privacy-requests")
    public RequestList requests() { return new RequestList(service.requests(gate()).stream().map(MobileShellController::view).toList()); }

    @PostMapping("/my-privacy-requests")
    public ResponseEntity<RequestView> request(@RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String body) {
        TenantContext ctx = gate();
        service.authorizePatient(ctx);
        JsonNode b = object(body);
        var r = service.request(ctx, str(b, "type"), str(b, "note"), key);
        return ResponseEntity.status(r.created() ? HttpStatus.CREATED : HttpStatus.OK).body(view(r.request()));
    }

    @GetMapping("/my-facilities")
    public FacilityList facilities() {
        return new FacilityList(service.facilities(gate()).stream().map(f -> new FacilityView(f.facilityId(), f.name(), f.publicCode())).toList());
    }

    static JsonNode object(String raw) {
        if (raw == null || raw.isBlank()) throw new Failure(Kind.INVALID, "body is required");
        JsonNode b;
        try { b = JSON.readTree(raw); } catch (RuntimeException e) { throw new Failure(Kind.INVALID, "request body is not valid JSON"); }
        if (b == null || !b.isObject()) throw new Failure(Kind.INVALID, "request body must be a JSON object");
        return b;
    }

    private static String str(JsonNode b, String f) {
        JsonNode n = b.get(f);
        if (n == null || n.isNull()) return null;
        if (!n.isString()) throw new Failure(Kind.INVALID, f + " must be a string");
        return n.asString();
    }
}
