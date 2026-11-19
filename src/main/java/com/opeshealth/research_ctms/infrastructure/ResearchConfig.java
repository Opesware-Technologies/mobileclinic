package com.opeshealth.research_ctms.infrastructure;

import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.research_ctms.application.ExportService;
import com.opeshealth.research_ctms.application.InKindCatalog;
import com.opeshealth.research_ctms.application.ResearchEvents;
import com.opeshealth.research_ctms.application.ResearchRepository;
import com.opeshealth.research_ctms.application.ResearchService;
import com.opeshealth.research_ctms.domain.ExportJobs;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ResearchConfig {
    @Bean @ConditionalOnMissingBean Clock researchClock() { return Clock.systemUTC(); }
    @Bean @ConditionalOnMissingBean(IdempotencyKeys.class) IdempotencyKeys researchIdempotencyKeys(JdbcTemplate jdbc, org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.OpesMetrics> metrics) { return new JdbcIdempotencyKeys(jdbc, metrics.getIfAvailable(() -> com.opeshealth.platform.application.OpesMetrics.NOOP)); }
    @Bean ResearchRepository researchRepository(JdbcTemplate jdbc) { return new JdbcResearchRepository(jdbc); }
    @Bean ResearchEvents researchEvents(JdbcTemplate jdbc) { return new OutboxResearchEvents(jdbc); }
    @Bean com.opeshealth.research_ctms.application.InteropPartnerRepository interopPartnerRepository(JdbcTemplate jdbc) { return new JdbcInteropPartnerRepository(jdbc); }

    @Bean
    com.opeshealth.research_ctms.application.InteropPartnerService interopPartnerService(TenantScopedTransactions tx, com.opeshealth.research_ctms.application.InteropPartnerRepository repo, ResearchEvents events, IdempotencyKeys idem) {
        return new com.opeshealth.research_ctms.application.InteropPartnerService(tx, repo, events, idem);
    }

    @Bean InKindCatalog inKindCatalog() { return InKindCatalog.fromClasspath(); }

    @Bean
    ResearchService researchService(TenantScopedTransactions tx, ResearchRepository repo, ResearchEvents events, IdempotencyKeys idem, InKindCatalog catalog, Clock clock, com.opeshealth.platform.application.AuditRecorder audit) { return new ResearchService(tx, repo, events, idem, catalog, clock, audit); }

    @Bean @ConditionalOnMissingBean(com.opeshealth.platform.application.migration.MigrationRuns.class)
    com.opeshealth.platform.application.migration.MigrationRuns researchMigrationRuns(JdbcTemplate jdbc) { return new com.opeshealth.platform.infrastructure.persistence.JdbcMigrationRuns(jdbc); }

    @Bean
    com.opeshealth.research_ctms.application.ResearchMigrationService researchMigrationService(TenantScopedTransactions tx, ResearchRepository repo, InKindCatalog catalog, ResearchEvents events,
            com.opeshealth.platform.application.migration.MigrationRuns runs, Clock clock) {
        return new com.opeshealth.research_ctms.application.ResearchMigrationService(tx, repo, catalog, events, runs, clock);
    }

    @Bean ExportService.ExportSource researchExportSource(PatientService patients) { return new PatientAccessExportSource(patients); }
    /** The release step is a disabled port (owner decision): this is the only bean of that type. */
    @Bean ExportJobs.ReleasePort exportRelease() { return new DisabledExportRelease(); }

    @Bean
    ExportService exportService(TenantScopedTransactions tx, ResearchRepository repo, ResearchEvents events, IdempotencyKeys idem, ExportService.ExportSource source, Clock clock) { return new ExportService(tx, repo, events, idem, source, clock); }

    /** Master key and unit price come from configuration only; unset => rotation refuses and costs stay null (no invented values). */
    @Bean
    com.opeshealth.research_ctms.application.PharmacyIngestService pharmacyIngestService(TenantScopedTransactions tx, ResearchRepository repo, ResearchEvents events, IdempotencyKeys idem, Clock clock,
            @org.springframework.beans.factory.annotation.Value("${opes.research.study-salt-master-key:}") String masterKey,
            @org.springframework.beans.factory.annotation.Value("${opes.research.pharmacy-unit-price:}") String unitPrice) {
        return new com.opeshealth.research_ctms.application.PharmacyIngestService(tx, repo, events, idem, clock, masterKey, unitPrice == null || unitPrice.isBlank() ? null : new java.math.BigDecimal(unitPrice));
    }

    // Module 86 FHIR ingest with dead-letter queue / replay (D1650) and pharmacy category exports (D1651-D1655)
    @Bean com.opeshealth.research_ctms.application.FhirIngestRepository fhirIngestRepository(JdbcTemplate jdbc) { return new JdbcFhirIngestRepository(jdbc); }
    @Bean com.opeshealth.research_ctms.application.PharmacyExportRepository pharmacyExportRepository(JdbcTemplate jdbc) { return new JdbcPharmacyExportRepository(jdbc); }

    @Bean
    com.opeshealth.research_ctms.application.FhirIngestService fhirIngestService(TenantScopedTransactions tx, com.opeshealth.research_ctms.application.FhirIngestRepository repo, ResearchEvents events, IdempotencyKeys idem,
            com.opeshealth.platform.application.AuditRecorder audit, Clock clock) {
        return new com.opeshealth.research_ctms.application.FhirIngestService(tx, repo, events, idem, audit, clock);
    }

    @Bean
    com.opeshealth.research_ctms.application.PharmacyExportService pharmacyExportService(TenantScopedTransactions tx, com.opeshealth.research_ctms.application.PharmacyExportRepository repo, ResearchRepository research, ResearchEvents events,
            IdempotencyKeys idem, com.opeshealth.platform.application.AuditRecorder audit, Clock clock) {
        return new com.opeshealth.research_ctms.application.PharmacyExportService(tx, repo, research, events, idem, audit, clock);
    }
}
