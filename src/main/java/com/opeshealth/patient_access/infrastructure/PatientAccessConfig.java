package com.opeshealth.patient_access.infrastructure;

import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.IdempotencyStore;
import com.opeshealth.patient_access.application.InsuranceRepository;
import com.opeshealth.patient_access.application.InsuranceService;
import com.opeshealth.patient_access.application.InsurerEligibilityPort;
import com.opeshealth.patient_access.application.PatientRepository;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.platform.application.TenantScopedTransactions;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** Wires the patient_access services when the v1 API is enabled. The default insurer port never invents a verification. */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PatientAccessConfig {
    /** Tenant audit trail every service built here writes to (D250). */
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.platform.application.AuditRecorder auditRecorder;


    @Bean com.opeshealth.patient_access.application.GatewayRepository integrationGatewayRepository(JdbcTemplate jdbc) { return new JdbcGatewayRepository(jdbc); }

    @Bean
    com.opeshealth.patient_access.application.GatewayService integrationGatewayService(TenantScopedTransactions tx, com.opeshealth.patient_access.application.GatewayRepository repo, IdempotencyStore idem, Clock clock) {
        return new com.opeshealth.patient_access.application.GatewayService(tx, repo, idem, clock).withAudit(auditRecorder);
    }

    @Bean @ConditionalOnMissingBean Clock clock() { return Clock.systemUTC(); }
    @Bean PatientRepository patientRepository(JdbcTemplate jdbc) { return new JdbcPatientRepository(jdbc); }
    @Bean InsuranceRepository insuranceRepository(JdbcTemplate jdbc) { return new JdbcInsuranceRepository(jdbc); }
    @Bean IdempotencyStore patientAccessIdempotency(JdbcTemplate jdbc) { return new JdbcIdempotencyStore(jdbc); }
    @Bean PatientService.Events patientEvents(JdbcTemplate jdbc) { return new OutboxPatientEvents(jdbc); }

    @Bean
    PatientService patientService(TenantScopedTransactions tx, PatientRepository repo, PatientService.Events events, Clock clock, IdempotencyStore idem) {
        return new PatientService(tx, repo, events, ClinicNumberFormat.legacy(clock), clock, idem).withAudit(auditRecorder);
    }

    /** Offline-sync handlers: each is its own bean so the platform SyncService can collect them (entities patient, insurance_policy, insurance_verification). */
    @Bean com.opeshealth.platform.application.EntitySyncHandler patientSyncHandler(PatientService patients, tools.jackson.databind.json.JsonMapper mapper, org.springframework.jdbc.core.JdbcTemplate jdbc) {
        return com.opeshealth.patient_access.infrastructure.sync.PatientAccessSyncHandlers.patient(patients, mapper, new com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags(new com.opeshealth.platform.infrastructure.persistence.CallerTransaction(), jdbc));
    }

    @Bean com.opeshealth.platform.application.EntitySyncHandler insurancePolicySyncHandler(InsuranceService insurance, tools.jackson.databind.json.JsonMapper mapper, org.springframework.jdbc.core.JdbcTemplate jdbc) {
        return com.opeshealth.patient_access.infrastructure.sync.PatientAccessSyncHandlers.policy(insurance, mapper, new com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags(new com.opeshealth.platform.infrastructure.persistence.CallerTransaction(), jdbc));
    }

    @Bean com.opeshealth.platform.application.EntitySyncHandler insuranceVerificationSyncHandler(InsuranceService insurance, tools.jackson.databind.json.JsonMapper mapper, org.springframework.jdbc.core.JdbcTemplate jdbc) {
        return com.opeshealth.patient_access.infrastructure.sync.PatientAccessSyncHandlers.verification(insurance, mapper, new com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags(new com.opeshealth.platform.infrastructure.persistence.CallerTransaction(), jdbc));
    }

    @Bean
    com.opeshealth.patient_access.application.MigrationService migrationService(TenantScopedTransactions tx, PatientRepository patients, InsuranceRepository insurance,
                                                                                PatientService.Events events, Clock clock) {
        return new com.opeshealth.patient_access.application.MigrationService(tx, patients, insurance, events, clock);
    }

    @Bean com.opeshealth.patient_access.application.DuplicateRepository duplicateRepository(JdbcTemplate jdbc) { return new JdbcDuplicateRepository(jdbc); }

    @Bean
    com.opeshealth.patient_access.application.DuplicateService duplicateService(TenantScopedTransactions tx, com.opeshealth.patient_access.application.DuplicateRepository repo,
                                                                                PatientRepository patients, IdempotencyStore idem, Clock clock) {
        return new com.opeshealth.patient_access.application.DuplicateService(tx, repo, patients, idem, clock);
    }

    @Bean @ConditionalOnMissingBean(InsurerEligibilityPort.class)
    InsurerEligibilityPort insurerEligibilityPort() { return InsurerEligibilityPort.unconfigured(); }

    @Bean
    InsuranceService insuranceService(TenantScopedTransactions tx, InsuranceRepository repo, PatientRepository patients, InsurerEligibilityPort port,
                                      PatientService.Events events, Clock clock, IdempotencyStore idem) {
        return new InsuranceService(tx, repo, patients, port, events, clock, idem).withAudit(auditRecorder);
    }

    @Bean com.opeshealth.patient_access.application.PortalRepository portalRepository(JdbcTemplate jdbc) { return new JdbcPortalRepository(jdbc); }

    @Bean
    com.opeshealth.patient_access.application.PortalService portalService(TenantScopedTransactions tx, com.opeshealth.patient_access.application.PortalRepository repo, PatientRepository patients, PatientService.Events events, Clock clock,
            org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.PatientReadAudit> reads,
            @org.springframework.beans.factory.annotation.Value("${opes.portal.age-of-majority:21}") int ageOfMajority) {
        return new com.opeshealth.patient_access.application.PortalService(tx, repo, patients, events, clock).withAudit(auditRecorder)
                .withReadAudit(reads.getIfAvailable(() -> com.opeshealth.platform.application.PatientReadAudit.NONE))
                .withAccess(new HttpPortalAccess()).withDefaultAgeOfMajority(ageOfMajority);
    }
}
