package com.opeshealth.dermatology_wound_care.infrastructure;

import com.opeshealth.dermatology_wound_care.application.DermatologyWoundCareEvents;
import com.opeshealth.dermatology_wound_care.application.DermatologyWoundCareRepository;
import com.opeshealth.dermatology_wound_care.application.DermatologyWoundCareService;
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
public class DermatologyWoundCareConfig {
    @Bean @ConditionalOnMissingBean Clock dermatologyWoundCareClock() { return Clock.systemUTC(); }

    @Bean
    DermatologyWoundCareService dermatologyWoundCareService(TenantScopedTransactions tx, JdbcTemplate jdbc, PatientService patients, IdempotencyKeys idem, Clock clock, com.opeshealth.platform.application.AuditRecorder auditRecorder) {
        DermatologyWoundCareRepository repo = new JdbcDermatologyWoundCareRepository(jdbc);
        DermatologyWoundCareEvents events = new OutboxDermatologyWoundCareEvents(jdbc);
        DermatologyWoundCareService.PatientLookup lookup = (ctx, id) -> {
            try { return patients.summary(ctx, id); }
            catch (PatientAccessException e) {
                throw switch (e.kind()) {
                    case FACILITY_FORBIDDEN -> new Failure(Failure.Kind.FACILITY_FORBIDDEN, "facility not allowed");
                    case FORBIDDEN -> new Failure(Failure.Kind.FORBIDDEN, "role not permitted");
                    default -> new Failure(Failure.Kind.INVALID, e.getMessage());
                };
            }
        };
        return new DermatologyWoundCareService(tx, repo, lookup, events, idem, clock).withAudit(auditRecorder);
    }
}
