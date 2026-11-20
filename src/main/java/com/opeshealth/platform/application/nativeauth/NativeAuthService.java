package com.opeshealth.platform.application.nativeauth;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.application.nativeauth.IdentityProviderPort.Grant;
import com.opeshealth.platform.application.nativeauth.IdentityProviderPort.IdpUser;
import com.opeshealth.platform.application.nativeauth.IdentityProviderPort.Outcome;
import com.opeshealth.platform.application.nativeauth.IdentityProviderPort.TokenSet;
import com.opeshealth.platform.domain.TenantContext;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Server-side auth broker for native in-app sign-in (no browser, no redirect). OAuth 2.1 forbids the password grant for PUBLIC clients, so the app never
 * talks to Keycloak's token endpoint with a password: it talks to this broker, which uses a CONFIDENTIAL client and releases tokens only through a
 * one-time code redeemed with the PKCE verifier bound at {@code /start} (RFC 7636 S256), so only the device that started the flow gets them.
 *
 * <p>Anti-enumeration: {@code start} answers the same body for every identifier, with a response-time floor; unknown account, wrong password and disabled
 * account give the same 401 after the same floor. 2FA: a Keycloak OTP credential is verified by Keycloak (password + totp in one grant, the password
 * having been checked first by the password-only verifier client and held encrypted in memory for at most the flow lifetime); otherwise an app-enrolled
 * TOTP (platform.native_totp) is verified here. Every attempt for a known account is audited in its tenant (LOGIN; enrolment UPDATE_RBAC); attempts for
 * unknown identifiers are logged with a hash only. No password, code, secret or token is ever logged or audited.
 */
public final class NativeAuthService {
    private static final Logger LOG = LoggerFactory.getLogger(NativeAuthService.class);
    static final Set<String> PATIENT_ONLY = Set.of("patient");
    private static final Pattern CHALLENGE = Pattern.compile("^[A-Za-z0-9_-]{43}$");
    private static final Pattern VERIFIER = Pattern.compile("^[A-Za-z0-9._~-]{43,128}$");
    private static final SecureRandom RANDOM = new SecureRandom();

    public enum Stage { PASSWORD, OTP_KEYCLOAK, OTP_PLATFORM, OTP_ENROLL, PASSKEY }

    /** Mutable state of one sign-in attempt; guarded by its own monitor. */
    static final class Flow {
        final String id, challenge, idKey;
        final IdpUser user;
        Stage stage;
        byte[] sealedPassword;
        TokenSet held;
        byte[] enrollSecret;
        byte[] passkeyChallenge;
        int attempts;
        boolean finished;
        Flow(String id, String challenge, String idKey, IdpUser user, Stage stage) { this.id = id; this.challenge = challenge; this.idKey = idKey; this.user = user; this.stage = stage; }
    }

    record Issued(TokenSet tokens, String challenge) {}

    public record Started(String flowId, List<String> methods, long expiresIn) {}
    public record Enrollment(String enrollmentId, String secret, String otpauthUri, int digits, int period, String algorithm) {}
    /** {@code next}: code | otp | otp_enroll. */
    public record Step(String next, String flowId, String code, Long expiresIn, Enrollment enrollment) {}
    public record Tokens(String accessToken, String refreshToken, String tokenType, long expiresIn, long refreshExpiresIn, String idToken) {}
    public record EnrollStatus(boolean enrolled, boolean keycloakOtp, Enrollment enrollment) {}

    private record PendingEnrollment(String tenantId, String subject, byte[] secret) {}

    private final IdentityProviderPort idp;
    private final NativeCredentialStore store;
    private final TenantScopedTransactions tx;
    private final AuditRecorder audit;
    private final AttemptGuard guard;
    private final SecretBox totpBox;
    private final SecretBox memoryBox = SecretBox.random();
    private final NativeAuthSettings settings;
    private final Clock clock;
    private final AttemptGuard.Sleeper sleeper;
    final Expiring<Flow> flows;
    private final Expiring<Issued> codes;
    private final Expiring<PendingEnrollment> enrollments;

    public NativeAuthService(IdentityProviderPort idp, NativeCredentialStore store, TenantScopedTransactions tx, AuditRecorder audit, AttemptGuard guard,
            SecretBox totpBox, NativeAuthSettings settings, Clock clock, AttemptGuard.Sleeper sleeper) {
        this.idp = idp;
        this.store = store;
        this.tx = tx;
        this.audit = audit;
        this.guard = guard;
        this.totpBox = totpBox;
        this.settings = settings;
        this.clock = clock;
        this.sleeper = sleeper;
        this.flows = new Expiring<>(clock, 50_000);
        this.codes = new Expiring<>(clock, 50_000);
        this.enrollments = new Expiring<>(clock, 10_000);
    }

