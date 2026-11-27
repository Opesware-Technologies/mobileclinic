package com.opeshealth.platform.infrastructure.persistence;

import com.opeshealth.platform.application.TenantScopedTransactions;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration
public class PlatformPersistenceConfig {

    @Bean
    TenantScopedTransactions tenantScopedTransactions(PlatformTransactionManager tm, JdbcTemplate jdbcTemplate) {
        return new RlsTenantScopedTransactions(tm, jdbcTemplate);
    }

    /** Human review queue of the offline sync (D260); its append-only resolution table is the audit record. */
    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.sync.enabled", havingValue = "true")
    com.opeshealth.platform.application.SyncReviewService syncReviewService(TenantScopedTransactions tx, JdbcTemplate jdbcTemplate, com.opeshealth.platform.application.SyncService sync) {
        return new com.opeshealth.platform.application.SyncReviewService(tx, jdbcTemplate, sync);
    }

    /** Recovery of rejected sync operations (manual retry once / discard) and per-device listing. */
    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.sync.enabled", havingValue = "true")
    com.opeshealth.platform.application.SyncRecoveryService syncRecoveryService(TenantScopedTransactions tx, JdbcTemplate jdbcTemplate, com.opeshealth.platform.application.SyncService sync,
            org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.AuditRecorder> audit) {
        // the governance recorder exists whenever the v1 API (and so the recovery endpoints) is enabled
        return new com.opeshealth.platform.application.SyncRecoveryService(tx, jdbcTemplate, sync, new JdbcIdempotencyKeys(jdbcTemplate),
                audit.getIfAvailable(() -> com.opeshealth.platform.application.AuditRecorder.NONE));
    }

    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.sync.enabled", havingValue = "true")
    com.opeshealth.platform.application.SyncService syncService(TenantScopedTransactions tx, JdbcTemplate jdbcTemplate,
            org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.EntitySyncHandler> handlers, org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.OpesMetrics> metrics) {
        return new com.opeshealth.platform.application.SyncService(
                tx, jdbcTemplate, com.opeshealth.platform.application.SyncService.DEFAULT_REVIEW_ENTITIES, 100, handlers.orderedStream().toList(),
                metrics.getIfAvailable(() -> com.opeshealth.platform.application.OpesMetrics.NOOP));
    }

    @Bean
    com.opeshealth.platform.application.TenantFeatureFlags tenantFeatureFlags(TenantScopedTransactions tx, JdbcTemplate jdbcTemplate) {
        return new JdbcTenantFeatureFlags(tx, jdbcTemplate);
    }

    /** Per-tenant W3 record-control gates (D1050), default OFF; the same bean is the {@link com.opeshealth.platform.application.W3Gates} every W3 service consults. */
    @Bean
    com.opeshealth.platform.application.W3GateService w3GateService(TenantScopedTransactions tx, JdbcTemplate jdbcTemplate,
            org.springframework.beans.factory.ObjectProvider<java.time.Clock> clock, org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.AuditRecorder> audit) {
        return new com.opeshealth.platform.application.W3GateService(tx, new JdbcW3GateStore(jdbcTemplate), new JdbcIdempotencyKeys(jdbcTemplate),
                clock.getIfAvailable(java.time.Clock::systemUTC)).withAudit(audit.getIfAvailable(() -> com.opeshealth.platform.application.AuditRecorder.NONE));
    }

    /** Platform billing standing of the caller's own tenant (W4/W5): read-only only when the contract says so; UNCONFIGURED restricts nothing. */
    @Bean
    com.opeshealth.platform.application.BillingStandingService billingStandingService(TenantScopedTransactions tx, JdbcTemplate jdbcTemplate, org.springframework.beans.factory.ObjectProvider<java.time.Clock> clock) {
        return new com.opeshealth.platform.application.BillingStandingService(tx, jdbcTemplate, clock.getIfAvailable(java.time.Clock::systemUTC));
    }

    @Bean
    com.opeshealth.platform.application.RoleCatalogueService roleCatalogueService(TenantScopedTransactions tx, JdbcTemplate jdbcTemplate,
            org.springframework.beans.factory.ObjectProvider<java.time.Clock> clock,
            org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.AuditRecorder> audit) {
        // the governance recorder exists whenever the v1 API (and so the roles endpoints) is enabled
        return new com.opeshealth.platform.application.RoleCatalogueService(tx, new JdbcRoleRepository(jdbcTemplate), clock.getIfAvailable(java.time.Clock::systemUTC),
                audit.getIfAvailable(() -> com.opeshealth.platform.application.AuditRecorder.NONE));
    }

    /** Per-tenant clinical gates (W1), default OFF; the same bean is the {@link com.opeshealth.platform.application.ClinicalGates} every clinical service consults. */
    @Bean
    com.opeshealth.platform.application.ClinicalGateService clinicalGateService(TenantScopedTransactions tx, JdbcTemplate jdbcTemplate,
            org.springframework.beans.factory.ObjectProvider<java.time.Clock> clock, org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.AuditRecorder> audit) {
        return new com.opeshealth.platform.application.ClinicalGateService(tx, new JdbcClinicalGateStore(jdbcTemplate), new JdbcIdempotencyKeys(jdbcTemplate),
                clock.getIfAvailable(java.time.Clock::systemUTC)).withAudit(audit.getIfAvailable(() -> com.opeshealth.platform.application.AuditRecorder.NONE));
    }

