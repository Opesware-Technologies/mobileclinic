package com.opeshealth.platform.application.nativeauth;

import java.util.Optional;

/**
 * The identity provider seen by the native sign-in broker (Keycloak in production, a stub in tests). Every call is made server-side with the
 * CONFIDENTIAL broker client; the app never sees a client secret. Implementations never log passwords, codes or tokens.
 */
public interface IdentityProviderPort {
    /** A resolved account. {@code tenantId} is the user attribute tenant_id (null when not set: such a user cannot use the API anyway). */
    record IdpUser(String subject, String username, String tenantId, boolean otpConfigured) {}

    record TokenSet(String accessToken, String refreshToken, String idToken, long expiresIn, long refreshExpiresIn) {}

    enum Outcome { OK, INVALID, UNAVAILABLE }

    record Grant(Outcome outcome, TokenSet tokens) {
        public static Grant ok(TokenSet t) { return new Grant(Outcome.OK, t); }
        public static final Grant INVALID = new Grant(Outcome.INVALID, null);
        public static final Grant UNAVAILABLE = new Grant(Outcome.UNAVAILABLE, null);
    }

    /** Exactly one ENABLED account matching the identifier, else empty. Throws {@link NativeAuthException} 503 when the provider is unreachable. */
    Optional<IdpUser> find(Identifier id);

    /** Same, with the clinic (tenant) code typed at sign-in: required to resolve a staff ID, which is unique per tenant only. */
    default Optional<IdpUser> find(Identifier id, String tenantHint) { return find(id); }

    /** The account by subject (passkey sign-in, enrolment status); empty when unknown or disabled. */
    Optional<IdpUser> bySubject(String subject);

    /** Password check only (the verifier client: direct grant with username + password and NO OTP step); the session it creates is ended at once. */
    Outcome verifyPassword(String username, char[] password);

    /** Direct grant on the broker client (flow opes-native-direct-grant bound to this client only: username, password, OTP for staff and for users with one). */
    Grant passwordGrant(String username, char[] password, String totp);

    /**
     * Same Keycloak round trips as a {@link #find} hit followed by its credential read, for an identifier that matched nothing (response-time
     * equalisation). There is deliberately NO impersonation / token-exchange call: the broker can only obtain tokens through Keycloak's own
     * direct-grant flow, i.e. with the user's password (and OTP where the flow demands it).
     */
    default void decoyLookup() {}

    /** Refresh of a broker session (rotation; Keycloak rejects tokens of other clients). */
    Grant refresh(String refreshToken);

    void logout(String refreshToken);
}
