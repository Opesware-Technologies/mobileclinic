package com.opeshealth.research_ctms.infrastructure;

import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.research_ctms.application.InKindCatalog;
import com.opeshealth.research_ctms.application.ResearchEvents;
import com.opeshealth.research_ctms.application.ResearchRepository;
import com.opeshealth.research_ctms.application.ResearchService;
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
    @Bean @ConditionalOnMissingBean(IdempotencyKeys.class) IdempotencyKeys researchIdempotencyKeys(JdbcTemplate jdbc) { return new JdbcIdempotencyKeys(jdbc); }
    @Bean ResearchRepository researchRepository(JdbcTemplate jdbc) { return new JdbcResearchRepository(jdbc); }
    @Bean ResearchEvents researchEvents(JdbcTemplate jdbc) { return new OutboxResearchEvents(jdbc); }
    @Bean InKindCatalog inKindCatalog() { return InKindCatalog.fromClasspath(); }

    @Bean
    ResearchService researchService(TenantScopedTransactions tx, ResearchRepository repo, ResearchEvents events, IdempotencyKeys idem, InKindCatalog catalog, Clock clock) { return new ResearchService(tx, repo, events, idem, catalog, clock); }
}
