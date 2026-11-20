package com.opeshealth.governance.infrastructure;

import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.governance.application.AuditRepository;
import com.opeshealth.governance.application.AuditService;
import com.opeshealth.governance.application.FormService;
import com.opeshealth.governance.application.GovernanceService;
import com.opeshealth.governance.application.PatientDirectory;
import com.opeshealth.governance.application.GovernanceEvents;
import com.opeshealth.governance.application.GovernanceRepository;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class GovernanceConfig {
    @Bean @ConditionalOnMissingBean Clock governanceClock() { return Clock.systemUTC(); }
    @Bean @ConditionalOnMissingBean(IdempotencyKeys.class) IdempotencyKeys governanceIdempotencyKeys(JdbcTemplate jdbc, org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.OpesMetrics> metrics) { return new JdbcIdempotencyKeys(jdbc, metrics.getIfAvailable(() -> com.opeshealth.platform.application.OpesMetrics.NOOP)); }
    @Bean com.opeshealth.governance.application.DocumentsPortalService documentsPortalService(TenantScopedTransactions tx, JdbcTemplate jdbc, com.opeshealth.patient_access.application.PortalService portal) {
        return new com.opeshealth.governance.application.DocumentsPortalService(tx, new JdbcDocumentsPortalReads(jdbc), new PatientAccessPortalLinks(portal));
    }
    @Bean GovernanceRepository governanceRepository(JdbcTemplate jdbc) { return new JdbcGovernanceRepository(jdbc); }
    @Bean GovernanceEvents governanceEvents(JdbcTemplate jdbc) { return new OutboxGovernanceEvents(jdbc); }
    @Bean(name = "governancePatientDirectory") PatientDirectory governancePatientDirectory(PatientService patients) { return new PatientAccessPatientDirectory(patients); }

    @Bean @ConditionalOnMissingBean(com.opeshealth.platform.application.migration.MigrationRuns.class)
    com.opeshealth.platform.application.migration.MigrationRuns migrationRuns(JdbcTemplate jdbc) { return new com.opeshealth.platform.infrastructure.persistence.JdbcMigrationRuns(jdbc); }

    @Bean
    com.opeshealth.governance.application.GovernanceMigrationService governanceMigrationService(TenantScopedTransactions tx, GovernanceRepository repo, GovernanceEvents events,
            com.opeshealth.platform.application.migration.MigrationRuns runs, Clock clock) {
        return new com.opeshealth.governance.application.GovernanceMigrationService(tx, repo, events, runs, clock);
    }

    /** Pass 6E: sealed form submissions (seal re-hashed, never re-sealed); POST /api/v1/governance/migrations/form-submissions. */
    @Bean
    com.opeshealth.governance.application.FormSubmissionMigrationService formSubmissionMigrationService(TenantScopedTransactions tx, GovernanceRepository repo,
            @Qualifier("governancePatientDirectory") PatientDirectory dir, GovernanceEvents events, com.opeshealth.platform.application.migration.MigrationRuns runs) {
        return new com.opeshealth.governance.application.FormSubmissionMigrationService(tx, repo, dir, events, runs);
    }

    // ---- generated clinical documents (D593) --------------------------------------------------------------------------------
    @Bean com.opeshealth.governance.application.GeneratedDocumentRepository generatedDocumentRepository(JdbcTemplate jdbc) { return new JdbcGeneratedDocumentRepository(jdbc); }

    @Bean
    com.opeshealth.governance.application.GeneratedDocumentService generatedDocumentService(TenantScopedTransactions tx, com.opeshealth.governance.application.GeneratedDocumentRepository repo,
            @Qualifier("governancePatientDirectory") PatientDirectory dir, GovernanceEvents events, IdempotencyKeys idem, Clock clock, com.opeshealth.platform.application.AuditRecorder auditRecorder) {
        return new com.opeshealth.governance.application.GeneratedDocumentService(tx, repo, dir, events, idem, clock).withAudit(auditRecorder);
    }

    @Bean
    com.opeshealth.governance.application.DocumentBrandingService documentBrandingService(TenantScopedTransactions tx, JdbcTemplate jdbc, Clock clock, com.opeshealth.platform.application.AuditRecorder auditRecorder) {
        return new com.opeshealth.governance.application.DocumentBrandingService(tx, new JdbcDocumentBrandingRepository(jdbc), clock).withAudit(auditRecorder);
    }

    @Bean com.opeshealth.governance.application.SignatureRepository signatureRepository(JdbcTemplate jdbc) { return new JdbcSignatureRepository(jdbc); }

    @Bean
    com.opeshealth.governance.application.ESignatureService eSignatureService(TenantScopedTransactions tx, com.opeshealth.governance.application.SignatureRepository repo, IdempotencyKeys idem, Clock clock, com.opeshealth.platform.application.AuditRecorder auditRecorder) {
        return new com.opeshealth.governance.application.ESignatureService(tx, repo, idem, clock).withAudit(auditRecorder);
    }

    @Bean
    com.opeshealth.governance.application.AccessReviewService accessReviewService(TenantScopedTransactions tx, com.opeshealth.governance.application.SignatureRepository repo, IdempotencyKeys idem, Clock clock, com.opeshealth.platform.application.AuditRecorder auditRecorder) {
        return new com.opeshealth.governance.application.AccessReviewService(tx, repo, idem, clock).withAudit(auditRecorder);
    }

    // ---- versioned document templates (clinic-entered content only) ----
    @Bean com.opeshealth.governance.application.DocumentTemplateService.Repo documentTemplateRepository(JdbcTemplate jdbc) { return new JdbcDocumentTemplateRepository(jdbc); }

    @Bean
    com.opeshealth.governance.application.DocumentTemplateService documentTemplateService(TenantScopedTransactions tx, com.opeshealth.governance.application.DocumentTemplateService.Repo repo,
            IdempotencyKeys idem, com.opeshealth.platform.application.AuditRecorder auditRecorder) {
        return new com.opeshealth.governance.application.DocumentTemplateService(tx, repo, idem).withAudit(auditRecorder);
    }

    @Bean
    com.opeshealth.governance.application.TerminologyCatalogService terminologyCatalogService(TenantScopedTransactions tx, JdbcTemplate jdbc, IdempotencyKeys idem, Clock clock, com.opeshealth.platform.application.AuditRecorder auditRecorder) {
        return new com.opeshealth.governance.application.TerminologyCatalogService(tx, new JdbcTerminologyCatalogStore(jdbc), idem, clock).withAudit(auditRecorder);
    }

    @Bean AuditRepository auditRepository(JdbcTemplate jdbc) { return new JdbcAuditRepository(jdbc); }

    /** The reusable audit port other modules inject ({@code AuditTrail}). */
    @Bean
    AuditService auditService(TenantScopedTransactions tx, AuditRepository repo, Clock clock) { return new AuditService(tx, repo, clock); }

    /** The platform audit port every clinical/financial module writes through (D250). */
    /** D352: scheduled read-only audit-chain verification; a TenantJob, so it exists only with opes.jobs.enabled and runs through the TenantJobRunner. */
    @Bean
    @ConditionalOnProperty(name = "opes.jobs.enabled", havingValue = "true")
    com.opeshealth.governance.application.AuditChainVerifyJob auditChainVerifyJob(AuditService audit, TenantScopedTransactions tx, JdbcTemplate jdbc, Clock clock,
            org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.OpesMetrics> metrics,
            @org.springframework.beans.factory.annotation.Value("${opes.jobs.audit-verify.interval-hours:24}") long intervalHours,
            @org.springframework.beans.factory.annotation.Value("${opes.audit.anchor.key:}") String anchorKey,
            @org.springframework.beans.factory.annotation.Value("${opes.audit.anchor.key-id:k1}") String anchorKeyId) {
        var job = new com.opeshealth.governance.application.AuditChainVerifyJob(audit, new com.opeshealth.platform.infrastructure.persistence.JdbcAuditVerificationLog(tx, jdbc),
                metrics.getIfAvailable(() -> com.opeshealth.platform.application.OpesMetrics.NOOP), clock, java.time.Duration.ofHours(intervalHours));
        // OPES_AUDIT_ANCHOR_KEY: base64 of >= 32 random bytes; unset = no daily anchor (verification still runs)
        if (anchorKey != null && !anchorKey.isBlank()) job.withAnchorKey(java.util.Base64.getDecoder().decode(anchorKey.strip()), anchorKeyId);
        return job;
    }

    @Bean
    com.opeshealth.governance.application.AuditActivityService auditActivityService(AuditService audit, com.opeshealth.platform.application.SensitiveReadAudit reads) {
        return new com.opeshealth.governance.application.AuditActivityService(audit, reads);
    }

    @Bean
    com.opeshealth.governance.application.AuditSettingsService auditSettingsService(TenantScopedTransactions tx, JdbcTemplate jdbc, AuditService audit, Clock clock) {
        return new com.opeshealth.governance.application.AuditSettingsService(tx, jdbc, audit, clock);
    }

    @Bean
    com.opeshealth.governance.application.PatientAccessLogService patientAccessLogService(com.opeshealth.patient_access.application.PortalService portal, AuditService audit,
            com.opeshealth.governance.application.AuditSettingsService settings, com.opeshealth.platform.application.SensitiveReadAudit reads,
            org.springframework.beans.factory.ObjectProvider<com.opeshealth.patient_engagement.application.messaging.ChatDisclosureReports> disclosures) {
        return new com.opeshealth.governance.application.PatientAccessLogService(portal, audit, settings, reads, disclosures.getIfAvailable());
    }

    @Bean
    com.opeshealth.platform.application.AuditRecorder auditRecorder(AuditService audit) { return new com.opeshealth.governance.infrastructure.audit.GovernanceAuditRecorder(audit); }

    @Bean
    com.opeshealth.governance.application.AuditMigrationService auditMigrationService(TenantScopedTransactions tx, AuditService audit, AuditRepository repo, GovernanceEvents events,
            com.opeshealth.platform.application.migration.MigrationRuns runs) {
        return new com.opeshealth.governance.application.AuditMigrationService(tx, audit, repo, events, runs);
    }

    @Bean
    FormService formService(TenantScopedTransactions tx, GovernanceRepository repo, @Qualifier("governancePatientDirectory") PatientDirectory dir, GovernanceEvents events, IdempotencyKeys idem, Clock clock) {
        return new FormService(tx, repo, dir, events, idem, clock);
    }

    @Bean
    com.opeshealth.governance.application.TerminologyImportService terminologyImportService(TenantScopedTransactions tx, GovernanceRepository repo, GovernanceEvents events, Clock clock,
            @org.springframework.beans.factory.annotation.Value("${opes.terminology.import.max-rows:100000}") int maxRows) {
        return new com.opeshealth.governance.application.TerminologyImportService(tx, repo, events, clock, maxRows);
    }

    @Bean
    GovernanceService governanceService(TenantScopedTransactions tx, GovernanceRepository repo, GovernanceEvents events, IdempotencyKeys idem, Clock clock) {
        return new GovernanceService(tx, repo, events, idem, clock);
    }

    /** Sync handler: the same service joined to the sync batch's transaction (see CallerTransaction). */
    @Bean
    com.opeshealth.platform.application.EntitySyncHandler formSubmissionSyncHandler(GovernanceRepository repo, @Qualifier("governancePatientDirectory") PatientDirectory dir, GovernanceEvents events, IdempotencyKeys idem, Clock clock,
                                                                                    tools.jackson.databind.json.JsonMapper mapper, org.springframework.jdbc.core.JdbcTemplate jdbc) {
        var joined = new com.opeshealth.platform.infrastructure.persistence.CallerTransaction();
        return com.opeshealth.governance.infrastructure.sync.GovernanceSyncHandlers.of(new FormService(joined, repo, dir, events, idem, clock), mapper, new com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags(joined, jdbc)).get(0);
    }

    /** Module 76 Incident, Risk and Quality (G3, D1421). */
    @Bean
    com.opeshealth.governance.application.quality.QualityService qualityService(TenantScopedTransactions tx, JdbcTemplate jdbc, @Qualifier("governancePatientDirectory") PatientDirectory dir, GovernanceEvents events,
            IdempotencyKeys idem, Clock clock, com.opeshealth.platform.application.AuditRecorder auditRecorder) {
        return new com.opeshealth.governance.application.quality.QualityService(tx, new JdbcQualityRepository(jdbc), dir, events, idem, clock).withAudit(auditRecorder);
    }

    /** Module 77 policy document control: review dates and read-receipts (flag api.committees_policies). */
    @Bean
    com.opeshealth.governance.application.policy.PolicyService policyService(TenantScopedTransactions tx, JdbcTemplate jdbc, GovernanceEvents events, IdempotencyKeys idem, Clock clock,
            com.opeshealth.platform.application.AuditRecorder auditRecorder) {
        return new com.opeshealth.governance.application.policy.PolicyService(tx, new JdbcPolicyRepository(jdbc), events, idem, clock).withAudit(auditRecorder);
    }

    /** Module 93 document rendering and verification (flag api.document_services). */
    @Bean
    com.opeshealth.governance.application.docservices.DocServicesService docServicesService(TenantScopedTransactions tx, JdbcTemplate jdbc, GovernanceEvents events, IdempotencyKeys idem, Clock clock,
            com.opeshealth.platform.application.AuditRecorder auditRecorder) {
        return new com.opeshealth.governance.application.docservices.DocServicesService(tx, new JdbcDocServicesRepository(jdbc), events, idem, clock).withAudit(auditRecorder);
    }

    /** Module 78 release of information and disclosure accounting (flag api.medico_legal_roi). */
    @Bean
    com.opeshealth.governance.application.roi.RoiService roiService(TenantScopedTransactions tx, JdbcTemplate jdbc, @Qualifier("governancePatientDirectory") PatientDirectory dir, GovernanceEvents events,
            IdempotencyKeys idem, Clock clock, com.opeshealth.platform.application.AuditRecorder auditRecorder) {
        return new com.opeshealth.governance.application.roi.RoiService(tx, new JdbcRoiRepository(jdbc), dir, events, idem, clock).withAudit(auditRecorder);
    }

    /** Module 79 chart tracking and retention schedules (flag api.health_information_mgmt). */
    @Bean
    com.opeshealth.governance.application.him.HimService himService(TenantScopedTransactions tx, JdbcTemplate jdbc, @Qualifier("governancePatientDirectory") PatientDirectory dir, GovernanceEvents events,
            IdempotencyKeys idem, Clock clock, com.opeshealth.platform.application.AuditRecorder auditRecorder) {
        return new com.opeshealth.governance.application.him.HimService(tx, new JdbcHimRepository(jdbc), dir, events, idem, clock).withAudit(auditRecorder);
    }

    /** Module 80 Social Work Case Flow (flag api.patient_relations). */
    @Bean
    com.opeshealth.governance.application.socialwork.SocialWorkService socialworkService(TenantScopedTransactions tx, JdbcTemplate jdbc, @Qualifier("governancePatientDirectory") PatientDirectory dir, GovernanceEvents events, IdempotencyKeys idem, Clock clock,
            com.opeshealth.platform.application.AuditRecorder auditRecorder) {
        return new com.opeshealth.governance.application.socialwork.SocialWorkService(tx, new JdbcSocialWorkRepository(jdbc), dir, events, idem, clock).withAudit(auditRecorder);
    }

    /** Module 96 Long-Term Care Resident Plan (flag api.long_term_care). */
    @Bean
    com.opeshealth.governance.application.longtermcare.LongTermCareService longtermcareService(TenantScopedTransactions tx, JdbcTemplate jdbc, @Qualifier("governancePatientDirectory") PatientDirectory dir, GovernanceEvents events, IdempotencyKeys idem, Clock clock,
            com.opeshealth.platform.application.AuditRecorder auditRecorder) {
        return new com.opeshealth.governance.application.longtermcare.LongTermCareService(tx, new JdbcLongTermCareRepository(jdbc), dir, events, idem, clock).withAudit(auditRecorder);
    }

    /** Module 97 School Health Screening and Parent Notification (flag api.school_health). */
    @Bean
    com.opeshealth.governance.application.schoolhealth.SchoolHealthService schoolhealthService(TenantScopedTransactions tx, JdbcTemplate jdbc, @Qualifier("governancePatientDirectory") PatientDirectory dir, GovernanceEvents events, IdempotencyKeys idem, Clock clock,
            com.opeshealth.platform.application.AuditRecorder auditRecorder) {
        return new com.opeshealth.governance.application.schoolhealth.SchoolHealthService(tx, new JdbcSchoolHealthRepository(jdbc), dir, events, idem, clock).withAudit(auditRecorder);
    }

    /** Module 98 Correctional Sick-Call Requests (flag api.correctional_health). */
    @Bean
    com.opeshealth.governance.application.correctionalhealth.CorrectionalHealthService correctionalhealthService(TenantScopedTransactions tx, JdbcTemplate jdbc, @Qualifier("governancePatientDirectory") PatientDirectory dir, GovernanceEvents events, IdempotencyKeys idem, Clock clock,
            com.opeshealth.platform.application.AuditRecorder auditRecorder) {
        return new com.opeshealth.governance.application.correctionalhealth.CorrectionalHealthService(tx, new JdbcCorrectionalHealthRepository(jdbc), dir, events, idem, clock).withAudit(auditRecorder);
    }

    /** Module 99 Adverse Drug Reaction Reports (flag api.vigilance). */
    @Bean
    com.opeshealth.governance.application.vigilance.VigilanceService vigilanceService(TenantScopedTransactions tx, JdbcTemplate jdbc, @Qualifier("governancePatientDirectory") PatientDirectory dir, GovernanceEvents events, IdempotencyKeys idem, Clock clock,
            com.opeshealth.platform.application.AuditRecorder auditRecorder) {
        return new com.opeshealth.governance.application.vigilance.VigilanceService(tx, new JdbcVigilanceRepository(jdbc), dir, events, idem, clock).withAudit(auditRecorder);
    }

    /** Module 83 Master Data Items (flag api.data_master). */
    @Bean
    com.opeshealth.governance.application.masterdata.MasterDataService masterdataService(TenantScopedTransactions tx, JdbcTemplate jdbc, GovernanceEvents events, IdempotencyKeys idem, Clock clock,
            com.opeshealth.platform.application.AuditRecorder auditRecorder) {
        return new com.opeshealth.governance.application.masterdata.MasterDataService(tx, new JdbcMasterDataRepository(jdbc), events, idem, clock).withAudit(auditRecorder);
    }
}