    public NativeAuthSettings settings() { return settings; }
    AttemptGuard guard() { return guard; }

    // ------------------------------------------------------------------------------------------------------------------ public sign-in

    public Started start(String identifier, String codeChallenge, String method, String address) {
        long t0 = System.nanoTime();
        guard.address(address);
        requireChallenge(codeChallenge, method);
        if (identifier == null || identifier.isBlank() || identifier.length() > Identifier.MAX_LENGTH) throw NativeAuthException.invalidRequest("identifier is required (at most 254 characters)");
        String idKey = hash("id:" + identifier.strip().toLowerCase(java.util.Locale.ROOT));
        guard.identifier(idKey);
        IdpUser user = null;
        for (Identifier c : Identifier.candidates(identifier, settings.defaultCountryCode())) {
            Optional<IdpUser> u = idp.find(c);
            if (u.isPresent()) { user = u.get(); break; }
        }
        Flow f = new Flow(newId(), codeChallenge, idKey, user, Stage.PASSWORD);
        flows.put(f.id, f, clock.instant().plus(settings.flowTtl()));
        pad(t0, settings.minStartMillis());
        return new Started(f.id, List.of("password", "passkey"), settings.flowTtl().toSeconds());
    }

    public Step password(String flowId, String password, String address) {
        long t0 = System.nanoTime();
        guard.address(address);
        if (password == null || password.isEmpty() || password.length() > 1024) throw NativeAuthException.invalidRequest("password is required");
        Flow f = flows.get(flowId);
        if (f == null) throw NativeAuthException.flowInvalid();
        synchronized (f) {
            if (f.finished || f.stage != Stage.PASSWORD) throw NativeAuthException.flowInvalid();
            guard.checkNotLocked(f.idKey);
            if (++f.attempts > settings.maxAttemptsPerFlow()) { finish(f); throw NativeAuthException.flowInvalid(); }
            char[] pw = password.toCharArray();
            try {
                if (f.user == null) {
                    failed(f, "unknown account", t0);
                }
                if (f.user.otpConfigured()) {
                    Outcome o = idp.verifyPassword(f.user.username(), pw);
                    if (o == Outcome.UNAVAILABLE) throw NativeAuthException.unavailable();
                    if (o != Outcome.OK) failed(f, "invalid password", t0);
                    f.sealedPassword = memoryBox.seal(password.getBytes(StandardCharsets.UTF_8), f.id.getBytes(StandardCharsets.UTF_8));
                    f.stage = Stage.OTP_KEYCLOAK;
                    f.attempts = 0;
                    pad(t0, settings.minVerifyMillis());
                    return new Step("otp", f.id, null, null, null);
                }
                Grant g = idp.passwordGrant(f.user.username(), pw, null);
                if (g.outcome() == Outcome.UNAVAILABLE) throw NativeAuthException.unavailable();
                if (g.outcome() != Outcome.OK) failed(f, "invalid password", t0);
                Step s = afterPrimary(f, g.tokens());
                pad(t0, settings.minVerifyMillis());
                return s;
            } finally {
                Arrays.fill(pw, '\0');
            }
        }
    }

    /** Password accepted (no Keycloak OTP): platform TOTP when enrolled, enrolment for staff without a second factor, else done. */
    private Step afterPrimary(Flow f, TokenSet tokens) {
        Claims c = Claims.of(tokens.accessToken());
        String tenant = c.tenantId() != null ? c.tenantId() : f.user.tenantId();
        boolean patientOnly = !c.roles().isEmpty() && PATIENT_ONLY.containsAll(c.roles());
        f.held = tokens;
        f.attempts = 0;
        if (store.totpLookup(f.user.subject()).isPresent()) {
            f.stage = Stage.OTP_PLATFORM;
            return new Step("otp", f.id, null, null, null);
        }
        if (settings.secondFactorForStaff() && !patientOnly) {
            if (tenant == null) { finish(f); throw NativeAuthException.invalidCredentials(); }
            f.enrollSecret = Totp.newSecret();
            f.stage = Stage.OTP_ENROLL;
            return new Step("otp_enroll", f.id, null, null, enrollment(f.id, f.enrollSecret, f.user.username()));
        }
        return issue(f, "password");
    }

