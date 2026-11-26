package com.opeshealth.patient_access.api;

import com.opeshealth.patient_access.application.mobile.HealthIdTagService;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * NFC patient health ID tags (OPES Health Network patient ID). Authenticated staff only; flag api.mobile_practitioner (default OFF => 404). The role check
 * runs before the body, path or headers are read (a refused role always gets 403 first).
 */
@RestController
@RequestMapping("/api/v1/patient-access/health-id-tags")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class HealthIdTagsController {
    private final HealthIdTagService service;
    private final TenantFeatureFlags flags;

    public HealthIdTagsController(HealthIdTagService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, MobilePatientController.FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public HealthIdTagService.IssuedTag issue(@RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String body) {
        TenantContext ctx = gate();
        service.authorizeIssue(ctx);
        return service.issue(ctx, field(body, "patientId", true), key);
    }

    @PostMapping("/resolve")
    public HealthIdTagService.Resolution resolve(@RequestBody(required = false) String body) {
        TenantContext ctx = gate();
        service.authorizeResolve(ctx);
        return service.resolve(ctx, field(body, "payload", true), field(body, "purposeOfUse", false));
    }

    @PostMapping("/{id}/revocation")
    public HealthIdTagService.TagView revoke(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String body) {
        TenantContext ctx = gate();
        service.authorizeIssue(ctx);
        return service.revoke(ctx, id, ifMatch, body == null || body.isBlank() ? null : field(body, "reason", false));
    }

    @GetMapping
    public HealthIdTagService.TagPage list(@RequestParam(required = false) String patientId, @RequestParam(required = false) String cursor, @RequestParam(required = false) String limit) {
        TenantContext ctx = gate();
        service.authorizeIssue(ctx);
        if (patientId == null || patientId.isBlank()) throw new Failure(Kind.INVALID, "patientId is required");
        int l = 25;
        if (limit != null) { try { l = Integer.parseInt(limit.trim()); } catch (NumberFormatException e) { throw new Failure(Kind.INVALID, "invalid limit"); } }
        return service.list(ctx, patientId, cursor, l);
    }

    private static final tools.jackson.databind.json.JsonMapper JSON = tools.jackson.databind.json.JsonMapper.builder().build();

    /** One string field of a JSON object body, parsed only after the role check. */
    static String field(String raw, String name, boolean required) {
        if (raw == null || raw.isBlank()) throw new Failure(Kind.INVALID, "body is required");
        if (raw.length() > 4096) throw new Failure(Kind.INVALID, "body too large");
        tools.jackson.databind.JsonNode b;
        try { b = JSON.readTree(raw); } catch (RuntimeException e) { throw new Failure(Kind.INVALID, "request body is not valid JSON"); }
        if (b == null || !b.isObject()) throw new Failure(Kind.INVALID, "request body must be a JSON object");
        var n = b.get(name);
        if (n == null || n.isNull()) {
            if (required) throw new Failure(Kind.INVALID, name + " is required");
            return null;
        }
        if (!n.isString()) throw new Failure(Kind.INVALID, name + " must be a string");
        return n.asString();
    }
}
