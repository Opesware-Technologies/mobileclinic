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
    @Bean com.opeshealth.hospital_operations.application.ResourceDirectory resourceDirectory(OperationsRepository repo) { return new com.opeshealth.hospital_operations.application.ResourceDirectory(repo); }
    @Bean OperationsRepository operationsRepository(JdbcTemplate jdbc) { return new JdbcOperationsRepository(jdbc); }
    @Bean OperationsEvents operationsEvents(JdbcTemplate jdbc) { return new OutboxOperationsEvents(jdbc); }

    // D600: operational registers (modules 64, 65, 66, 67, 68, 69, 72, 73)
    @Bean com.opeshealth.hospital_operations.application.RegisterRepository registerRepository(JdbcTemplate jdbc, tools.jackson.databind.json.JsonMapper mapper) { return new JdbcRegisterRepository(jdbc, mapper); }

    @Bean
    com.opeshealth.hospital_operations.application.RegisterService registerService(TenantScopedTransactions tx, com.opeshealth.hospital_operations.application.RegisterRepository repo, OperationsEvents events, IdempotencyKeys idem, Clock clock) {
        return new com.opeshealth.hospital_operations.application.RegisterService(tx, repo, events, idem, clock).withAudit(auditRecorder);
    }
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

    // ---- care workflow automation (D370-D389) ----------------------------------------------------------------------------------
    @Bean com.opeshealth.hospital_operations.application.WorkflowRepository workflowRepository(JdbcTemplate jdbc, tools.jackson.databind.json.JsonMapper mapper) { return new JdbcWorkflowRepository(jdbc, mapper); }
    @Bean com.opeshealth.hospital_operations.application.WorkflowEvents workflowEvents(JdbcTemplate jdbc) { return new OutboxWorkflowEvents(jdbc); }
    @Bean com.opeshealth.hospital_operations.application.WorkflowFeed workflowFeed(com.opeshealth.platform.application.OutboxReader outbox, tools.jackson.databind.json.JsonMapper mapper) { return new OutboxWorkflowFeed(outbox, mapper); }
    @Bean com.opeshealth.hospital_operations.application.ChargePort workflowChargePort(com.opeshealth.revenue_cycle.application.ChargePostingService charges) { return new RevenueChargePort(charges); }
    @Bean com.opeshealth.hospital_operations.application.AdmissionPort workflowAdmissionPort(com.opeshealth.inpatient_acute.application.InpatientService inpatient) { return new InpatientAdmissionPort(inpatient); }
    @Bean com.opeshealth.hospital_operations.application.PharmacyPort workflowPharmacyPort(com.opeshealth.orders_medication.application.RxService rx) { return new RxPharmacyPort(rx); }

    @Bean
    com.opeshealth.hospital_operations.application.WorkflowService workflowService(TenantScopedTransactions tx, com.opeshealth.hospital_operations.application.WorkflowRepository repo, @Qualifier("operationsPatientDirectory") PatientDirectory dir,
            com.opeshealth.hospital_operations.application.ChargePort charges, com.opeshealth.hospital_operations.application.PharmacyPort pharmacy, com.opeshealth.hospital_operations.application.WorkflowEvents events, IdempotencyKeys idem, Clock clock,
            com.opeshealth.hospital_operations.application.AdmissionPort admissions) {
        return new com.opeshealth.hospital_operations.application.WorkflowService(tx, repo, dir, charges, pharmacy, events, idem, clock).withAudit(auditRecorder).withAdmissions(admissions);
    }

    /** Clinic time zone for the bed-day night boundary: a configurable placeholder (default UTC, see CLINICAL_REVIEW_TODO). */
    @Bean
    com.opeshealth.hospital_operations.application.WorkflowConsumer workflowConsumer(TenantScopedTransactions tx, com.opeshealth.hospital_operations.application.WorkflowRepository repo, com.opeshealth.hospital_operations.application.WorkflowFeed feed,
            @Qualifier("operationsPatientDirectory") PatientDirectory dir, com.opeshealth.hospital_operations.application.ChargePort charges, Clock clock,
            @org.springframework.beans.factory.annotation.Value("${opes.workflow.zone:UTC}") String zone, @org.springframework.beans.factory.annotation.Value("${opes.workflow.outbox-lookback-seconds:600}") long lookback) {
        return new com.opeshealth.hospital_operations.application.WorkflowConsumer(tx, repo, feed, dir, charges, clock, java.time.ZoneId.of(zone), lookback);
    }

    @Bean
    com.opeshealth.hospital_operations.application.BedDayService bedDayService(TenantScopedTransactions tx, com.opeshealth.hospital_operations.application.WorkflowRepository repo, com.opeshealth.hospital_operations.application.ChargePort charges, Clock clock,
            @org.springframework.beans.factory.annotation.Value("${opes.workflow.zone:UTC}") String zone) {
        return new com.opeshealth.hospital_operations.application.BedDayService(tx, repo, charges, clock, java.time.ZoneId.of(zone)).withAudit(auditRecorder);
    }

    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.jobs.enabled", havingValue = "true")
    com.opeshealth.hospital_operations.application.WorkflowJob workflowJob(com.opeshealth.hospital_operations.application.WorkflowConsumer consumer, com.opeshealth.hospital_operations.application.BedDayService bedDays,
            com.opeshealth.platform.application.TenantFeatureFlags flags, @org.springframework.beans.factory.annotation.Value("${opes.jobs.batch-size:100}") int batchSize) {
        return new com.opeshealth.hospital_operations.application.WorkflowJob(consumer, bedDays, flags, batchSize);
    }

    // ---- facility account profile (D591) -------------------------------------------------------------------------------------
    @Bean com.opeshealth.hospital_operations.application.FacilityAccountRepository facilityAccountRepository(JdbcTemplate jdbc) { return new JdbcFacilityAccountRepository(jdbc); }

    @Bean
    com.opeshealth.hospital_operations.application.FacilityAccountService facilityAccountService(TenantScopedTransactions tx, com.opeshealth.hospital_operations.application.FacilityAccountRepository repo,
            OperationsEvents events, Clock clock) {
        return new com.opeshealth.hospital_operations.application.FacilityAccountService(tx, repo, events, clock).withAudit(auditRecorder);
    }

    // ---- emergency-code catalogue + broadcasts (alerting standard) -----------------------------------------------------------------
    @Bean
    com.opeshealth.hospital_operations.application.EmergencyCodeService emergencyCodeService(TenantScopedTransactions tx, JdbcTemplate jdbc, OperationsEvents events, IdempotencyKeys idem,
            com.opeshealth.platform.application.push.StaffNotificationService feed, Clock clock) {
        return new com.opeshealth.hospital_operations.application.EmergencyCodeService(tx, new JdbcEmergencyCodeRepository(jdbc), events, idem, auditRecorder, emergencyAlerts(feed), clock);
    }

    /** Emergency codes reach the audience through the platform staff feed: generic key, broadcast id, severity EMERGENCY. */
    public static com.opeshealth.hospital_operations.application.EmergencyCodeService.Alerts emergencyAlerts(com.opeshealth.platform.application.push.StaffNotificationService feed) {
        return (ctx, recipients, facilityId, broadcastId) -> feed.publishAll(ctx, recipients, facilityId, "system", "emergency.code_called", "emergency_code_broadcast", broadcastId,
                com.opeshealth.platform.application.push.PushNotificationSender.Severity.EMERGENCY);
    }

    // ---- emergency broadcasts (D483-D487) ---------------------------------------------------------------------------------------
    @Bean com.opeshealth.hospital_operations.application.EmergencyRepository emergencyRepository(JdbcTemplate jdbc) { return new JdbcEmergencyRepository(jdbc); }

    @Bean
    com.opeshealth.hospital_operations.application.EmergencyService emergencyService(TenantScopedTransactions tx, com.opeshealth.hospital_operations.application.EmergencyRepository repo, @Qualifier("operationsPatientDirectory") PatientDirectory dir,
            OperationsEvents events, IdempotencyKeys idem, Clock clock) {
        return new com.opeshealth.hospital_operations.application.EmergencyService(tx, repo, dir, events, idem, clock).withAudit(auditRecorder);
    }

    @Bean
    com.opeshealth.hospital_operations.application.EmergencyMigrationService emergencyMigrationService(TenantScopedTransactions tx, com.opeshealth.hospital_operations.application.EmergencyRepository repo, @Qualifier("operationsPatientDirectory") PatientDirectory dir,
            OperationsEvents events, com.opeshealth.platform.application.migration.MigrationRuns runs, Clock clock) {
        return new com.opeshealth.hospital_operations.application.EmergencyMigrationService(tx, repo, dir, events, runs, clock);
    }

    @Bean com.opeshealth.platform.application.EntitySyncHandler emergencySyncHandler(com.opeshealth.hospital_operations.application.EmergencyRepository repo, @Qualifier("operationsPatientDirectory") PatientDirectory dir, OperationsEvents events, IdempotencyKeys idem, Clock clock,
                                                                                    tools.jackson.databind.json.JsonMapper mapper, JdbcTemplate jdbc) {
        var joined = new com.opeshealth.platform.infrastructure.persistence.CallerTransaction();
        return new com.opeshealth.hospital_operations.infrastructure.sync.EmergencySyncHandler(new com.opeshealth.hospital_operations.application.EmergencyService(joined, repo, dir, events, idem, clock).withAudit(auditRecorder), mapper,
                new com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags(joined, jdbc));
    }
}
