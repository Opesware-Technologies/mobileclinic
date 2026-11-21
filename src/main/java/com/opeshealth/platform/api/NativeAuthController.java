package com.opeshealth.platform.api;

import com.opeshealth.platform.application.nativeauth.NativeAuthException;
import com.opeshealth.platform.application.nativeauth.NativeAuthService;
import com.opeshealth.platform.application.nativeauth.PasskeyService;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * PUBLIC (unauthenticated, SecurityConfig {@link #PUBLIC_PATHS}, POST only) native in-app sign-in: the mobile app signs users in without a browser
 * or redirect. Each route authenticates by what it carries (flow id + password / TOTP, a WebAuthn assertion, a one-time code + PKCE verifier, a
 * refresh token). No cookies, so CSRF does not apply. Like the public document check, these routes are outside the tenant API spec
 * (openapi/opes-v1.json has no public operation); the contract is docs/NATIVE_AUTH.md. Responses are never cached.
 */
@RestController
@ConditionalOnExpression("'${opes.api.v1.enabled:false}' == 'true' and '${opes.native-auth.enabled:false}' == 'true'")
public class NativeAuthController {
    public static final String BASE = "/api/v1/auth/native";
    /** Exactly the public routes; the signed-in ones under the same base (otp/enroll, passkeys/**) are NOT listed and need a bearer. */
    public static final String[] PUBLIC_PATHS = {BASE + "/start", BASE + "/password", BASE + "/otp", BASE + "/token", BASE + "/refresh", BASE + "/logout",
            BASE + "/passkey/options", BASE + "/passkey/verify"};
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final NativeAuthService auth;
    private final PasskeyService passkeys;
    private final int trustedProxyHops;

    public NativeAuthController(NativeAuthService auth, PasskeyService passkeys, @Value("${opes.security.auth-rate-limit.trusted-proxy-hops:0}") int trustedProxyHops) {
        this.auth = auth;
        this.passkeys = passkeys;
        this.trustedProxyHops = Math.max(0, trustedProxyHops);
    }

    @PostMapping(path = BASE + "/start", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> start(@RequestBody(required = false) String body, HttpServletRequest req) {
        JsonNode b = object(body);
        return ok(auth.start(str(b, "identifier"), str(b, "tenant"), str(b, "codeChallenge"), str(b, "codeChallengeMethod"), address(req)));
    }

    @PostMapping(path = BASE + "/password", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> password(@RequestBody(required = false) String body, HttpServletRequest req) {
        JsonNode b = object(body);
        return ok(auth.password(str(b, "flowId"), str(b, "password"), address(req)));
    }

    @PostMapping(path = BASE + "/otp", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> otp(@RequestBody(required = false) String body, HttpServletRequest req) {
        JsonNode b = object(body);
        return ok(auth.otp(str(b, "flowId"), str(b, "code"), address(req)));
    }

    @PostMapping(path = BASE + "/token", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> token(@RequestBody(required = false) String body, HttpServletRequest req) {
        JsonNode b = object(body);
        return ok(auth.token(str(b, "code"), str(b, "codeVerifier"), address(req)));
    }

    @PostMapping(path = BASE + "/refresh", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> refresh(@RequestBody(required = false) String body, HttpServletRequest req) {
        JsonNode b = object(body);
        return ok(auth.refresh(str(b, "refreshToken"), address(req)));
    }

    @PostMapping(path = BASE + "/logout")
    public ResponseEntity<Void> logout(@RequestBody(required = false) String body, HttpServletRequest req) {
        JsonNode b = object(body);
        auth.logout(str(b, "refreshToken"), address(req));
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @PostMapping(path = BASE + "/passkey/options", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> passkeyOptions(@RequestBody(required = false) String body, HttpServletRequest req) {
        JsonNode b = object(body);
        return ok(passkeys.loginOptions(str(b, "codeChallenge"), str(b, "codeChallengeMethod"), address(req)));
    }

    @PostMapping(path = BASE + "/passkey/verify", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> passkeyVerify(@RequestBody(required = false) String body, HttpServletRequest req) {
        JsonNode b = object(body);
        JsonNode c = b.path("credential");
        JsonNode r = c.path("response");
        String id = str(c, "rawId") != null ? str(c, "rawId") : str(c, "id");
        return ok(passkeys.login(str(b, "flowId"), id, str(r, "clientDataJSON"), str(r, "authenticatorData"), str(r, "signature"), str(r, "userHandle"), address(req)));
    }

    @ExceptionHandler(NativeAuthException.class)
    ResponseEntity<ProblemDetail> refused(NativeAuthException e) {
        HttpStatus s = HttpStatus.valueOf(e.status());
        ProblemDetail p = ProblemDetail.forStatusAndDetail(s, e.getMessage());
        p.setTitle(s.getReasonPhrase());
        p.setType(URI.create("https://medicabria.com/problems/native-auth/" + e.code()));
        p.setProperty("code", e.code());
        ResponseEntity.BodyBuilder rb = ResponseEntity.status(s).contentType(MediaType.APPLICATION_PROBLEM_JSON).cacheControl(CacheControl.noStore());
        if (e.retryAfterSeconds() > 0) rb.header("Retry-After", Long.toString(e.retryAfterSeconds()));
        return rb.body(p);
    }

    private static ResponseEntity<?> ok(Object body) { return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("Pragma", "no-cache").body(body); }

    private static JsonNode object(String raw) {
        if (raw == null || raw.isBlank() || raw.length() > 32_768) throw new NativeAuthException(400, "invalid_request", "A JSON object body is required.", 0);
        JsonNode b;
        try { b = JSON.readTree(raw); } catch (RuntimeException e) { throw new NativeAuthException(400, "invalid_request", "The body is not valid JSON.", 0); }
        if (b == null || !b.isObject()) throw new NativeAuthException(400, "invalid_request", "A JSON object body is required.", 0);
        return b;
    }

    private static String str(JsonNode b, String f) {
        JsonNode n = b.get(f);
        if (n == null || n.isNull()) return null;
        if (!n.isString()) throw new NativeAuthException(400, "invalid_request", f + " must be a string.", 0);
        return n.asString();
    }

    private String address(HttpServletRequest req) {
        String peer = req.getRemoteAddr() == null ? "unknown" : req.getRemoteAddr();
        if (trustedProxyHops == 0) return peer;
        String xff = req.getHeader("X-Forwarded-For");
        if (xff == null || xff.isBlank()) return peer;
        String[] parts = xff.split(",");
        String v = parts[Math.max(0, parts.length - trustedProxyHops)].trim();
        return v.isEmpty() || v.length() > 64 ? peer : v;
    }
}
