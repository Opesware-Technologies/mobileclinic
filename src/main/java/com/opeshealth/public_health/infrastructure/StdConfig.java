package com.opeshealth.public_health.infrastructure;

import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.public_health.application.StdRepository;
import com.opeshealth.public_health.application.StdService;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class StdConfig {
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.platform.application.AuditRecorder auditRecorder;

    @Bean StdRepository stdRepository(JdbcTemplate jdbc) { return new JdbcStdRepository(jdbc); }

    @Bean
    StdService stdService(TenantScopedTransactions tx, StdRepository repo, JdbcTemplate jdbc, IdempotencyKeys idem, Clock clock,
                          com.opeshealth.inpatient_acute.application.paediatrics.PaediatricsService paediatrics) {
        return new StdService(tx, repo, new OutboxStdEvents(jdbc), idem, clock).withAudit(auditRecorder).withImmunisationSchedule(new PaediatricImmunisationScheduleSource(paediatrics));
    }
}