    public Step otp(String flowId, String code, String address) {
        long t0 = System.nanoTime();
        guard.address(address);
        if (code == null || !code.matches("[0-9]{6}")) throw NativeAuthException.invalidRequest("code must be 6 digits");
        Flow f = flows.get(flowId);
        if (f == null) throw NativeAuthException.flowInvalid();
        synchronized (f) {
            if (f.finished || !(f.stage == Stage.OTP_KEYCLOAK || f.stage == Stage.OTP_PLATFORM || f.stage == Stage.OTP_ENROLL)) throw NativeAuthException.flowInvalid();
            guard.checkNotLocked(f.idKey);
            if (++f.attempts > settings.maxAttemptsPerFlow()) { finish(f); throw NativeAuthException.flowInvalid(); }
            long now = clock.instant().getEpochSecond();
            switch (f.stage) {
                case OTP_KEYCLOAK -> {
                    byte[] plain = memoryBox.open(f.sealedPassword, f.id.getBytes(StandardCharsets.UTF_8));
                    char[] pw = new String(plain, StandardCharsets.UTF_8).toCharArray();
                    Arrays.fill(plain, (byte) 0);
                    Grant g;
                    try { g = idp.passwordGrant(f.user.username(), pw, code); } finally { Arrays.fill(pw, '\0'); }
                    if (g.outcome() == Outcome.UNAVAILABLE) throw NativeAuthException.unavailable();
                    if (g.outcome() != Outcome.OK) otpFailed(f, t0);
                    f.held = g.tokens();
                    pad(t0, settings.minVerifyMillis());
                    return issue(f, "password+keycloak-otp");
                }
                case OTP_PLATFORM -> {
                    String tenant = tenantOf(f);
                    NativeCredentialStore.TotpSecret t = store.totpLookup(f.user.subject()).orElse(null);
                    if (t == null || tenant == null || !t.tenantId().equals(tenant)) otpFailed(f, t0);
                    byte[] secret = totpBox.open(t.ciphertext(), aad(t.tenantId(), t.subjectId()));
                    long step = Totp.verify(secret, code, now, t.lastStep());
                    Arrays.fill(secret, (byte) 0);
                    if (step < 0) otpFailed(f, t0);
                    boolean advanced = tx.execute(ctx(t.tenantId(), f.user.subject(), Set.of()), () -> store.advanceTotp(t.tenantId(), t.subjectId(), step));
                    if (!advanced) otpFailed(f, t0);
                    pad(t0, settings.minVerifyMillis());
                    return issue(f, "password+app-totp");
                }
                default -> {   // OTP_ENROLL
                    String tenant = tenantOf(f);
                    long step = Totp.verify(f.enrollSecret, code, now, 0);
                    if (step < 0) otpFailed(f, t0);
                    TenantContext ctx = ctx(tenant, f.user.subject(), Set.of());
                    byte[] sealed = totpBox.seal(f.enrollSecret, aad(tenant, f.user.subject()));
                    boolean inserted = tx.execute(ctx, () -> {
                        boolean ok = store.insertTotp(new NativeCredentialStore.TotpSecret(tenant, f.user.subject(), sealed, step), clock.instant());
                        if (ok) audit.record(ctx, null, "UPDATE_RBAC", "native-totp:" + f.user.subject(), "Authenticator app (TOTP) enrolled during native sign-in");
                        return ok;
                    });
                    if (!inserted) { finish(f); throw NativeAuthException.flowInvalid(); }
                    pad(t0, settings.minVerifyMillis());
                    return issue(f, "password+app-totp-enrolled");
                }
            }
        }
    }

    /** One-time code for the device holding the PKCE verifier. */
    Step issue(Flow f, String method) {
        String code = newId();
        codes.put(code, new Issued(f.held, f.challenge), clock.instant().plus(settings.codeTtl()));
        finish(f);
        guard.success(f.idKey);
        auditLogin(f.user, tenantOf(f), "Native in-app sign-in succeeded (" + method + ")");
        return new Step("code", null, code, settings.codeTtl().toSeconds(), null);
    }

    public Tokens token(String code, String verifier, String address) {
        guard.address(address);
        if (code == null || verifier == null || !VERIFIER.matcher(verifier).matches()) throw NativeAuthException.invalidRequest("code and codeVerifier (43-128 characters) are required");
        Issued i = codes.take(code);   // single use, also when the verifier is wrong
        if (i == null || !MessageDigest.isEqual(s256(verifier).getBytes(StandardCharsets.US_ASCII), i.challenge().getBytes(StandardCharsets.US_ASCII)))
            throw NativeAuthException.invalidGrant();
        return tokens(i.tokens());
    }

