package com.opeshealth.diagnostics.infrastructure;

import com.opeshealth.diagnostics.application.DiagnosticsEvents;
import com.opeshealth.diagnostics.application.DiagnosticsRepository;
import com.opeshealth.diagnostics.application.LabService;
import com.opeshealth.diagnostics.application.PatientDirectory;
import com.opeshealth.diagnostics.application.RadiologyService;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class DiagnosticsConfig {
    /** Tenant audit trail every service built here writes to (D250). */
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.platform.application.AuditRecorder auditRecorder;

    @Bean @ConditionalOnMissingBean Clock diagnosticsClock() { return Clock.systemUTC(); }
    @Bean @ConditionalOnMissingBean(IdempotencyKeys.class) IdempotencyKeys diagnosticsIdempotencyKeys(JdbcTemplate jdbc) { return new JdbcIdempotencyKeys(jdbc); }
    @Bean DiagnosticsRepository diagnosticsRepository(JdbcTemplate jdbc) { return new JdbcDiagnosticsRepository(jdbc); }
    @Bean com.opeshealth.diagnostics.application.W3DiagnosticsRepository w3DiagnosticsRepository(JdbcTemplate jdbc) { return new JdbcW3DiagnosticsRepository(jdbc); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.platform.application.W3Gates w3Gates;
    @Bean com.opeshealth.diagnostics.application.DiagnosticsPortalService diagnosticsPortalService(TenantScopedTransactions tx, JdbcTemplate jdbc, com.opeshealth.patient_access.application.PortalService portal) {
        return new com.opeshealth.diagnostics.application.DiagnosticsPortalService(tx, new JdbcDiagnosticsPortalReads(jdbc), new PatientAccessPortalLinks(portal));
    }
    @Bean DiagnosticsEvents diagnosticsEvents(JdbcTemplate jdbc) { return new OutboxDiagnosticsEvents(jdbc); }
    @Bean(name = "diagnosticsPatientDirectory") PatientDirectory diagnosticsPatientDirectory(PatientService patients) { return new PatientAccessPatientDirectory(patients); }

    /** Accession/study numbering starts are configurable placeholders (TypeScript seeded at 81 / 41); see D34. */
    @Bean
    LabService labService(TenantScopedTransactions tx, DiagnosticsRepository repo, @org.springframework.beans.factory.annotation.Qualifier("diagnosticsPatientDirectory") PatientDirectory dir, DiagnosticsEvents events,
                          IdempotencyKeys idem, Clock clock, @Value("${opes.diagnostics.accession-start:81}") long start, com.opeshealth.diagnostics.application.W3DiagnosticsRepository w3,
                          com.opeshealth.platform.application.access.ClinicalAccessPolicy access) {
        return new LabService(tx, repo, dir, events, idem, clock, start).withAudit(auditRecorder).withControls(w3Gates, w3).withClinicalAccess(access);
    }

    @Bean
    com.opeshealth.diagnostics.application.DiagnosticsControlsService diagnosticsControlsService(TenantScopedTransactions tx, com.opeshealth.diagnostics.application.W3DiagnosticsRepository w3, IdempotencyKeys idem, Clock clock) {
        return new com.opeshealth.diagnostics.application.DiagnosticsControlsService(tx, w3, idem, clock).withAudit(auditRecorder);
    }

    @Bean
    com.opeshealth.diagnostics.application.LabWorkflowService labWorkflowService(TenantScopedTransactions tx, DiagnosticsRepository repo, com.opeshealth.diagnostics.application.W3DiagnosticsRepository w3, LabService labs,
                                                                                 DiagnosticsEvents events, IdempotencyKeys idem, Clock clock) {
        return new com.opeshealth.diagnostics.application.LabWorkflowService(tx, repo, w3, labs, events, idem, w3Gates, clock).withAudit(auditRecorder);
    }

    @Bean
    RadiologyService radiologyService(TenantScopedTransactions tx, DiagnosticsRepository repo, @org.springframework.beans.factory.annotation.Qualifier("diagnosticsPatientDirectory") PatientDirectory dir,
                                      DiagnosticsEvents events, IdempotencyKeys idem, Clock clock, @Value("${opes.diagnostics.study-start:41}") long start, com.opeshealth.diagnostics.application.W3DiagnosticsRepository w3,
                                      com.opeshealth.platform.application.access.ClinicalAccessPolicy access) {
        return new RadiologyService(tx, repo, dir, events, idem, clock, start).withAudit(auditRecorder).withControls(w3Gates, w3).withClinicalAccess(access);
    }

    @Bean @ConditionalOnMissingBean(com.opeshealth.platform.application.migration.MigrationRuns.class)
    com.opeshealth.platform.application.migration.MigrationRuns diagnosticsMigrationRuns(JdbcTemplate jdbc) { return new com.opeshealth.platform.infrastructure.persistence.JdbcMigrationRuns(jdbc); }

    @Bean
    com.opeshealth.diagnostics.application.DiagnosticsMigrationService diagnosticsMigrationService(TenantScopedTransactions tx, DiagnosticsRepository repo,
            @org.springframework.beans.factory.annotation.Qualifier("diagnosticsPatientDirectory") PatientDirectory dir, DiagnosticsEvents events,
            com.opeshealth.platform.application.migration.MigrationRuns runs, Clock clock, @Value("${opes.diagnostics.accession-start:81}") long accession, @Value("${opes.diagnostics.study-start:41}") long study) {
        return new com.opeshealth.diagnostics.application.DiagnosticsMigrationService(tx, repo, dir, events, runs, clock, accession, study);
    }

    /** Sync handlers run inside the sync batch's transaction: same services, joined to the caller's transaction (see CallerTransaction). */
    private java.util.List<com.opeshealth.platform.application.EntitySyncHandler> syncSet(DiagnosticsRepository repo, PatientDirectory dir, DiagnosticsEvents events, IdempotencyKeys idem, Clock clock,
                                                                                                long accession, long study, tools.jackson.databind.json.JsonMapper mapper, JdbcTemplate jdbc) {
        var joined = new com.opeshealth.platform.infrastructure.persistence.CallerTransaction();
        return com.opeshealth.diagnostics.infrastructure.sync.DiagnosticsSyncHandlers.of(new LabService(joined, repo, dir, events, idem, clock, accession).withAudit(auditRecorder).withControls(w3Gates, new JdbcW3DiagnosticsRepository(jdbc)), new RadiologyService(joined, repo, dir, events, idem, clock, study).withAudit(auditRecorder).withControls(w3Gates, new JdbcW3DiagnosticsRepository(jdbc)), mapper, new com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags(joined, jdbc));
    }

    @Bean com.opeshealth.platform.application.EntitySyncHandler labOrderSyncHandler(DiagnosticsRepository repo, @org.springframework.beans.factory.annotation.Qualifier("diagnosticsPatientDirectory") PatientDirectory dir,
            DiagnosticsEvents events, IdempotencyKeys idem, Clock clock, @Value("${opes.diagnostics.accession-start:81}") long accession, @Value("${opes.diagnostics.study-start:41}") long study,
            tools.jackson.databind.json.JsonMapper mapper, JdbcTemplate jdbc) { return syncSet(repo, dir, events, idem, clock, accession, study, mapper, jdbc).get(0); }

    @Bean com.opeshealth.platform.application.EntitySyncHandler radiologyStudySyncHandler(DiagnosticsRepository repo, @org.springframework.beans.factory.annotation.Qualifier("diagnosticsPatientDirectory") PatientDirectory dir,
            DiagnosticsEvents events, IdempotencyKeys idem, Clock clock, @Value("${opes.diagnostics.accession-start:81}") long accession, @Value("${opes.diagnostics.study-start:41}") long study,
            tools.jackson.databind.json.JsonMapper mapper, JdbcTemplate jdbc) { return syncSet(repo, dir, events, idem, clock, accession, study, mapper, jdbc).get(1); }
}
