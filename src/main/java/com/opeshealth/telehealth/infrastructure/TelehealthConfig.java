package com.opeshealth.telehealth.infrastructure;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.telehealth.application.IceConfig;
import com.opeshealth.telehealth.application.VideoConsultService;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Wiring for module 47. STUN/TURN URLs and the TURN shared-secret REFERENCE come from configuration (opes.telehealth.*, env OPES_TELEHEALTH_*); the secret
 * itself is never in the repository. With nothing configured no ICE servers are offered.
 */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class TelehealthConfig {
    @Bean @ConditionalOnMissingBean
    IceConfig iceConfig(@Value("${opes.telehealth.stun-urls:}") List<String> stun, @Value("${opes.telehealth.turn-urls:}") List<String> turn,
                        @Value("${opes.telehealth.turn-secret-ref:}") String secretRef, @Value("${opes.telehealth.turn-credential-ttl-seconds:600}") long ttl) {
        return new IceConfig(stun, turn, secretRef, ttl);
    }

    @Bean @ConditionalOnMissingBean
    VideoConsultService videoConsultService(TenantFeatureFlags flags, TenantScopedTransactions tx, JdbcTemplate jdbc, AuditRecorder audit, IceConfig ice,
                                            @Value("${opes.telehealth.join-token-ttl-seconds:300}") long tokenTtlSeconds) {
        return new VideoConsultService(flags, tx, new JdbcVideoStore(jdbc), audit, ice, Duration.ofSeconds(tokenTtlSeconds));
    }
}
