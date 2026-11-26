package com.opeshealth.platform.api;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.application.mobileshell.MobileShellService;
import com.opeshealth.platform.application.nativeauth.NativeAuthService;
import com.opeshealth.platform.application.nativeauth.PasskeyService;
import com.opeshealth.platform.domain.TenantContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/**
 * Signed-in management of the caller's OWN native sign-in factors: authenticator-app (TOTP) enrolment and passkeys (register, list, revoke).
 * Bearer required (not in SecurityConfig's public list); flag api.mobile_practitioner (OFF => 404); every staff login role and patient.
 * The role check runs before any header or body is read. Actor and tenant come from the verified token only.
 */
@RestController
@ConditionalOnExpression("'${opes.api.v1.enabled:false}' == 'true' and '${opes.native-auth.enabled:false}' == 'true'")
public class NativeAuthAccountController {
    private final NativeAuthService auth;
    private final PasskeyService passkeys;
    private final TenantFeatureFlags flags;

    public record PasskeyList(List<PasskeyService.PasskeyView> items) {}

    public NativeAuthAccountController(NativeAuthService auth, PasskeyService passkeys, TenantFeatureFlags flags) {
        this.auth = auth;
        this.passkeys = passkeys;
        this.flags = flags;
    }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (ctx.roles().stream().noneMatch(r -> MobileShellService.STAFF_ROLES.contains(r) || MobileShellService.PATIENT_ROLES.contains(r)))
            throw new Failure(Kind.FORBIDDEN, "role not permitted");
        if (!flags.isEnabled(ctx, MobileShellController.FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    @GetMapping(NativeAuthController.BASE + "/otp/enroll")
    public NativeAuthService.EnrollStatus enrollStatus() { return auth.enrollStatus(gate()); }

    @PostMapping(NativeAuthController.BASE + "/otp/enroll")
    public ResponseEntity<Map<String, Boolean>> enroll(@RequestBody(required = false) String body) {
        TenantContext ctx = gate();
        JsonNode b = MobileShellController.object(body);
        auth.confirmEnrollment(ctx, str(b, "enrollmentId"), str(b, "code"));
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("enrolled", true));
    }

    @PostMapping(NativeAuthController.BASE + "/passkeys/register/options")
    public PasskeyService.RegistrationOptions registerOptions() { return passkeys.registrationOptions(gate()); }

    @PostMapping(NativeAuthController.BASE + "/passkeys/register/verify")
    public ResponseEntity<PasskeyService.PasskeyView> register(@RequestBody(required = false) String body) {
        TenantContext ctx = gate();
        JsonNode b = MobileShellController.object(body);
        JsonNode r = b.path("credential").path("response");
        List<String> transports = new ArrayList<>();
        if (r.path("transports").isArray()) r.path("transports").forEach(t -> { if (t.isString()) transports.add(t.asString()); });
        PasskeyService.PasskeyView v = passkeys.register(ctx, str(b, "registrationId"), str(b, "name"), str(r, "clientDataJSON"), str(r, "attestationObject"), transports);
        return ResponseEntity.status(HttpStatus.CREATED).body(v);
    }

    @GetMapping(NativeAuthController.BASE + "/passkeys")
    public PasskeyList list() { return new PasskeyList(passkeys.list(gate())); }

    @PostMapping(NativeAuthController.BASE + "/passkeys/{id}/revoke")
    public Map<String, String> revoke(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        TenantContext ctx = gate();
        Long v;
        try { v = ifMatch == null ? null : Long.valueOf(ifMatch.replace("\"", "").strip()); } catch (NumberFormatException e) { throw new Failure(Kind.INVALID, "If-Match must be the passkey version"); }
        passkeys.revoke(ctx, id, v);
        return Map.of("status", "revoked");
    }

    private static String str(JsonNode b, String f) {
        JsonNode n = b.get(f);
        if (n == null || n.isNull()) return null;
        if (!n.isString()) throw new Failure(Kind.INVALID, f + " must be a string");
        return n.asString();
    }
}
