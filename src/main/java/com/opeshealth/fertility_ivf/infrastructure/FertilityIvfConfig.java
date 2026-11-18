package com.opeshealth.fertility_ivf.infrastructure;

import com.opeshealth.fertility_ivf.application.FertilityIvfEvents;
import com.opeshealth.fertility_ivf.application.FertilityIvfRepository;
import com.opeshealth.fertility_ivf.application.FertilityIvfService;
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
public class FertilityIvfConfig {
    @Bean @ConditionalOnMissingBean Clock fertilityIvfClock() { return Clock.systemUTC(); }

    @Bean
    FertilityIvfService fertilityIvfService(TenantScopedTransactions tx, JdbcTemplate jdbc, PatientService patients, IdempotencyKeys idem, Clock clock, com.opeshealth.platform.application.AuditRecorder auditRecorder) {
        FertilityIvfRepository repo = new JdbcFertilityIvfRepository(jdbc);
        FertilityIvfEvents events = new OutboxFertilityIvfEvents(jdbc);
        FertilityIvfService.PatientLookup lookup = (ctx, id) -> {
            try { return patients.summary(ctx, id); }
            catch (PatientAccessException e) {
                throw switch (e.kind()) {
                    case FACILITY_FORBIDDEN -> new Failure(Failure.Kind.FACILITY_FORBIDDEN, "facility not allowed");
                    case FORBIDDEN -> new Failure(Failure.Kind.FORBIDDEN, "role not permitted");
                    default -> new Failure(Failure.Kind.INVALID, e.getMessage());
                };
            }
        };
        return new FertilityIvfService(tx, repo, lookup, events, idem, clock).withAudit(auditRecorder);
    }
}
