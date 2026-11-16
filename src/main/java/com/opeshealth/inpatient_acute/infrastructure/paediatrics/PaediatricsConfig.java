package com.opeshealth.inpatient_acute.infrastructure.paediatrics;

import com.opeshealth.inpatient_acute.application.paediatrics.PaediatricReferenceRepository;
import com.opeshealth.inpatient_acute.application.paediatrics.PaediatricsService;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** Wiring of the module 24 paediatric growth and immunisation reference service (clinic-imported tables). */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PaediatricsConfig {
    @Bean PaediatricReferenceRepository paediatricReferenceRepository(JdbcTemplate jdbc) { return new JdbcPaediatricReferenceRepository(jdbc); }

    @Bean
    PaediatricsService paediatricsService(TenantScopedTransactions tx, PaediatricReferenceRepository repo, IdempotencyKeys idem, Clock clock, AuditRecorder audit) {
        return new PaediatricsService(tx, repo, idem, clock).withAudit(audit);
    }
}
