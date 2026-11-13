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
    SecurityFilterChain securityFilterChain(HttpSecurity http, SecurityProperties props) throws Exception {
        ProductionSecurityGuard.check(props);
        http.csrf(AbstractHttpConfigurer::disable);
        if (!props.keycloak()) {
            // Legacy/demo mode until per-tenant cut-over: behaviour unchanged.
            return http.authorizeHttpRequests(a -> a.anyRequest().permitAll()).build();
        }
        JwtAuthenticationConverter conv = new JwtAuthenticationConverter();
        conv.setJwtGrantedAuthoritiesConverter(KeycloakJwtConverter::authorities);
        return http
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/actuator/health/**").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(conv)))
                .addFilterAfter(new TenantContextFilter(), BearerTokenAuthenticationFilter.class)
                .build();
    }

    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.security.step-up-secret")
    StepUpMfaService stepUpMfaService(SecurityProperties p) {
        return new StepUpMfaService(p.stepUpSecret(), Clock.systemUTC(), Duration.ofMinutes(15));
    }
}
