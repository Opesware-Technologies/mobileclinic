package com.opeshealth.platform.application.nativeauth;

import java.time.Duration;
import java.util.Set;

/**
 * Configuration of the native sign-in broker. {@code minStartMillis} / {@code minVerifyMillis} are response-time floors that keep known and unknown
 * accounts indistinguishable by timing. {@code secondFactorForStaff}: every role other than patient must pass a second factor (realm rule of the
 * opes-browser flow, applied to the app too): only a Keycloak OTP counts; a staff user without one is refused (second_factor_required) and keeps the
 * CONFIGURE_TOTP required action, never enrolled with the password alone. Floors must stay above the 99th percentile of the Keycloak calls they mask.
 */
public record NativeAuthSettings(Duration flowTtl, Duration codeTtl, int maxAttemptsPerFlow, long minStartMillis, long minVerifyMillis, String defaultCountryCode,
                                 boolean secondFactorForStaff, String issuer, String rpId, String rpName, Set<String> origins, int maxPasskeysPerUser) {
    public NativeAuthSettings {
        if (flowTtl == null || flowTtl.isNegative() || flowTtl.compareTo(Duration.ofMinutes(5)) > 0) throw new IllegalStateException("native-auth flow lifetime must be <= 5 minutes");
        if (codeTtl == null || codeTtl.compareTo(Duration.ofMinutes(2)) > 0) throw new IllegalStateException("native-auth code lifetime must be <= 2 minutes");
        if (rpId == null || rpId.isBlank()) throw new IllegalStateException("opes.native-auth.webauthn.rp-id is required");
        if (origins == null || origins.isEmpty()) throw new IllegalStateException("opes.native-auth.webauthn origins are required");
    }
}
