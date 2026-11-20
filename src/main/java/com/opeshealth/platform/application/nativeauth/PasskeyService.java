package com.opeshealth.platform.application.nativeauth;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.application.nativeauth.IdentityProviderPort.IdpUser;
import com.opeshealth.platform.application.nativeauth.NativeAuthService.Flow;
import com.opeshealth.platform.application.nativeauth.NativeAuthService.Step;
import com.opeshealth.platform.application.nativeauth.NativeCredentialStore.Passkey;
import com.opeshealth.platform.domain.TenantContext;
import com.webauthn4j.WebAuthnManager;
import com.webauthn4j.converter.AttestedCredentialDataConverter;
import com.webauthn4j.converter.util.ObjectConverter;
import com.webauthn4j.credential.CredentialRecordImpl;
import com.webauthn4j.data.AuthenticationData;
import com.webauthn4j.data.AuthenticationParameters;
import com.webauthn4j.data.AuthenticationRequest;
import com.webauthn4j.data.AuthenticatorTransport;
import com.webauthn4j.data.PublicKeyCredentialParameters;
import com.webauthn4j.data.PublicKeyCredentialType;
import com.webauthn4j.data.RegistrationData;
import com.webauthn4j.data.RegistrationParameters;
import com.webauthn4j.data.RegistrationRequest;
import com.webauthn4j.data.attestation.authenticator.AttestedCredentialData;
import com.webauthn4j.data.attestation.statement.COSEAlgorithmIdentifier;
import com.webauthn4j.data.attestation.statement.NoneAttestationStatement;
import com.webauthn4j.data.client.Origin;
import com.webauthn4j.data.client.challenge.DefaultChallenge;
import com.webauthn4j.server.ServerProperty;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Passkeys (WebAuthn Level 3 / FIDO2) verified with webauthn4j: registration by a signed-in user (discoverable credential, user verification REQUIRED,
 * attestation "none": the authenticator model is not restricted) and passwordless sign-in (discoverable credential, user verification required, so a
 * passkey satisfies the second factor). Origins: {@code https://<rpId>} (iOS associated domain / web) and {@code android:apk-key-hash:<hash>} per signing key.
 * The signature counter must increase (both zero = authenticator without a counter, allowed); a regression refuses the sign-in (cloned authenticator).
 */
public final class PasskeyService {
    private static final Logger LOG = LoggerFactory.getLogger(PasskeyService.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder D64 = Base64.getUrlDecoder();

    public record PasskeyView(String id, String name, String createdAt, String lastUsedAt, List<String> transports, long version) {}
    public record RegistrationOptions(String registrationId, long expiresIn, Map<String, Object> publicKey) {}
    public record LoginOptions(String flowId, long expiresIn, Map<String, Object> publicKey) {}

    private record PendingRegistration(String tenantId, String subject, byte[] challenge, byte[] userHandle) {}

    private final NativeAuthService auth;
    private final IdentityProviderPort idp;
    private final NativeCredentialStore store;
    private final TenantScopedTransactions tx;
    private final AuditRecorder audit;
    private final Clock clock;
    private final WebAuthnManager webauthn;
    private final AttestedCredentialDataConverter converter;
    private final Set<Origin> origins;
    private final Expiring<PendingRegistration> registrations;

    public PasskeyService(NativeAuthService auth, IdentityProviderPort idp, NativeCredentialStore store, TenantScopedTransactions tx, AuditRecorder audit, Clock clock) {
        this.auth = auth;
        this.idp = idp;
        this.store = store;
        this.tx = tx;
        this.audit = audit;
        this.clock = clock;
        ObjectConverter oc = new ObjectConverter();
        this.webauthn = WebAuthnManager.createNonStrictWebAuthnManager(oc);
        this.converter = new AttestedCredentialDataConverter(oc);
        this.origins = auth.settings().origins().stream().map(Origin::new).collect(Collectors.toCollection(LinkedHashSet::new));
        this.registrations = new Expiring<>(clock, 10_000);
    }

    private NativeAuthSettings s() { return auth.settings(); }

    // ------------------------------------------------------------------------------------------------------------------ registration (signed in)

    public RegistrationOptions registrationOptions(TenantContext ctx) {
        List<Passkey> existing = tx.execute(ctx, () -> store.activePasskeys(ctx.tenantId(), ctx.actorId()));
        if (existing.size() >= s().maxPasskeysPerUser()) throw new Failure(Kind.UNPROCESSABLE, "at most " + s().maxPasskeysPerUser() + " passkeys per account; revoke one first");
        byte[] challenge = random(32);
        byte[] handle = existing.isEmpty() ? NativeAuthService.sha256(("medicabria-user|" + ctx.actorId()).getBytes(StandardCharsets.UTF_8)) : existing.get(0).userHandle();
        String id = NativeAuthService.newId();
        registrations.put(id, new PendingRegistration(ctx.tenantId(), ctx.actorId(), challenge, handle), clock.instant().plus(s().flowTtl()));
        Map<String, Object> pk = new LinkedHashMap<>();
        pk.put("rp", Map.of("id", s().rpId(), "name", s().rpName()));
        String label;
        try { label = idp.bySubject(ctx.actorId()).map(IdpUser::username).orElse("Medicabria user"); } catch (NativeAuthException e) { label = "Medicabria user"; }
        pk.put("user", Map.of("id", B64.encodeToString(handle), "name", label, "displayName", label));
        pk.put("challenge", B64.encodeToString(challenge));
        pk.put("pubKeyCredParams", List.of(Map.of("type", "public-key", "alg", -7), Map.of("type", "public-key", "alg", -257)));
        pk.put("timeout", s().flowTtl().toMillis());
        pk.put("excludeCredentials", existing.stream().map(p -> Map.of("type", "public-key", "id", p.credentialId())).toList());
        pk.put("authenticatorSelection", Map.of("residentKey", "required", "requireResidentKey", true, "userVerification", "required"));
        pk.put("attestation", "none");
        return new RegistrationOptions(id, s().flowTtl().toSeconds(), pk);
    }

    public PasskeyView register(TenantContext ctx, String registrationId, String name, String clientDataJSON, String attestationObject, List<String> transports) {
        String n = name == null ? "" : name.strip();
        if (n.isEmpty() || n.length() > 64) throw new Failure(Kind.INVALID, "name is required (1-64 characters)");
        if (clientDataJSON == null || attestationObject == null) throw new Failure(Kind.INVALID, "credential.response.clientDataJSON and attestationObject are required");
        PendingRegistration p = registrations.take(registrationId);
        if (p == null || !p.tenantId().equals(ctx.tenantId()) || !p.subject().equals(ctx.actorId())) throw new Failure(Kind.NOT_FOUND, "registration not found or expired");
        Set<String> tr = transports == null ? Set.of() : transports.stream().filter(t -> t != null && t.matches("[a-z-]{1,20}")).limit(8).collect(Collectors.toCollection(LinkedHashSet::new));
        RegistrationData data;
        try {
            RegistrationRequest req = new RegistrationRequest(D64.decode(attestationObject), D64.decode(clientDataJSON), tr);
            RegistrationParameters params = new RegistrationParameters(new ServerProperty(origins, s().rpId(), new DefaultChallenge(p.challenge())),
                    List.of(new PublicKeyCredentialParameters(PublicKeyCredentialType.PUBLIC_KEY, COSEAlgorithmIdentifier.ES256),
                            new PublicKeyCredentialParameters(PublicKeyCredentialType.PUBLIC_KEY, COSEAlgorithmIdentifier.RS256)), true, true);
            data = webauthn.verify(req, params);
        } catch (RuntimeException e) {
            LOG.info("native-auth passkey registration refused ({})", e.getClass().getSimpleName());
            throw new Failure(Kind.INVALID, "the passkey could not be verified");
        }
        var authData = data.getAttestationObject().getAuthenticatorData();
        AttestedCredentialData acd = authData.getAttestedCredentialData();
        Instant now = clock.instant();
        Passkey row = new Passkey(ctx.tenantId(), UUID.randomUUID().toString(), ctx.actorId(), B64.encodeToString(acd.getCredentialId()), n, converter.convert(acd),
                p.userHandle(), authData.getSignCount(), authData.isFlagUV(), authData.isFlagBE(), authData.isFlagBS(), List.copyOf(tr), now, null, null, 1);
        try {
            tx.execute(ctx, () -> {
                store.insertPasskey(row);
                audit.record(ctx, null, "UPDATE_RBAC", "native-passkey:" + row.passkeyId(), "Passkey registered for native sign-in");
                return null;
            });
        } catch (org.springframework.dao.DuplicateKeyException e) {
            throw new Failure(Kind.STATE_CONFLICT, "this passkey is already registered");
        }
        return view(row);
    }

    public List<PasskeyView> list(TenantContext ctx) {
        return tx.execute(ctx, () -> store.activePasskeys(ctx.tenantId(), ctx.actorId())).stream().map(PasskeyService::view).toList();
    }

    public void revoke(TenantContext ctx, String passkeyId, Long ifMatch) {
        if (ifMatch == null) throw new Failure(Kind.INVALID, "If-Match (the passkey version) is required");
        if (passkeyId == null || !passkeyId.matches("[0-9a-fA-F-]{36}")) throw new Failure(Kind.NOT_FOUND, "passkey not found");
        tx.execute(ctx, () -> {
            Passkey p = store.passkey(ctx.tenantId(), ctx.actorId(), passkeyId).filter(x -> x.revokedAt() == null).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "passkey not found"));
            if (p.version() != ifMatch) throw new Failure(Kind.VERSION_CONFLICT, "the passkey changed; reload and retry");
            if (!store.revokePasskey(ctx.tenantId(), ctx.actorId(), passkeyId, ifMatch, ctx.actorId(), clock.instant())) throw new Failure(Kind.VERSION_CONFLICT, "the passkey changed; reload and retry");
            audit.record(ctx, null, "UPDATE_RBAC", "native-passkey:" + passkeyId, "Passkey revoked");
            return null;
        });
    }

    // ------------------------------------------------------------------------------------------------------------------ sign-in (public)

    public LoginOptions loginOptions(String codeChallenge, String method, String address) {
        Flow f = auth.startPasskeyFlow(codeChallenge, method, address);
        Map<String, Object> pk = new LinkedHashMap<>();
        pk.put("challenge", B64.encodeToString(f.passkeyChallenge));
        pk.put("rpId", s().rpId());
        pk.put("timeout", s().flowTtl().toMillis());
        pk.put("userVerification", "required");
        pk.put("allowCredentials", List.of());
        return new LoginOptions(f.id, s().flowTtl().toSeconds(), pk);
    }

    public Step login(String flowId, String credentialId, String clientDataJSON, String authenticatorData, String signature, String userHandle, String address) {
        auth.guard().address(address);
        if (credentialId == null || clientDataJSON == null || authenticatorData == null || signature == null || credentialId.length() > 1400)
            throw NativeAuthException.invalidRequest("credential.id and response.clientDataJSON, authenticatorData and signature are required");
        Flow f = auth.flows.take(flowId);   // single use: a replayed or second attempt needs new options
        if (f == null || f.stage != NativeAuthService.Stage.PASSKEY) throw NativeAuthException.flowInvalid();
        auth.guard().checkNotLocked(f.idKey);
        Passkey p = store.passkeyLookup(credentialId).orElse(null);
        if (p == null) { auth.guard().failure(f.idKey); throw NativeAuthException.invalidCredentials(); }
        AuthenticationData data;
        try {
            AttestedCredentialData acd = converter.convert(p.attestedCredentialData());
            CredentialRecordImpl record = new CredentialRecordImpl(new NoneAttestationStatement(), p.uvInitialized(), p.backupEligible(), p.backupState(), p.signCount(), acd,
                    null, null, null, p.transports().stream().map(AuthenticatorTransport::create).collect(Collectors.toSet()));
            byte[] handle = userHandle == null || userHandle.isEmpty() ? null : D64.decode(userHandle);
            if (handle != null && !java.security.MessageDigest.isEqual(handle, p.userHandle())) throw new IllegalArgumentException("user handle mismatch");
            AuthenticationRequest req = new AuthenticationRequest(D64.decode(credentialId), handle, D64.decode(authenticatorData), D64.decode(clientDataJSON), D64.decode(signature));
            AuthenticationParameters params = new AuthenticationParameters(new ServerProperty(origins, s().rpId(), new DefaultChallenge(f.passkeyChallenge)), record, null, true, true);
            data = webauthn.verify(req, params);
        } catch (RuntimeException e) {
            LOG.info("native-auth passkey assertion refused ({})", e.getClass().getSimpleName());
            auth.guard().failure(f.idKey);
            auth.auditLogin(new IdpUser(p.subjectId(), null, p.tenantId(), false), p.tenantId(), "Native in-app sign-in failed: passkey assertion rejected");
            throw NativeAuthException.invalidCredentials();
        }
        long newCount = data.getAuthenticatorData().getSignCount();
        if (!(newCount == 0 && p.signCount() == 0) && newCount <= p.signCount()) {
            auth.auditLogin(new IdpUser(p.subjectId(), null, p.tenantId(), false), p.tenantId(), "Native in-app sign-in refused: passkey signature counter regressed (possible cloned authenticator)");
            throw NativeAuthException.invalidCredentials();
        }
        TenantContext ctx = NativeAuthService.ctx(p.tenantId(), p.subjectId(), Set.of());
        boolean updated = tx.execute(ctx, () -> store.markPasskeyUsed(p.tenantId(), p.passkeyId(), p.signCount(), newCount, clock.instant()));
        if (!updated) throw NativeAuthException.invalidCredentials();   // concurrent use of the same assertion
        IdpUser user = idp.bySubject(p.subjectId()).orElseThrow(NativeAuthException::invalidCredentials);   // disabled in Keycloak => refused
        return auth.completePasskey(f, user, p.tenantId());
    }

    static PasskeyView view(Passkey p) {
        return new PasskeyView(p.passkeyId(), p.name(), p.createdAt().toString(), p.lastUsedAt() == null ? null : p.lastUsedAt().toString(), p.transports(), p.version());
    }

    private static byte[] random(int n) { byte[] b = new byte[n]; RANDOM.nextBytes(b); return b; }
}
