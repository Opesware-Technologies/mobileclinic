package com.opeshealth.platform.infrastructure.hardening;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

/**
 * Launch hardening (D310-D319): servlet filters in FRONT of the Spring Security chain so that 401s, preflights and rejected oversize bodies are covered
 * too. Order: correlation id and error containment, CORS, security headers, body size limit, failed-authentication throttle (opt-in), then Security.
 */
@Configuration
@EnableConfigurationProperties({CorsProperties.class, AuthRateLimitProperties.class})
public class HardeningConfig {
    static final int BASE = Ordered.HIGHEST_PRECEDENCE + 10;

    @Bean
    FilterRegistrationBean<ErrorContainmentFilter> errorContainmentFilter() {
        return reg(new ErrorContainmentFilter(), BASE);
    }

    /** No bean content when no origin is configured: cross-origin browsers are then refused by the browser itself (same-origin only). */
    @Bean
    FilterRegistrationBean<CorsFilter> corsAllowListFilter(CorsProperties p) {
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        CorsConfiguration c = toConfiguration(p);
        if (c != null) source.registerCorsConfiguration("/**", c);
        return reg(new CorsFilter(source), BASE + 5);
    }

    @Bean
    FilterRegistrationBean<SecurityHeadersFilter> securityHeadersFilter(@Value("${opes.security.headers.hsts-enabled:false}") boolean hsts) {
        return reg(new SecurityHeadersFilter(hsts), BASE + 10);
    }

    @Bean
    FilterRegistrationBean<RequestSizeLimitFilter> requestSizeLimitFilter(@Value("${opes.http.max-body-bytes:10485760}") long max) {
        return reg(new RequestSizeLimitFilter(max), BASE + 20);
    }

    @Bean
    @ConditionalOnProperty(name = "opes.security.auth-rate-limit.enabled", havingValue = "true")
    FilterRegistrationBean<AuthRateLimitFilter> authRateLimitFilter(AuthRateLimitProperties p, ObjectProvider<Clock> clock) {
        Clock c = clock.getIfAvailable(Clock::systemUTC);
        Duration window = Duration.ofSeconds(p.windowSeconds());
        Duration lockout = Duration.ofSeconds(p.lockoutSeconds());
        return reg(new AuthRateLimitFilter(new AuthFailureLimiter(c, p.maxFailuresPerIp(), window, lockout, p.maxTrackedKeys()),
                new AuthFailureLimiter(c, p.maxFailuresPerCredential(), window, lockout, p.maxTrackedKeys()), p.trustedProxyHops()), BASE + 30);
    }

    private static <T extends jakarta.servlet.Filter> FilterRegistrationBean<T> reg(T f, int order) {
        FilterRegistrationBean<T> r = new FilterRegistrationBean<>(f);
        r.setOrder(order);
        r.addUrlPatterns("/*");
        r.setDispatcherTypes(java.util.EnumSet.of(jakarta.servlet.DispatcherType.REQUEST, jakarta.servlet.DispatcherType.ASYNC, jakarta.servlet.DispatcherType.ERROR));
        return r;
    }

    /** Null when no origin is configured. Exact origins only: a wildcard or pattern is refused at startup, so credentials can never go with '*'. */
    static CorsConfiguration toConfiguration(CorsProperties p) {
        List<String> origins = p.allowedOrigins();
        if (origins.isEmpty()) return null;
        for (String o : origins) {
            if (o.contains("*")) throw new IllegalStateException("opes.cors.allowed-origins must list exact origins; wildcards are not allowed (" + (p.allowCredentials() ? "never with credentials" : "use the exact origin") + ")");
            if (!o.matches("https?://[A-Za-z0-9.-]+(:[0-9]{1,5})?")) throw new IllegalStateException("opes.cors.allowed-origins entry is not an origin (scheme://host[:port], no path): " + o);
        }
        CorsConfiguration c = new CorsConfiguration();
        c.setAllowedOrigins(origins);
        c.setAllowedMethods(p.allowedMethods());
        c.setAllowedHeaders(p.allowedHeaders());
        c.setExposedHeaders(p.exposedHeaders());
        c.setAllowCredentials(p.allowCredentials());
        c.setMaxAge(p.maxAgeSeconds());
        return c;
    }
}
