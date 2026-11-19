package com.opeshealth.patient_access.api;

import com.opeshealth.patient_access.application.mobile.PatientBannerService;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Mobile practitioner app: patient banner, QR wristband issue and scan lookup. Flag api.mobile_practitioner (default OFF => 404). The role check runs before any
 * path or header validation (a refused role always gets 403 first).
 */
@RestController
@RequestMapping("/api/v1/patient-access")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MobilePatientController {
    public static final String FLAG = "api.mobile_practitioner";

    private final PatientBannerService service;
    private final TenantFeatureFlags flags;

    public MobilePatientController(PatientBannerService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    @GetMapping("/patients/{id}/banner")
    public PatientBannerService.Banner banner(@PathVariable String id) { return service.banner(gate(), id); }

    @PostMapping("/patients/{id}/wristbands")
    @ResponseStatus(HttpStatus.CREATED)
    public PatientBannerService.WristbandView issue(@PathVariable String id, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate();
        service.authorizeIssue(ctx);
        return service.issue(ctx, id, key);
    }

    @GetMapping("/patients/{id}/precautions")
    public java.util.Map<String, java.util.List<PatientBannerService.PrecautionView>> precautions(@PathVariable String id) {
        return java.util.Map.of("items", service.precautions(gate(), id));
    }

    @PostMapping("/patients/{id}/precautions")
    @ResponseStatus(HttpStatus.CREATED)
    public PatientBannerService.PrecautionView startPrecaution(@PathVariable String id, @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                                               @RequestBody(required = false) String body) {
        TenantContext ctx = gate();
        service.authorizePrecautionWrite(ctx);
        String[] b = body(body);
        return service.startPrecaution(ctx, id, b[0], b[1], key);
    }

    @PostMapping("/patients/{id}/precautions/{precautionId}/end")
    public PatientBannerService.PrecautionView endPrecaution(@PathVariable String id, @PathVariable String precautionId, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        TenantContext ctx = gate();
        service.authorizePrecautionWrite(ctx);
        return service.endPrecaution(ctx, id, precautionId, ifMatch);
    }

    private static final tools.jackson.databind.json.JsonMapper JSON = tools.jackson.databind.json.JsonMapper.builder().build();

    /** {"type": string, "note": string|null}, parsed only after the role check. */
    static String[] body(String raw) {
        if (raw == null || raw.isBlank()) throw new Failure(Kind.INVALID, "body is required");
        tools.jackson.databind.JsonNode b;
        try { b = JSON.readTree(raw); } catch (RuntimeException e) { throw new Failure(Kind.INVALID, "request body is not valid JSON"); }
        if (b == null || !b.isObject()) throw new Failure(Kind.INVALID, "request body must be a JSON object");
        String[] out = new String[2];
        String[] f = {"type", "note"};
        for (int i = 0; i < 2; i++) {
            var n = b.get(f[i]);
            if (n == null || n.isNull()) continue;
            if (!n.isString()) throw new Failure(Kind.INVALID, f[i] + " must be a string");
            out[i] = n.asString();
        }
        return out;
    }

    @GetMapping("/patient-lookup")
    public PatientBannerService.LookupPage search(@RequestParam(required = false) String q, @RequestParam(required = false) String cursor, @RequestParam(required = false) String limit) {
        TenantContext ctx = gate();
        service.authorizeLookup(ctx);
        int l = 25;
        if (limit != null) { try { l = Integer.parseInt(limit.trim()); } catch (NumberFormatException e) { throw new Failure(Kind.INVALID, "invalid limit"); } }
        return service.search(ctx, q, cursor, l);
    }

    @GetMapping("/wristbands/{code}")
    public PatientBannerService.Lookup lookup(@PathVariable String code) { return service.lookup(gate(), code); }
}