    public Tokens refresh(String refreshToken, String address) {
        guard.address(address);
        if (refreshToken == null || refreshToken.isBlank() || refreshToken.length() > 8192) throw NativeAuthException.invalidRequest("refreshToken is required");
        Grant g = idp.refresh(refreshToken);
        if (g.outcome() == Outcome.UNAVAILABLE) throw NativeAuthException.unavailable();
        if (g.outcome() != Outcome.OK) throw NativeAuthException.invalidGrant();
        return tokens(g.tokens());
    }

    public void logout(String refreshToken, String address) {
        guard.address(address);
        if (refreshToken == null || refreshToken.isBlank() || refreshToken.length() > 8192) return;
        idp.logout(refreshToken);
    }

    // ------------------------------------------------------------------------------------------------------------------ passkey hand-off

    /** Starts a passkey flow (challenge stored on the flow). */
    Flow startPasskeyFlow(String codeChallenge, String method, String address) {
        guard.address(address);
        requireChallenge(codeChallenge, method);
        Flow f = new Flow(newId(), codeChallenge, hash("passkey:" + (address == null ? "" : address)), null, Stage.PASSKEY);
        f.passkeyChallenge = new byte[32];
        RANDOM.nextBytes(f.passkeyChallenge);
        flows.put(f.id, f, clock.instant().plus(settings.flowTtl()));
        return f;
    }

    /** After a verified assertion: tokens for the credential's owner via the broker's impersonation grant. */
    Step completePasskey(Flow f, IdpUser user, String tenantId) {
        Grant g = idp.impersonate(user.subject());
        if (g.outcome() == Outcome.UNAVAILABLE) throw NativeAuthException.unavailable();
        if (g.outcome() != Outcome.OK) throw NativeAuthException.invalidCredentials();
        Flow done = new Flow(f.id, f.challenge, f.idKey, new IdpUser(user.subject(), user.username(), tenantId, user.otpConfigured()), Stage.PASSKEY);
        done.held = g.tokens();
        return issue(done, "passkey");
    }

    void finish(Flow f) {
        f.finished = true;
        if (f.sealedPassword != null) Arrays.fill(f.sealedPassword, (byte) 0);
        if (f.enrollSecret != null) Arrays.fill(f.enrollSecret, (byte) 0);
        flows.remove(f.id);
    }

    // ------------------------------------------------------------------------------------------------------------------ signed-in enrolment

    public EnrollStatus enrollStatus(TenantContext ctx) {
        boolean enrolled = tx.execute(ctx, () -> store.totp(ctx.tenantId(), ctx.actorId()).isPresent());
        boolean kc;
        try { kc = idp.bySubject(ctx.actorId()).map(IdpUser::otpConfigured).orElse(false); } catch (NativeAuthException e) { kc = false; }   // status only; never blocks enrolment
        if (enrolled) return new EnrollStatus(true, kc, null);
        byte[] secret = Totp.newSecret();
        String id = newId();
        enrollments.put(id, new PendingEnrollment(ctx.tenantId(), ctx.actorId(), secret), clock.instant().plus(settings.flowTtl()));
        return new EnrollStatus(false, kc, enrollment(id, secret, ctx.actorId()));
    }

    public boolean confirmEnrollment(TenantContext ctx, String enrollmentId, String code) {
        if (enrollmentId == null || code == null || !code.matches("[0-9]{6}")) throw new Failure(Kind.INVALID, "enrollmentId and a 6-digit code are required");
        PendingEnrollment p = enrollments.get(enrollmentId);
        if (p == null || !p.tenantId().equals(ctx.tenantId()) || !p.subject().equals(ctx.actorId())) throw new Failure(Kind.NOT_FOUND, "enrolment not found or expired");
        long step = Totp.verify(p.secret(), code, clock.instant().getEpochSecond(), 0);
        if (step < 0) throw new Failure(Kind.INVALID, "the code is not correct");
        enrollments.remove(enrollmentId);
        byte[] sealed = totpBox.seal(p.secret(), aad(ctx.tenantId(), ctx.actorId()));
        boolean ok = tx.execute(ctx, () -> {
            boolean ins = store.insertTotp(new NativeCredentialStore.TotpSecret(ctx.tenantId(), ctx.actorId(), sealed, step), clock.instant());
            if (ins) audit.record(ctx, null, "UPDATE_RBAC", "native-totp:" + ctx.actorId(), "Authenticator app (TOTP) enrolled for native sign-in");
            return ins;
        });
        if (!ok) throw new Failure(Kind.STATE_CONFLICT, "an authenticator app is already enrolled");
        return true;
    }

