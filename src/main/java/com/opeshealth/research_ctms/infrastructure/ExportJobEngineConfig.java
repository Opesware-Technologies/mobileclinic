package com.opeshealth.research_ctms.infrastructure;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.research_ctms.application.CategoryDatasets;
import com.opeshealth.research_ctms.application.CategoryExportJob;
import com.opeshealth.research_ctms.application.CategoryExportRepository;
import com.opeshealth.research_ctms.application.CategoryExportService;
import com.opeshealth.research_ctms.application.DispensationDataset;
import com.opeshealth.research_ctms.application.ExportService;
import com.opeshealth.research_ctms.application.PharmacyExportRepository;
import com.opeshealth.research_ctms.application.ResearchCategoryDatasets;
import com.opeshealth.research_ctms.application.ResearchRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Wiring of the category export job engine (flag {@code api.export_jobs}, default OFF). Kept apart from {@code ResearchConfig}. The signing secret is the platform's EXPORT_HMAC_MASTER_SECRET
 * ({@code opes.platform.hmac-master-secret}); while it is unset or the shipped placeholder, download references are refused.
 */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ExportJobEngineConfig {
    @Bean CategoryExportRepository categoryExportRepository(JdbcTemplate jdbc) { return new JdbcCategoryExportRepository(jdbc); }

    /** Seam: further producers are added to this map, keyed {@code category/domain}. The stored dispensations feed the FHIR R4 export (MedicationDispense) only. */
    @Bean CategoryDatasets categoryDatasets(ExportService.ExportSource patients, TenantScopedTransactions tx, PharmacyExportRepository pharmacy, Clock clock) {
        return new ResearchCategoryDatasets(patients, Map.of(), new DispensationDataset(tx, pharmacy, clock));
    }

    @Bean
    CategoryExportService categoryExportService(TenantScopedTransactions tx, CategoryExportRepository repo, ResearchRepository research, CategoryDatasets datasets, IdempotencyKeys idem, AuditRecorder audit, Clock clock,
            @Value("${opes.platform.hmac-master-secret:}") String secret,
            @Value("${opes.research.export-jobs.download-ttl-seconds:300}") long ttlSeconds,
            @Value("${opes.research.export-jobs.retention-hours:24}") long retentionHours,
            @Value("${opes.research.export-jobs.max-rows:50000}") int maxRows,
            @Value("${opes.research.export-jobs.max-bytes:52428800}") long maxBytes) {
        return new CategoryExportService(tx, repo, research, datasets, idem, audit, clock, new CategoryExportService.Settings(secret, Duration.ofSeconds(ttlSeconds), Duration.ofHours(retentionHours), maxRows, maxBytes));
    }

    @Bean
    @ConditionalOnProperty(name = "opes.jobs.enabled", havingValue = "true")
    CategoryExportJob categoryExportJob(CategoryExportService service, TenantFeatureFlags flags, @Value("${opes.jobs.batch-size:100}") int batch) {
        return new CategoryExportJob(service, ctx -> flags.isEnabled(ctx, "api.export_jobs"), batch);
    }
}
