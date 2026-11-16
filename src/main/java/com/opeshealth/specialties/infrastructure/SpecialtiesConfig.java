package com.opeshealth.specialties.infrastructure;

import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.specialties.application.PatientDirectory;
import com.opeshealth.specialties.application.ProgramsService;
import com.opeshealth.specialties.application.SpecialtiesEvents;
import com.opeshealth.specialties.application.SpecialtiesRepository;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class SpecialtiesConfig {
    /** Tenant audit trail every service built here writes to (D250). */
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.platform.application.AuditRecorder auditRecorder;

    @Bean @ConditionalOnMissingBean Clock specialtiesClock() { return Clock.systemUTC(); }
    @Bean @ConditionalOnMissingBean(IdempotencyKeys.class) IdempotencyKeys specialtiesIdempotencyKeys(JdbcTemplate jdbc) { return new JdbcIdempotencyKeys(jdbc); }
    @Bean SpecialtiesRepository specialtiesRepository(JdbcTemplate jdbc) { return new JdbcSpecialtiesRepository(jdbc); }
    @Bean SpecialtiesEvents specialtiesEvents(JdbcTemplate jdbc) { return new OutboxSpecialtiesEvents(jdbc); }
    @Bean(name = "specialtiesPatientDirectory") PatientDirectory specialtiesPatientDirectory(PatientService patients) { return new PatientAccessPatientDirectory(patients); }

    @Bean
    ProgramsService programsService(TenantScopedTransactions tx, SpecialtiesRepository repo, @Qualifier("specialtiesPatientDirectory") PatientDirectory dir, SpecialtiesEvents events, IdempotencyKeys idem, Clock clock) {
        return new ProgramsService(tx, repo, dir, events, idem, clock).withAudit(auditRecorder);
    }

    @Bean @ConditionalOnMissingBean(com.opeshealth.platform.application.migration.MigrationRuns.class)
    com.opeshealth.platform.application.migration.MigrationRuns specialtiesMigrationRuns(JdbcTemplate jdbc) { return new com.opeshealth.platform.infrastructure.persistence.JdbcMigrationRuns(jdbc); }

    @Bean
    com.opeshealth.specialties.application.ProgramsMigrationService programsMigrationService(TenantScopedTransactions tx, SpecialtiesRepository repo, @Qualifier("specialtiesPatientDirectory") PatientDirectory dir,
            SpecialtiesEvents events, com.opeshealth.platform.application.migration.MigrationRuns runs, Clock clock) {
        return new com.opeshealth.specialties.application.ProgramsMigrationService(tx, repo, dir, events, runs, clock);
    }

    private java.util.List<com.opeshealth.platform.application.EntitySyncHandler> syncSet(SpecialtiesRepository repo, PatientDirectory dir, SpecialtiesEvents events, IdempotencyKeys idem, Clock clock,
                                                                                             tools.jackson.databind.json.JsonMapper mapper, org.springframework.jdbc.core.JdbcTemplate jdbc) {
        var joined = new com.opeshealth.platform.infrastructure.persistence.CallerTransaction();
        return com.opeshealth.specialties.infrastructure.sync.SpecialtiesSyncHandlers.of(new ProgramsService(joined, repo, dir, events, idem, clock).withAudit(auditRecorder), mapper, new com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags(joined, jdbc));
    }

    @Bean com.opeshealth.platform.application.EntitySyncHandler pregnancySyncHandler(SpecialtiesRepository repo, @Qualifier("specialtiesPatientDirectory") PatientDirectory dir, SpecialtiesEvents events, IdempotencyKeys idem, Clock clock,
                                                                                    tools.jackson.databind.json.JsonMapper mapper, org.springframework.jdbc.core.JdbcTemplate jdbc) { return syncSet(repo, dir, events, idem, clock, mapper, jdbc).get(0); }

    @Bean com.opeshealth.platform.application.EntitySyncHandler hivSyncHandler(SpecialtiesRepository repo, @Qualifier("specialtiesPatientDirectory") PatientDirectory dir, SpecialtiesEvents events, IdempotencyKeys idem, Clock clock,
                                                                              tools.jackson.databind.json.JsonMapper mapper, org.springframework.jdbc.core.JdbcTemplate jdbc) { return syncSet(repo, dir, events, idem, clock, mapper, jdbc).get(1); }

    // ---- TB DOTS (D480-D482) ----------------------------------------------------------------------------------------------------
    @Bean com.opeshealth.specialties.application.TbDotsRepository tbDotsRepository(JdbcTemplate jdbc) { return new JdbcTbDotsRepository(jdbc); }

    @Bean
    com.opeshealth.specialties.application.TbDotsService tbDotsService(TenantScopedTransactions tx, com.opeshealth.specialties.application.TbDotsRepository repo, @Qualifier("specialtiesPatientDirectory") PatientDirectory dir, SpecialtiesEvents events, IdempotencyKeys idem, Clock clock,
            org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.RulePolicies> policies) {
        return new com.opeshealth.specialties.application.TbDotsService(tx, repo, dir, events, idem, clock).withAudit(auditRecorder)
                .withRulePolicies(policies.getIfAvailable(() -> com.opeshealth.platform.application.RulePolicies.LEGACY));
    }

    @Bean
    com.opeshealth.specialties.application.TbDotsMigrationService tbDotsMigrationService(TenantScopedTransactions tx, com.opeshealth.specialties.application.TbDotsRepository repo, @Qualifier("specialtiesPatientDirectory") PatientDirectory dir,
            SpecialtiesEvents events, com.opeshealth.platform.application.migration.MigrationRuns runs, Clock clock) {
        return new com.opeshealth.specialties.application.TbDotsMigrationService(tx, repo, dir, events, runs, clock);
    }

    @Bean com.opeshealth.platform.application.EntitySyncHandler tbDotsSyncHandler(com.opeshealth.specialties.application.TbDotsRepository repo, @Qualifier("specialtiesPatientDirectory") PatientDirectory dir, SpecialtiesEvents events, IdempotencyKeys idem, Clock clock,
                                                                                tools.jackson.databind.json.JsonMapper mapper, org.springframework.jdbc.core.JdbcTemplate jdbc) {
        var joined = new com.opeshealth.platform.infrastructure.persistence.CallerTransaction();
        return new com.opeshealth.specialties.infrastructure.sync.TbDotsSyncHandler(new com.opeshealth.specialties.application.TbDotsService(joined, repo, dir, events, idem, clock), mapper, new com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags(joined, jdbc));
    }
}
