package com.opeshealth.inpatient_acute.infrastructure;

import com.opeshealth.inpatient_acute.application.InpatientEvents;
import com.opeshealth.inpatient_acute.application.InpatientRepository;
import com.opeshealth.inpatient_acute.application.InpatientService;
import com.opeshealth.inpatient_acute.application.PatientDirectory;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class InpatientConfig {
    /** Tenant audit trail every service built here writes to (D250). */
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.platform.application.AuditRecorder auditRecorder;

    /** Plan limits of the calling tenant (D360-D369). */
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.platform.application.EntitlementLimits entitlementLimits;

    @Bean @ConditionalOnMissingBean Clock inpatientClock() { return Clock.systemUTC(); }
    @Bean @ConditionalOnMissingBean(IdempotencyKeys.class) IdempotencyKeys inpatientIdempotencyKeys(JdbcTemplate jdbc) { return new JdbcIdempotencyKeys(jdbc); }
    @Bean
    com.opeshealth.inpatient_acute.application.News2Service news2Service(TenantScopedTransactions tx, JdbcTemplate jdbc, Clock clock, com.opeshealth.platform.application.ClinicalGates gates,
            org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.RulePolicies> policies) {
        return new com.opeshealth.inpatient_acute.application.News2Service(tx, new JdbcNews2LevelRepository(jdbc), clock).withGates(gates).withAudit(auditRecorder)
                .withRulePolicies(policies.getIfAvailable(() -> com.opeshealth.platform.application.RulePolicies.LEGACY));
    }

    /** NEWS2 bands and cut-offs as configurable, versioned data (D1205). */
    @Bean
    com.opeshealth.platform.application.RuleFamilyDefinition news2RuleFamily() { return new com.opeshealth.inpatient_acute.application.News2RulePolicy(); }

    @Bean InpatientRepository inpatientRepository(JdbcTemplate jdbc) { return new JdbcInpatientRepository(jdbc); }
    @Bean InpatientEvents inpatientEvents(JdbcTemplate jdbc) { return new OutboxInpatientEvents(jdbc); }
    @Bean(name = "inpatientPatientDirectory") PatientDirectory inpatientPatientDirectory(PatientService patients) { return new PatientAccessPatientDirectory(patients); }

    @Bean
    InpatientService inpatientService(TenantScopedTransactions tx, InpatientRepository repo, @Qualifier("inpatientPatientDirectory") PatientDirectory dir, InpatientEvents events, IdempotencyKeys idem, Clock clock) {
        return new InpatientService(tx, repo, dir, events, idem, clock).withAudit(auditRecorder).withEntitlements(entitlementLimits);
    }

    @Bean @ConditionalOnMissingBean(com.opeshealth.platform.application.migration.MigrationRuns.class)
    com.opeshealth.platform.application.migration.MigrationRuns inpatientMigrationRuns(JdbcTemplate jdbc) { return new com.opeshealth.platform.infrastructure.persistence.JdbcMigrationRuns(jdbc); }

    @Bean
    com.opeshealth.inpatient_acute.application.InpatientMigrationService inpatientMigrationService(TenantScopedTransactions tx, InpatientRepository repo, @Qualifier("inpatientPatientDirectory") PatientDirectory dir,
            InpatientEvents events, com.opeshealth.platform.application.migration.MigrationRuns runs, Clock clock) {
        return new com.opeshealth.inpatient_acute.application.InpatientMigrationService(tx, repo, dir, events, runs, clock);
    }

    /** Sync handler: the same service joined to the sync batch's transaction (see CallerTransaction). */
    @Bean
    com.opeshealth.platform.application.EntitySyncHandler nursingNoteSyncHandler(InpatientRepository repo, @Qualifier("inpatientPatientDirectory") PatientDirectory dir, InpatientEvents events, IdempotencyKeys idem, Clock clock,
                                                                             tools.jackson.databind.json.JsonMapper mapper, JdbcTemplate jdbc) {
        var joined = new com.opeshealth.platform.infrastructure.persistence.CallerTransaction();
        return com.opeshealth.inpatient_acute.infrastructure.sync.InpatientSyncHandlers.of(new InpatientService(joined, repo, dir, events, idem, clock).withAudit(auditRecorder), mapper, new com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags(joined, jdbc)).get(0);
    }

    /** Admission sync handler (D122), joined to the sync batch's transaction; gated by api.inpatient_acute. */
    @Bean
    com.opeshealth.platform.application.EntitySyncHandler admissionSyncHandler(InpatientRepository repo, @Qualifier("inpatientPatientDirectory") PatientDirectory dir, InpatientEvents events, IdempotencyKeys idem, Clock clock,
                                                                               tools.jackson.databind.json.JsonMapper mapper, JdbcTemplate jdbc) {
        var joined = new com.opeshealth.platform.infrastructure.persistence.CallerTransaction();
        return com.opeshealth.inpatient_acute.infrastructure.sync.InpatientSyncHandlers.admission(new InpatientService(joined, repo, dir, events, idem, clock).withAudit(auditRecorder), mapper, new com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags(joined, jdbc));
    }
}
