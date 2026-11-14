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
    @Bean @ConditionalOnMissingBean(IdempotencyKeys.class) IdempotencyKeys governanceIdempotencyKeys(JdbcTemplate jdbc) { return new JdbcIdempotencyKeys(jdbc); }
    @Bean GovernanceRepository governanceRepository(JdbcTemplate jdbc) { return new JdbcGovernanceRepository(jdbc); }
    @Bean GovernanceEvents governanceEvents(JdbcTemplate jdbc) { return new OutboxGovernanceEvents(jdbc); }
    @Bean(name = "governancePatientDirectory") PatientDirectory governancePatientDirectory(PatientService patients) { return new PatientAccessPatientDirectory(patients); }

    @Bean AuditRepository auditRepository(JdbcTemplate jdbc) { return new JdbcAuditRepository(jdbc); }

    /** The reusable audit port other modules inject ({@code AuditTrail}). */
    @Bean
    AuditService auditService(TenantScopedTransactions tx, AuditRepository repo, Clock clock) { return new AuditService(tx, repo, clock); }

    @Bean
    FormService formService(TenantScopedTransactions tx, GovernanceRepository repo, @Qualifier("governancePatientDirectory") PatientDirectory dir, GovernanceEvents events, IdempotencyKeys idem, Clock clock) {
        return new FormService(tx, repo, dir, events, idem, clock);
    }

    @Bean
    GovernanceService governanceService(TenantScopedTransactions tx, GovernanceRepository repo, GovernanceEvents events, IdempotencyKeys idem, Clock clock) {
        return new GovernanceService(tx, repo, events, idem, clock);
    }
}