    // ------------------------------------------------------------------------------------------------------------------ helpers

    private Enrollment enrollment(String id, byte[] secret, String account) {
        return new Enrollment(id, Totp.base32(secret), Totp.otpauthUri(settings.issuer(), account, secret), Totp.DIGITS, Totp.PERIOD, Totp.ALGORITHM);
    }

    private String tenantOf(Flow f) {
        if (f.held != null) { String t = Claims.of(f.held.accessToken()).tenantId(); if (t != null) return t; }
        return f.user == null ? null : f.user.tenantId();
    }

    /** Wrong primary credential: audit (known account), failure count + progressive delay, response floor, uniform 401. */
    private void failed(Flow f, String why, long t0) {
        guard.failure(f.idKey);
        if (f.user != null) auditLogin(f.user, f.user.tenantId(), "Native in-app sign-in failed: " + why);
        else LOG.info("native-auth outcome=failed reason=unknown-account id={}", f.idKey.substring(0, 16));
        pad(t0, settings.minVerifyMillis());
        throw NativeAuthException.invalidCredentials();
    }

    private void otpFailed(Flow f, long t0) {
        guard.failure(f.idKey);
        auditLogin(f.user, tenantOf(f), "Native in-app sign-in failed: invalid second factor");
        if (f.attempts >= settings.maxAttemptsPerFlow()) finish(f);
        pad(t0, settings.minVerifyMillis());
        throw NativeAuthException.invalidOtp();
    }

    void auditLogin(IdpUser user, String tenantId, String details) {
        if (tenantId == null) { LOG.info("native-auth outcome={} subject-without-tenant", details); return; }
        try {
            TenantContext ctx = ctx(tenantId, user.subject(), Set.of());
            tx.execute(ctx, () -> { audit.record(ctx, null, "LOGIN", "native-auth:" + user.subject(), details); return null; });
        } catch (RuntimeException e) {
            LOG.warn("native-auth audit write failed ({})", e.getClass().getSimpleName());
        }
    }

    static TenantContext ctx(String tenantId, String subject, Set<String> roles) { return new TenantContext(tenantId, Set.of(), subject, roles, true); }

    static byte[] aad(String tenant, String subject) { return ("native-totp|" + tenant + "|" + subject).getBytes(StandardCharsets.UTF_8); }

    private void pad(long t0, long minMillis) {
        long elapsed = (System.nanoTime() - t0) / 1_000_000;
        if (minMillis > elapsed) sleeper.sleep(minMillis - elapsed);
    }

    private static void requireChallenge(String challenge, String method) {
        if (challenge == null || !CHALLENGE.matcher(challenge).matches() || !"S256".equals(method))
            throw NativeAuthException.invalidRequest("codeChallenge (base64url SHA-256, 43 characters) and codeChallengeMethod S256 are required");
    }

    private static Tokens tokens(TokenSet t) { return new Tokens(t.accessToken(), t.refreshToken(), "Bearer", t.expiresIn(), t.refreshExpiresIn(), t.idToken()); }

    static String newId() {
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    public static String s256(String verifier) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(sha256(verifier.getBytes(StandardCharsets.US_ASCII)));
    }

    static String hash(String s) { return HexFormat.of().formatHex(sha256(s.getBytes(StandardCharsets.UTF_8))); }

    static byte[] sha256(byte[] in) {
        try { return MessageDigest.getInstance("SHA-256").digest(in); } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    /** Claims read from an access token the broker just received from Keycloak over TLS (not a bearer presented by a client, so no signature check here). */
    record Claims(String subject, String tenantId, Set<String> roles) {
        static Claims of(String jwt) {
            try {
                String[] p = jwt.split("\\.");
                Map<?, ?> m = tools.jackson.databind.json.JsonMapper.builder().build().readValue(Base64.getUrlDecoder().decode(p[1]), Map.class);
                Object ra = m.get("realm_access");
                Set<String> roles = new java.util.TreeSet<>();
                if (ra instanceof Map<?, ?> r && r.get("roles") instanceof List<?> l) for (Object o : l) roles.add(String.valueOf(o));
                Object t = m.get("tenant_id");
                return new Claims((String) m.get("sub"), t == null ? null : String.valueOf(t), roles);
            } catch (RuntimeException e) {
                return new Claims(null, null, Set.of());
            }
        }
    }
}
