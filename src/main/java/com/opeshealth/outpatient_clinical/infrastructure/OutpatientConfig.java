package com.opeshealth.outpatient_clinical.infrastructure;

import com.opeshealth.outpatient_clinical.application.EncounterService;
import com.opeshealth.outpatient_clinical.application.ConsultRepository;
import com.opeshealth.outpatient_clinical.application.FollowUpService;
import com.opeshealth.outpatient_clinical.application.RemoteConsultService;
import com.opeshealth.outpatient_clinical.application.OutpatientEvents;
import com.opeshealth.outpatient_clinical.application.OutpatientRepository;
import com.opeshealth.outpatient_clinical.application.PatientDirectory;
import com.opeshealth.outpatient_clinical.application.TriageService;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class OutpatientConfig {
    /** Tenant audit trail every service built here writes to (D250). */
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.platform.application.AuditRecorder auditRecorder;

    @Bean @ConditionalOnMissingBean Clock outpatientClock() { return Clock.systemUTC(); }
    @Bean @ConditionalOnMissingBean(IdempotencyKeys.class) IdempotencyKeys idempotencyKeys(JdbcTemplate jdbc) { return new JdbcIdempotencyKeys(jdbc); }
    @Bean @ConditionalOnMissingBean(com.opeshealth.platform.application.migration.MigrationRuns.class)
    com.opeshealth.platform.application.migration.MigrationRuns migrationRuns(JdbcTemplate jdbc) { return new com.opeshealth.platform.infrastructure.persistence.JdbcMigrationRuns(jdbc); }

    @Bean
    com.opeshealth.outpatient_clinical.application.OutpatientMigrationService outpatientMigrationService(TenantScopedTransactions tx, OutpatientRepository repo,
            @org.springframework.beans.factory.annotation.Qualifier("outpatientPatientDirectory") PatientDirectory dir, OutpatientEvents events,
            com.opeshealth.platform.application.migration.MigrationRuns runs, Clock clock) {
        return new com.opeshealth.outpatient_clinical.application.OutpatientMigrationService(tx, repo, dir, events, runs, clock);
    }

    @Bean
    com.opeshealth.outpatient_clinical.application.RemoteConsultMigrationService remoteConsultMigrationService(TenantScopedTransactions tx, ConsultRepository consults, OutpatientRepository repo,
            @org.springframework.beans.factory.annotation.Qualifier("outpatientPatientDirectory") PatientDirectory dir, OutpatientEvents events,
            com.opeshealth.platform.application.migration.MigrationRuns runs) {
        return new com.opeshealth.outpatient_clinical.application.RemoteConsultMigrationService(tx, consults, repo, dir, events, runs);
    }

    @Bean
    com.opeshealth.outpatient_clinical.application.ReferralService referralService(com.opeshealth.platform.application.TenantScopedTransactions tx, JdbcTemplate jdbc,
            @org.springframework.beans.factory.annotation.Qualifier("outpatientPatientDirectory") PatientDirectory dir, IdempotencyKeys idem, Clock clock) {
        return new com.opeshealth.outpatient_clinical.application.ReferralService(tx, jdbc, dir, idem, clock).withAudit(auditRecorder);
    }

    @Bean com.opeshealth.outpatient_clinical.application.ClinicalScoreService clinicalScoreService(com.opeshealth.platform.application.ClinicalGates gates) {
        return new com.opeshealth.outpatient_clinical.application.ClinicalScoreService(gates);
    }

    @Bean OutpatientRepository outpatientRepository(JdbcTemplate jdbc) { return new JdbcOutpatientRepository(jdbc); }
    @Bean OutpatientEvents outpatientEvents(JdbcTemplate jdbc) { return new OutboxOutpatientEvents(jdbc); }
    @Bean(name = "outpatientPatientDirectory") PatientDirectory patientDirectory(PatientService patients) { return new PatientAccessPatientDirectory(patients); }

    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.platform.application.W3Gates w3Gates;

    @Bean com.opeshealth.outpatient_clinical.application.W3OutpatientRepository w3OutpatientRepository(JdbcTemplate jdbc) { return new JdbcW3OutpatientRepository(jdbc); }

    @Bean
    com.opeshealth.outpatient_clinical.application.ConsultationControlsService consultationControlsService(TenantScopedTransactions tx, OutpatientRepository repo,
            com.opeshealth.outpatient_clinical.application.W3OutpatientRepository w3, IdempotencyKeys idem, Clock clock,
            com.opeshealth.platform.application.access.ClinicalAccessPolicy access) {
        return new com.opeshealth.outpatient_clinical.application.ConsultationControlsService(tx, repo, w3, idem, w3Gates, clock).withAudit(auditRecorder).withClinicalAccess(access);
    }

    /** The triage score as configurable, versioned data (D1200). */
    @Bean
    com.opeshealth.platform.application.RuleFamilyDefinition triageRuleFamily() { return new com.opeshealth.outpatient_clinical.application.TriageRulePolicy(); }

    @Bean
    com.opeshealth.platform.application.RuleFamilyDefinition cdsRuleFamily() { return new com.opeshealth.outpatient_clinical.application.CdsRulePolicy(); }

    @Bean
    TriageService triageService(TenantScopedTransactions tx, OutpatientRepository repo, PatientDirectory dir, OutpatientEvents events, IdempotencyKeys idem, Clock clock,
            com.opeshealth.platform.application.ClinicalGates gates, org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.RulePolicies> policies,
            org.springframework.beans.factory.ObjectProvider<com.opeshealth.inpatient_acute.application.News2Service> news2,
            com.opeshealth.platform.application.access.ClinicalAccessPolicy access) {
        var n2 = news2.getIfAvailable();                                  // C-10: NEWS2 on every triage vitals save (inpatient-acute's rule policy, gate and escalation levels)
        return new TriageService(tx, repo, dir, events, idem, clock).withAudit(auditRecorder).withGates(gates).withClinicalAccess(access)
                .withRulePolicies(policies.getIfAvailable(() -> com.opeshealth.platform.application.RulePolicies.LEGACY))
                .withEarlyWarning(n2 == null ? com.opeshealth.outpatient_clinical.application.EarlyWarningScores.NONE : new News2EarlyWarningScores(n2));
    }

    @Bean
    EncounterService encounterService(TenantScopedTransactions tx, OutpatientRepository repo, PatientDirectory dir, OutpatientEvents events, IdempotencyKeys idem, Clock clock,
                                      com.opeshealth.outpatient_clinical.application.ConsultationControlsService controls,
                                      com.opeshealth.platform.application.access.ClinicalAccessPolicy access) {
        return new EncounterService(tx, repo, dir, events, idem, clock).withAudit(auditRecorder).withControls(controls).withClinicalAccess(access);
    }

    @Bean ConsultRepository consultRepository(JdbcTemplate jdbc) { return new JdbcConsultRepository(jdbc); }

    @Bean
    RemoteConsultService remoteConsultService(TenantScopedTransactions tx, ConsultRepository consults, OutpatientRepository repo, PatientDirectory dir, OutpatientEvents events, IdempotencyKeys idem, Clock clock) {
        return new RemoteConsultService(tx, consults, repo, dir, events, idem, clock);
    }

    @Bean
    FollowUpService followUpService(TenantScopedTransactions tx, OutpatientRepository repo, PatientDirectory dir, OutpatientEvents events, Clock clock) {
        return new FollowUpService(tx, repo, dir, events, clock).withGates(w3Gates);
    }

    /** Sync handlers run inside the sync batch's transaction: same services, but joined to the caller's transaction (see CallerTransaction). One bean per entity (SyncService collects EntitySyncHandler beans). */
    private java.util.List<com.opeshealth.platform.application.EntitySyncHandler> syncSet(OutpatientRepository repo, PatientDirectory dir, OutpatientEvents events, IdempotencyKeys idem, Clock clock,
                                                                                                tools.jackson.databind.json.JsonMapper mapper, org.springframework.jdbc.core.JdbcTemplate jdbc) {
        var joined = new com.opeshealth.platform.infrastructure.persistence.CallerTransaction();
        return com.opeshealth.outpatient_clinical.infrastructure.sync.OutpatientSyncHandlers.of(new TriageService(joined, repo, dir, events, idem, clock).withAudit(auditRecorder), new EncounterService(joined, repo, dir, events, idem, clock).withAudit(auditRecorder).withControls(new com.opeshealth.outpatient_clinical.application.ConsultationControlsService(joined, repo, new JdbcW3OutpatientRepository(jdbc), idem, w3Gates, clock).withAudit(auditRecorder)),
                new FollowUpService(joined, repo, dir, events, clock).withGates(w3Gates), mapper, new com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags(joined, jdbc));
    }

    @Bean com.opeshealth.platform.application.EntitySyncHandler preconsultSyncHandler(OutpatientRepository repo, @org.springframework.beans.factory.annotation.Qualifier("outpatientPatientDirectory") PatientDirectory dir,
            OutpatientEvents events, IdempotencyKeys idem, Clock clock, tools.jackson.databind.json.JsonMapper mapper, org.springframework.jdbc.core.JdbcTemplate jdbc) { return syncSet(repo, dir, events, idem, clock, mapper, jdbc).get(0); }

    @Bean com.opeshealth.platform.application.EntitySyncHandler encounterSyncHandler(OutpatientRepository repo, @org.springframework.beans.factory.annotation.Qualifier("outpatientPatientDirectory") PatientDirectory dir,
            OutpatientEvents events, IdempotencyKeys idem, Clock clock, tools.jackson.databind.json.JsonMapper mapper, org.springframework.jdbc.core.JdbcTemplate jdbc) { return syncSet(repo, dir, events, idem, clock, mapper, jdbc).get(1); }

    @Bean com.opeshealth.platform.application.EntitySyncHandler followUpSyncHandler(OutpatientRepository repo, @org.springframework.beans.factory.annotation.Qualifier("outpatientPatientDirectory") PatientDirectory dir,
            OutpatientEvents events, IdempotencyKeys idem, Clock clock, tools.jackson.databind.json.JsonMapper mapper, org.springframework.jdbc.core.JdbcTemplate jdbc) { return syncSet(repo, dir, events, idem, clock, mapper, jdbc).get(2); }
}
