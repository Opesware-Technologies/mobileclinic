package com.opeshealth.sports_pain_integrative.infrastructure;

import com.opeshealth.sports_pain_integrative.application.SportsPainIntegrativeEvents;
import com.opeshealth.sports_pain_integrative.application.SportsPainIntegrativeRepository;
import com.opeshealth.sports_pain_integrative.application.SportsPainIntegrativeService;
import com.opeshealth.patient_access.application.PatientAccessException;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class SportsPainIntegrativeConfig {
    @Bean @ConditionalOnMissingBean Clock sportsPainIntegrativeClock() { return Clock.systemUTC(); }

    @Bean
    SportsPainIntegrativeService sportsPainIntegrativeService(TenantScopedTransactions tx, JdbcTemplate jdbc, PatientService patients, IdempotencyKeys idem, Clock clock, com.opeshealth.platform.application.AuditRecorder auditRecorder) {
        SportsPainIntegrativeRepository repo = new JdbcSportsPainIntegrativeRepository(jdbc);
        SportsPainIntegrativeEvents events = new OutboxSportsPainIntegrativeEvents(jdbc);
        SportsPainIntegrativeService.PatientLookup lookup = (ctx, id) -> {
            try { return patients.summary(ctx, id); }
            catch (PatientAccessException e) {
                throw switch (e.kind()) {
                    case FACILITY_FORBIDDEN -> new Failure(Failure.Kind.FACILITY_FORBIDDEN, "facility not allowed");
                    case FORBIDDEN -> new Failure(Failure.Kind.FORBIDDEN, "role not permitted");
                    default -> new Failure(Failure.Kind.INVALID, e.getMessage());
                };
            }
        };
        return new SportsPainIntegrativeService(tx, repo, lookup, events, idem, clock).withAudit(auditRecorder);
    }
}
