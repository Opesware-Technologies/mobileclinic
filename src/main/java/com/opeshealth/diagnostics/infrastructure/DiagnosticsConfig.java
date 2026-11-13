package com.opeshealth.diagnostics.infrastructure;

import com.opeshealth.diagnostics.application.DiagnosticsEvents;
import com.opeshealth.diagnostics.application.DiagnosticsRepository;
import com.opeshealth.diagnostics.application.LabService;
import com.opeshealth.diagnostics.application.PatientDirectory;
import com.opeshealth.diagnostics.application.RadiologyService;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class DiagnosticsConfig {
    @Bean @ConditionalOnMissingBean Clock diagnosticsClock() { return Clock.systemUTC(); }
    @Bean @ConditionalOnMissingBean(IdempotencyKeys.class) IdempotencyKeys diagnosticsIdempotencyKeys(JdbcTemplate jdbc) { return new JdbcIdempotencyKeys(jdbc); }
    @Bean DiagnosticsRepository diagnosticsRepository(JdbcTemplate jdbc) { return new JdbcDiagnosticsRepository(jdbc); }
    @Bean DiagnosticsEvents diagnosticsEvents(JdbcTemplate jdbc) { return new OutboxDiagnosticsEvents(jdbc); }
    @Bean(name = "diagnosticsPatientDirectory") PatientDirectory diagnosticsPatientDirectory(PatientService patients) { return new PatientAccessPatientDirectory(patients); }

    /** Accession/study numbering starts are configurable placeholders (TypeScript seeded at 81 / 41); see D34. */
    @Bean
    LabService labService(TenantScopedTransactions tx, DiagnosticsRepository repo, @org.springframework.beans.factory.annotation.Qualifier("diagnosticsPatientDirectory") PatientDirectory dir, DiagnosticsEvents events,
                          IdempotencyKeys idem, Clock clock, @Value("${opes.diagnostics.accession-start:81}") long start) {
        return new LabService(tx, repo, dir, events, idem, clock, start);
    }

    @Bean
    RadiologyService radiologyService(TenantScopedTransactions tx, DiagnosticsRepository repo, @org.springframework.beans.factory.annotation.Qualifier("diagnosticsPatientDirectory") PatientDirectory dir,
                                      DiagnosticsEvents events, IdempotencyKeys idem, Clock clock, @Value("${opes.diagnostics.study-start:41}") long start) {
        return new RadiologyService(tx, repo, dir, events, idem, clock, start);
    }
}
