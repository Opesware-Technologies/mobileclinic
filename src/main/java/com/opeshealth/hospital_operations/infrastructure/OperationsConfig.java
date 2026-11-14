package com.opeshealth.hospital_operations.infrastructure;

import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.hospital_operations.application.OperationsService;
import com.opeshealth.hospital_operations.application.PatientDirectory;
import com.opeshealth.hospital_operations.application.OperationsEvents;
import com.opeshealth.hospital_operations.application.OperationsRepository;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class OperationsConfig {
    /** Tenant audit trail every service built here writes to (D250). */
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.platform.application.AuditRecorder auditRecorder;

    @Bean @ConditionalOnMissingBean Clock operationsClock() { return Clock.systemUTC(); }
    @Bean @ConditionalOnMissingBean(IdempotencyKeys.class) IdempotencyKeys operationsIdempotencyKeys(JdbcTemplate jdbc) { return new JdbcIdempotencyKeys(jdbc); }
    @Bean OperationsRepository operationsRepository(JdbcTemplate jdbc) { return new JdbcOperationsRepository(jdbc); }
    @Bean OperationsEvents operationsEvents(JdbcTemplate jdbc) { return new OutboxOperationsEvents(jdbc); }
    @Bean(name = "operationsPatientDirectory") PatientDirectory operationsPatientDirectory(PatientService patients) { return new PatientAccessPatientDirectory(patients); }

    @Bean
    OperationsService operationsService(TenantScopedTransactions tx, OperationsRepository repo, @Qualifier("operationsPatientDirectory") PatientDirectory dir, OperationsEvents events, IdempotencyKeys idem, Clock clock) {
        return new OperationsService(tx, repo, dir, events, idem, clock).withAudit(auditRecorder);
    }

    @Bean @ConditionalOnMissingBean(com.opeshealth.platform.application.migration.MigrationRuns.class)
    com.opeshealth.platform.application.migration.MigrationRuns migrationRuns(JdbcTemplate jdbc) { return new com.opeshealth.platform.infrastructure.persistence.JdbcMigrationRuns(jdbc); }

    @Bean
    com.opeshealth.hospital_operations.application.OperationsMigrationService operationsMigrationService(TenantScopedTransactions tx, OperationsRepository repo, @Qualifier("operationsPatientDirectory") PatientDirectory dir,
            OperationsEvents events, com.opeshealth.platform.application.migration.MigrationRuns runs, Clock clock) {
        return new com.opeshealth.hospital_operations.application.OperationsMigrationService(tx, repo, dir, events, runs, clock);
    }

    /** Sync handler: the same service joined to the sync batch's transaction (see CallerTransaction). */
    @Bean
    com.opeshealth.platform.application.EntitySyncHandler bookingSyncHandler(OperationsRepository repo, @Qualifier("operationsPatientDirectory") PatientDirectory dir, OperationsEvents events, IdempotencyKeys idem, Clock clock,
                                                                         tools.jackson.databind.json.JsonMapper mapper, JdbcTemplate jdbc) {
        var joined = new com.opeshealth.platform.infrastructure.persistence.CallerTransaction();
        return com.opeshealth.hospital_operations.infrastructure.sync.OperationsSyncHandlers.of(new OperationsService(joined, repo, dir, events, idem, clock).withAudit(auditRecorder), mapper, new com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags(joined, jdbc)).get(0);
    }
}
