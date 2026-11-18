package com.opeshealth.analytics_ai.infrastructure;

import com.opeshealth.analytics_ai.application.AiGovernanceService;
import com.opeshealth.analytics_ai.application.AiNerScrubService;
import com.opeshealth.analytics_ai.application.AiPorts.AiAuditPort;
import com.opeshealth.analytics_ai.application.AiPorts.AiModelPort;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.TenantScopedTransactions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Wiring. No model is ever called from this repository: unless a deployment supplies its own {@link AiModelPort} bean the default port fails closed, and the
 * model name comes from OPES_AI_MODEL (TypeScript hard-coded a model id). Real model integration is an owner decision (docs/CLINICAL_REVIEW_TODO.md).
 */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class AnalyticsAiConfig {
    @Bean @ConditionalOnMissingBean(AiAuditPort.class) AiAuditPort aiAuditPort(TenantScopedTransactions tx, JdbcTemplate jdbc) { return new JdbcAiAudit(tx, jdbc); }

    @Bean @ConditionalOnMissingBean(AiModelPort.class)
    AiModelPort aiModelPort(@Value("${opes.ai.adapter:none}") String adapter, @Value("${opes.ai.provider.endpoint:}") String endpoint, @Value("${opes.ai.provider.credential-ref:}") String credentialRef) {
        return switch (adapter.toLowerCase()) {
            case "mock" -> new MockAiModelAdapter();
            case "provider" -> new ProviderAiModelAdapter(endpoint, credentialRef);
            default -> (model, prompt) -> { throw new com.opeshealth.analytics_ai.application.AiNotConfiguredException("no AI model integration is configured"); };
        };
    }

    @Bean @ConditionalOnMissingBean
    com.opeshealth.analytics_ai.application.AiSuggestionService aiSuggestionService(TenantFeatureFlags flags, TenantScopedTransactions tx, JdbcTemplate jdbc, AiModelPort model,
            com.opeshealth.platform.application.AuditRecorder audit, @Value("${OPES_AI_MODEL:}") String modelName, @Value("${opes.ai.adapter:none}") String adapter) {
        return new com.opeshealth.analytics_ai.application.AiSuggestionService(flags, tx, new JdbcAiSuggestionStore(jdbc), model, audit, modelName, adapter.toLowerCase());
    }

    @Bean @ConditionalOnMissingBean
    AiNerScrubService aiNerScrubService(TenantFeatureFlags flags, AiModelPort model, AiAuditPort audit, @Value("${OPES_AI_MODEL:}") String modelName) {
        return new AiNerScrubService(flags, model, audit, modelName);
    }

    @Bean @ConditionalOnMissingBean
    AiGovernanceService aiGovernanceService(TenantFeatureFlags flags, TenantScopedTransactions tx, JdbcTemplate jdbc, com.opeshealth.platform.application.AuditRecorder audit) {
        return new AiGovernanceService(flags, tx, new JdbcAiGovernanceStore(jdbc), audit);
    }

    /** Module 82 population health read model (flag api.analytics_bi). */
    @Bean
    com.opeshealth.analytics_ai.application.PopulationReadModelService populationReadModelService(TenantScopedTransactions tx, JdbcTemplate jdbc, com.opeshealth.platform.application.AuditRecorder audit) {
        return new com.opeshealth.analytics_ai.application.PopulationReadModelService(tx, new JdbcPopulationReadModel(jdbc), audit);
    }

    /** Clinical and operational reports (flag api.analytics_bi). */
    @Bean
    com.opeshealth.analytics_ai.application.ClinicalReportsService clinicalReportsService(TenantScopedTransactions tx, JdbcTemplate jdbc) {
        return new com.opeshealth.analytics_ai.application.ClinicalReportsService(tx, new JdbcClinicalReportsReadModel(jdbc), java.time.Clock.systemUTC());
    }
}
