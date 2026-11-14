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

    @Bean @ConditionalOnMissingBean(com.opeshealth.platform.application.migration.MigrationRuns.class)
    com.opeshealth.platform.application.migration.MigrationRuns migrationRuns(JdbcTemplate jdbc) { return new com.opeshealth.platform.infrastructure.persistence.JdbcMigrationRuns(jdbc); }

    @Bean
    com.opeshealth.patient_engagement.application.EngagementMigrationService engagementMigrationService(TenantScopedTransactions tx, EngagementRepository repo, @Qualifier("engagementPatientDirectory") PatientDirectory dir,
            EngagementEvents events, com.opeshealth.platform.application.migration.MigrationRuns runs, Clock clock) {
        return new com.opeshealth.patient_engagement.application.EngagementMigrationService(tx, repo, dir, events, runs, clock);
    }

    /** Pass 6E: staff chat messages; POST /api/v1/patient-engagement/migrations/chat-messages. */
    @Bean
    com.opeshealth.patient_engagement.application.ChatMigrationService chatMigrationService(TenantScopedTransactions tx, EngagementRepository repo, EngagementEvents events,
            com.opeshealth.platform.application.migration.MigrationRuns runs) {
        return new com.opeshealth.patient_engagement.application.ChatMigrationService(tx, repo, events, runs);
    }

    @Bean
    EngagementService engagementService(TenantScopedTransactions tx, EngagementRepository repo, @Qualifier("engagementPatientDirectory") PatientDirectory dir, EngagementEvents events, IdempotencyKeys idem, Clock clock) {
        return new EngagementService(tx, repo, dir, events, idem, clock);
    }

    /** Sync handler: the same service joined to the sync batch's transaction (see CallerTransaction). */
    @Bean
    com.opeshealth.platform.application.EntitySyncHandler chatMessageSyncHandler(EngagementRepository repo, @Qualifier("engagementPatientDirectory") PatientDirectory dir, EngagementEvents events, IdempotencyKeys idem, Clock clock,
                                                                                 tools.jackson.databind.json.JsonMapper mapper, org.springframework.jdbc.core.JdbcTemplate jdbc) {
        var joined = new com.opeshealth.platform.infrastructure.persistence.CallerTransaction();
        return com.opeshealth.patient_engagement.infrastructure.sync.EngagementSyncHandlers.of(new EngagementService(joined, repo, dir, events, idem, clock), mapper, new com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags(joined, jdbc)).get(0);
    }
}