    /** Versioned rule policies (D1200); also the {@link com.opeshealth.platform.application.RulePolicies} every rule service consults. Families are contributed by the domain modules as beans. */
    @Bean
    com.opeshealth.platform.application.RuleFamilyDefinition operationalDefaultsRuleFamily() { return new com.opeshealth.platform.application.OperationalDefaultsPolicy(); }

    @Bean
    com.opeshealth.platform.application.RulePolicyService rulePolicyService(TenantScopedTransactions tx, JdbcTemplate jdbcTemplate, tools.jackson.databind.json.JsonMapper mapper,
            org.springframework.beans.factory.ObjectProvider<java.time.Clock> clock, org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.AuditRecorder> audit,
            org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.RuleFamilyDefinition> families) {
        return new com.opeshealth.platform.application.RulePolicyService(tx, new JdbcRulePolicyStore(jdbcTemplate, mapper), new JdbcIdempotencyKeys(jdbcTemplate),
                clock.getIfAvailable(java.time.Clock::systemUTC), () -> families.orderedStream().toList())
                .withAudit(audit.getIfAvailable(() -> com.opeshealth.platform.application.AuditRecorder.NONE));
    }

    @Bean
    com.opeshealth.platform.application.SensitiveReadAudit sensitiveReadAudit(TenantScopedTransactions tx, JdbcTemplate jdbcTemplate,
            org.springframework.beans.factory.ObjectProvider<java.time.Clock> clock, org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.AuditRecorder> audit) {
        return new com.opeshealth.platform.application.SensitiveReadAudit(tx, jdbcTemplate, new JdbcIdempotencyKeys(jdbcTemplate), clock.getIfAvailable(java.time.Clock::systemUTC))
                .withAudit(audit.getIfAvailable(() -> com.opeshealth.platform.application.AuditRecorder.NONE));
    }

    /** S-09: asynchronous patient READ audit (banner, scan, lookup, portal reads) into platform.sensitive_read_log; ids only. */
    @Bean(destroyMethod = "close")
    com.opeshealth.platform.application.PatientReadAudit patientReadAudit(TenantScopedTransactions tx, JdbcTemplate jdbcTemplate,
            org.springframework.beans.factory.ObjectProvider<java.time.Clock> clock, @org.springframework.beans.factory.annotation.Value("${opes.audit.read-queue-capacity:10000}") int capacity) {
        return new AsyncPatientReadAudit(tx, jdbcTemplate, clock.getIfAvailable(java.time.Clock::systemUTC), capacity);
    }

    /** Sensitive-read audit (W4): who viewed which HIV / pregnancy / configured sensitive record. */
    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean(com.opeshealth.platform.application.ClaimsPublisher.class)
    com.opeshealth.platform.application.ClaimsPublisher claimsPublisher() { return new LoggingClaimsPublisher(); }

    /** Plan limits of the calling tenant (D360-D369). */
    @Bean
    com.opeshealth.platform.application.EntitlementLimits entitlementLimits(JdbcTemplate jdbcTemplate) { return new JdbcEntitlementLimits(jdbcTemplate); }

    @Bean
    com.opeshealth.platform.application.UserMembershipService userMembershipService(TenantScopedTransactions tx, JdbcTemplate jdbcTemplate,
            com.opeshealth.platform.application.ClaimsPublisher publisher, org.springframework.beans.factory.ObjectProvider<java.time.Clock> clock,
            com.opeshealth.platform.application.EntitlementLimits entitlementLimits,
            org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.mail.WelcomeMailer> welcome) {
        return new com.opeshealth.platform.application.UserMembershipService(tx, new JdbcUserMembershipRepository(jdbcTemplate), new JdbcRoleRepository(jdbcTemplate), publisher,
                clock.getIfAvailable(java.time.Clock::systemUTC)).withEntitlements(entitlementLimits)
                .withWelcomeMailer(welcome.getIfAvailable(() -> com.opeshealth.platform.application.mail.WelcomeMailer.NONE));
    }

    @Bean
    com.opeshealth.platform.application.PermissionChecker permissionChecker(com.opeshealth.platform.application.RoleCatalogueService service) { return service; }

    @Bean
    com.opeshealth.platform.application.DocumentStore documentStore(TenantScopedTransactions tx, JdbcTemplate jdbcTemplate) {
        return new com.opeshealth.platform.application.DocumentStore(tx, jdbcTemplate);
    }

    /** Store of the Pass 11a generic clinical record tables (D512); one shared adapter, the table comes from each module's spec. */
    @Bean
    com.opeshealth.platform.application.records.ClinicalRecordStore clinicalRecordStore(JdbcTemplate jdbcTemplate) {
        return new JdbcClinicalRecordStore(jdbcTemplate);
    }
}
