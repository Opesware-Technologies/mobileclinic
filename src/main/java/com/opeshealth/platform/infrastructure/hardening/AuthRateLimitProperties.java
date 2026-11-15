package com.opeshealth.platform.infrastructure.hardening;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code opes.security.auth-rate-limit.*}. The throttle is only built when enabled=true (the prod overlay turns it on; preflight requires it).
 * Defaults: 20 failures per address and 5 per presented credential inside 300 s lock that key for 300 s; at most 10 000 keys tracked per table.
 * trusted-proxy-hops: how many reverse proxies append to X-Forwarded-For (0 = ignore the header, use the socket peer).
 */
@ConfigurationProperties("opes.security.auth-rate-limit")
public record AuthRateLimitProperties(boolean enabled, Integer maxFailuresPerIp, Integer maxFailuresPerCredential, Integer windowSeconds, Integer lockoutSeconds,
        Integer maxTrackedKeys, Integer trustedProxyHops) {
    public AuthRateLimitProperties {
        maxFailuresPerIp = maxFailuresPerIp == null ? 20 : maxFailuresPerIp;
        maxFailuresPerCredential = maxFailuresPerCredential == null ? 5 : maxFailuresPerCredential;
        windowSeconds = windowSeconds == null ? 300 : windowSeconds;
        lockoutSeconds = lockoutSeconds == null ? 300 : lockoutSeconds;
        maxTrackedKeys = maxTrackedKeys == null ? 10_000 : maxTrackedKeys;
        trustedProxyHops = trustedProxyHops == null ? 0 : trustedProxyHops;
    }
}
