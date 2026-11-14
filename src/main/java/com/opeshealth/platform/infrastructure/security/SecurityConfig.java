package com.opeshealth.platform.infrastructure.security;

import com.opeshealth.platform.application.StepUpMfaService;
import java.time.Clock;
import java.time.Duration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableConfigurationProperties(SecurityProperties.class)
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, SecurityProperties props,
            org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.ApiKeyGateway> apiKeys,
            org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.OpesMetrics> metrics) throws Exception {
        ProductionSecurityGuard.check(props);
        http.csrf(AbstractHttpConfigurer::disable);
        if (!props.jwt()) {
            // Legacy/demo mode until per-tenant cut-over: behaviour unchanged.
            return http.authorizeHttpRequests(a -> a.anyRequest().permitAll()).build();
        }
        JwtAuthenticationConverter conv = new JwtAuthenticationConverter();
        conv.setJwtGrantedAuthoritiesConverter(props.firebase() ? FirebaseJwtConverter::authorities : KeycloakJwtConverter::authorities);
        http
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/actuator/health/**").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(conv)))
                .addFilterAfter(props.firebase() ? new TenantContextFilter(FirebaseJwtConverter::toContext) : new TenantContextFilter(), BearerTokenAuthenticationFilter.class);
        // API keys (flag opes.api-keys.enabled, default OFF): an extra, independent path that only handles "Authorization: ApiKey ...".
        // The bearer/JWT chain above is unchanged and runs for everything else.
        com.opeshealth.platform.application.ApiKeyGateway gateway = apiKeys.getIfAvailable();
        if (gateway != null) http.addFilterBefore(new ApiKeyAuthenticationFilter(gateway, metrics.getIfAvailable(() -> com.opeshealth.platform.application.OpesMetrics.NOOP)), BearerTokenAuthenticationFilter.class);
        return http.build();
    }

    /** Firebase mode only (D230): the decoder that verifies Firebase ID tokens; keycloak mode keeps Spring's property-configured decoder. */
    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.security.mode", havingValue = "firebase")
    org.springframework.security.oauth2.jwt.JwtDecoder firebaseJwtDecoder(SecurityProperties p) {
        return FirebaseTokens.decoder(p.firebaseProjectId(), p.firebaseJwksUri(), Clock.systemUTC());
    }

    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.security.step-up-secret")
    StepUpMfaService stepUpMfaService(SecurityProperties p) {
        return new StepUpMfaService(p.stepUpSecret(), Clock.systemUTC(), Duration.ofMinutes(15));
    }
}
