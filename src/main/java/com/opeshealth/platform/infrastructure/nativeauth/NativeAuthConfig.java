package com.opeshealth.platform.infrastructure.nativeauth;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.nativeauth.AttemptGuard;
import com.opeshealth.platform.application.nativeauth.IdentityProviderPort;
import com.opeshealth.platform.application.nativeauth.NativeAuthService;
import com.opeshealth.platform.application.nativeauth.NativeAuthSettings;
import com.opeshealth.platform.application.nativeauth.NativeCredentialStore;
import com.opeshealth.platform.application.nativeauth.PasskeyService;
import com.opeshealth.platform.application.nativeauth.SecretBox;
import com.opeshealth.platform.application.nativeauth.StaffIdResolver;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Native in-app sign-in broker (flag {@code opes.native-auth.enabled}, default OFF: no route exists). Secrets come from the environment only:
 * OPES_NATIVE_BROKER_SECRET, OPES_NATIVE_VERIFY_SECRET (Keycloak confidential clients) and OPES_NATIVE_TOTP_KEY (base64 of 32 random bytes, AES-256-GCM
 * key of app-enrolled TOTP seeds). The app holds none of them. See config/keycloak/README.md "Native in-app sign-in".
 */
@Configuration
@ConditionalOnExpression("'${opes.api.v1.enabled:false}' == 'true' and '${opes.native-auth.enabled:false}' == 'true'")
public class NativeAuthConfig {

    @Bean
    NativeAuthSettings nativeAuthSettings(@Value("${opes.native-auth.flow-ttl-seconds:300}") long flowTtl, @Value("${opes.native-auth.code-ttl-seconds:60}") long codeTtl,
            @Value("${opes.native-auth.max-attempts-per-flow:5}") int maxAttempts, @Value("${opes.native-auth.min-start-ms:1200}") long minStart,
            @Value("${opes.native-auth.min-verify-ms:1500}") long minVerify, @Value("${opes.native-auth.default-country-code:237}") String cc,
            @Value("${opes.native-auth.second-factor-for-staff:true}") boolean secondFactor, @Value("${opes.native-auth.totp-issuer:Medicabria}") String issuer,
            @Value("${opes.native-auth.webauthn.rp-id:medicabria.com}") String rpId, @Value("${opes.native-auth.webauthn.rp-name:Medicabria}") String rpName,
            @Value("${opes.native-auth.webauthn.android-apk-key-hashes:}") String apkHashes, @Value("${opes.native-auth.webauthn.extra-origins:}") String extraOrigins,
            @Value("${opes.native-auth.webauthn.max-passkeys-per-user:10}") int maxPasskeys) {
        Set<String> origins = new LinkedHashSet<>();
        origins.add("https://" + rpId);
        for (String h : apkHashes.split(",")) {
            String v = h.strip();
            if (v.isEmpty()) continue;
            if (!v.matches("[A-Za-z0-9_-]{43}")) throw new IllegalStateException("opes.native-auth.webauthn.android-apk-key-hashes: base64url SHA-256 of the signing certificate expected");
            origins.add("android:apk-key-hash:" + v);
        }
        Arrays.stream(extraOrigins.split(",")).map(String::strip).filter(o -> o.startsWith("https://")).forEach(origins::add);
        return new NativeAuthSettings(Duration.ofSeconds(flowTtl), Duration.ofSeconds(codeTtl), maxAttempts, minStart, minVerify, cc, secondFactor, issuer, rpId, rpName,
                origins, maxPasskeys);
    }

    @Bean
    @ConditionalOnMissingBean(IdentityProviderPort.class)
    IdentityProviderPort keycloakNativeBroker(@Value("${opes.native-auth.keycloak.base-url:}") String baseUrl, @Value("${opes.native-auth.keycloak.realm:opes}") String realm,
            @Value("${opes.native-auth.keycloak.broker-client-id:medicabria-native-broker}") String brokerId, @Value("${OPES_NATIVE_BROKER_SECRET:}") String brokerSecret,
            @Value("${opes.native-auth.keycloak.verify-client-id:medicabria-native-verify}") String verifyId, @Value("${OPES_NATIVE_VERIFY_SECRET:}") String verifySecret,
            @Value("${opes.native-auth.keycloak.scope:openid}") String scope, @Value("${opes.native-auth.keycloak.timeout-ms:5000}") long timeout,
            ObjectProvider<Clock> clock, ObjectProvider<StaffIdResolver> staffIds) {
        return new KeycloakNativeBroker(new KeycloakNativeBroker.Settings(baseUrl, realm, brokerId, brokerSecret, verifyId, verifySecret, scope, Duration.ofMillis(timeout)),
                HttpClient.newBuilder().connectTimeout(Duration.ofMillis(timeout)).followRedirects(HttpClient.Redirect.NEVER).build(),
                clock.getIfAvailable(Clock::systemUTC), staffIds.getIfAvailable());
    }

    @Bean
    NativeAuthService nativeAuthService(IdentityProviderPort idp, JdbcTemplate jdbc, PlatformTransactionManager tm, TenantScopedTransactions tx, AuditRecorder audit,
            NativeAuthSettings settings, ObjectProvider<Clock> clock, @Value("${OPES_NATIVE_TOTP_KEY:}") String totpKey,
            @Value("${opes.security.auth-rate-limit.native-per-minute:30}") int perMinute) {
        if (totpKey.isBlank()) throw new IllegalStateException("OPES_NATIVE_TOTP_KEY (base64 of 32 random bytes) is required when native sign-in is enabled");
        Clock c = clock.getIfAvailable(Clock::systemUTC);
        AttemptGuard.Limits d = AttemptGuard.Limits.defaults();
        AttemptGuard.Sleeper sleeper = ms -> { try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } };
        return new NativeAuthService(idp, new JdbcNativeCredentialStore(jdbc, tm), tx, audit,
                new AttemptGuard(new AttemptGuard.Limits(perMinute, d.perIdentifierPerWindow(), d.failuresBeforeLock(), d.windowSeconds(), d.baseDelayMillis(), d.maxDelayMillis()), c, sleeper),
                new SecretBox(Base64.getDecoder().decode(totpKey.strip())), settings, c, sleeper);
    }

    @Bean
    PasskeyService passkeyService(NativeAuthService auth, IdentityProviderPort idp, JdbcTemplate jdbc, PlatformTransactionManager tm, TenantScopedTransactions tx,
            AuditRecorder audit, ObjectProvider<Clock> clock) {
        return new PasskeyService(auth, idp, new JdbcNativeCredentialStore(jdbc, tm), tx, audit, clock.getIfAvailable(Clock::systemUTC));
    }
}
