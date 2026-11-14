package com.opeshealth.patient_engagement.infrastructure;

import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.patient_engagement.application.EngagementService;
import com.opeshealth.patient_engagement.application.PatientDirectory;
import com.opeshealth.patient_engagement.application.EngagementEvents;
import com.opeshealth.patient_engagement.application.EngagementRepository;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class EngagementConfig {
    @Bean @ConditionalOnMissingBean Clock engagementClock() { return Clock.systemUTC(); }
    @Bean @ConditionalOnMissingBean(IdempotencyKeys.class) IdempotencyKeys engagementIdempotencyKeys(JdbcTemplate jdbc) { return new JdbcIdempotencyKeys(jdbc); }
    @Bean EngagementRepository engagementRepository(JdbcTemplate jdbc) { return new JdbcEngagementRepository(jdbc); }
    @Bean EngagementEvents engagementEvents(JdbcTemplate jdbc) { return new OutboxEngagementEvents(jdbc); }
    @Bean(name = "engagementPatientDirectory") PatientDirectory engagementPatientDirectory(PatientService patients) { return new PatientAccessPatientDirectory(patients); }

    @Bean
    EngagementService engagementService(TenantScopedTransactions tx, EngagementRepository repo, @Qualifier("engagementPatientDirectory") PatientDirectory dir, EngagementEvents events, IdempotencyKeys idem, Clock clock) {
        return new EngagementService(tx, repo, dir, events, idem, clock);
    }
}

