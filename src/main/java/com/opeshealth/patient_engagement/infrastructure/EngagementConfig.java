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
    @org.springframework.beans.factory.annotation.Autowired(required = false) private com.opeshealth.platform.application.AuditRecorder auditRecorder;

    @Bean com.opeshealth.patient_engagement.application.OptOutRepository optOutRepository(JdbcTemplate jdbc) { return new JdbcOptOutRepository(jdbc); }

    @Bean
    com.opeshealth.patient_engagement.application.OptOutService optOutService(TenantScopedTransactions tx, com.opeshealth.patient_engagement.application.OptOutRepository repo, @Qualifier("engagementPatientDirectory") PatientDirectory dir,
            EngagementEvents events, IdempotencyKeys idem, Clock clock) {
        var svc = new com.opeshealth.patient_engagement.application.OptOutService(tx, repo, dir, events, idem, clock);
        return auditRecorder == null ? svc : svc.withAudit(auditRecorder);
    }
    @Bean com.opeshealth.patient_engagement.application.SecureCommsRepository secureCommsRepository(JdbcTemplate jdbc) { return new JdbcSecureCommsRepository(jdbc); }

    @Bean
    com.opeshealth.patient_engagement.application.SecureCommsService secureCommsService(TenantScopedTransactions tx, com.opeshealth.patient_engagement.application.SecureCommsRepository repo, EngagementRepository chat, IdempotencyKeys idem, Clock clock) {
        var svc = new com.opeshealth.patient_engagement.application.SecureCommsService(tx, repo, chat, idem, clock);
        return auditRecorder == null ? svc : svc.withAudit(auditRecorder);
    }
    @Bean @ConditionalOnMissingBean Clock engagementClock() { return Clock.systemUTC(); }
    @Bean @ConditionalOnMissingBean(IdempotencyKeys.class) IdempotencyKeys engagementIdempotencyKeys(JdbcTemplate jdbc) { return new JdbcIdempotencyKeys(jdbc); }
    @Bean EngagementRepository engagementRepository(JdbcTemplate jdbc) { return new JdbcEngagementRepository(jdbc); }
    @Bean com.opeshealth.patient_engagement.application.PortalInboxService portalInboxService(TenantScopedTransactions tx, JdbcTemplate jdbc, com.opeshealth.patient_access.application.PortalService portal,
            EngagementEvents events, IdempotencyKeys idem, Clock clock, org.springframework.beans.factory.ObjectProvider<com.opeshealth.patient_engagement.application.messaging.QuotedItems> quotes) {
        var s = new com.opeshealth.patient_engagement.application.PortalInboxService(tx, new JdbcPortalInboxRepository(jdbc), new PatientAccessPortalLinks(portal), events, idem, clock).withQuotes(quotes.getIfAvailable());
        return auditRecorder == null ? s : s.withAudit(auditRecorder);
    }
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

    @Bean com.opeshealth.patient_engagement.application.DeliveryRepository deliveryRepository(JdbcTemplate jdbc) { return new JdbcDeliveryRepository(jdbc); }

    @Bean
    EngagementService engagementService(TenantScopedTransactions tx, EngagementRepository repo, @Qualifier("engagementPatientDirectory") PatientDirectory dir, EngagementEvents events, IdempotencyKeys idem, Clock clock,
            com.opeshealth.patient_engagement.application.DeliveryRepository delivery, com.opeshealth.patient_engagement.application.OptOutRepository optOuts) {
        return new EngagementService(tx, repo, dir, events, idem, clock, delivery).withOptOuts(optOuts);
    }

    /**
     * D441: provider adapters are supplied by the owner as {@code NotificationProvider} beans (one per channel). None ships, so by default every channel fails closed and dispatches stay queued.
     * Retry policy placeholders (CLINICAL_REVIEW_TODO): opes.notifications.retry.max-attempts / base-seconds / max-seconds.
     */
    @Bean
    com.opeshealth.patient_engagement.application.DeliveryService deliveryService(TenantScopedTransactions tx, com.opeshealth.patient_engagement.application.DeliveryRepository delivery, EngagementRepository repo, EngagementEvents events,
            org.springframework.beans.factory.ObjectProvider<com.opeshealth.patient_engagement.application.NotificationProvider> providers, Clock clock,
            @org.springframework.beans.factory.annotation.Value("${opes.notifications.retry.max-attempts:5}") int maxAttempts,
            @org.springframework.beans.factory.annotation.Value("${opes.notifications.retry.base-seconds:60}") long baseSeconds,
            @org.springframework.beans.factory.annotation.Value("${opes.notifications.retry.max-seconds:3600}") long maxSeconds) {
        var svc = new com.opeshealth.patient_engagement.application.DeliveryService(tx, delivery, repo, events, providers.orderedStream().toList(),
                new com.opeshealth.patient_engagement.domain.Delivery.Policy(maxAttempts, java.time.Duration.ofSeconds(baseSeconds), java.time.Duration.ofSeconds(maxSeconds)), clock);
        return auditRecorder == null ? svc : svc.withAudit(auditRecorder);
    }

    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.jobs.enabled", havingValue = "true")
    com.opeshealth.patient_engagement.application.DeliveryJob notificationDeliveryJob(com.opeshealth.patient_engagement.application.DeliveryService service, com.opeshealth.platform.application.TenantFeatureFlags flags,
            @org.springframework.beans.factory.annotation.Value("${opes.jobs.batch-size:100}") int batchSize) {
        return new com.opeshealth.patient_engagement.application.DeliveryJob(service, ctx -> flags.isEnabled(ctx, "api.patient_engagement"), batchSize);
    }

    /** Sync handler: the same service joined to the sync batch's transaction (see CallerTransaction). */
    @Bean
    com.opeshealth.platform.application.EntitySyncHandler chatMessageSyncHandler(EngagementRepository repo, @Qualifier("engagementPatientDirectory") PatientDirectory dir, EngagementEvents events, IdempotencyKeys idem, Clock clock,
                                                                                 tools.jackson.databind.json.JsonMapper mapper, org.springframework.jdbc.core.JdbcTemplate jdbc) {
        var joined = new com.opeshealth.platform.infrastructure.persistence.CallerTransaction();
        return com.opeshealth.patient_engagement.infrastructure.sync.EngagementSyncHandlers.of(new EngagementService(joined, repo, dir, events, idem, clock), mapper, new com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags(joined, jdbc)).get(0);
    }
}

