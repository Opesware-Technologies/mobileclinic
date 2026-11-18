package com.opeshealth.forensic_medico_legal.infrastructure;

import com.opeshealth.forensic_medico_legal.application.ForensicMedicoLegalEvents;
import com.opeshealth.forensic_medico_legal.application.ForensicMedicoLegalRepository;
import com.opeshealth.forensic_medico_legal.application.ForensicMedicoLegalService;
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
public class ForensicMedicoLegalConfig {
    @Bean @ConditionalOnMissingBean Clock forensicMedicoLegalClock() { return Clock.systemUTC(); }

    @Bean
    ForensicMedicoLegalService forensicMedicoLegalService(TenantScopedTransactions tx, JdbcTemplate jdbc, PatientService patients, IdempotencyKeys idem, Clock clock, com.opeshealth.platform.application.AuditRecorder auditRecorder) {
        ForensicMedicoLegalRepository repo = new JdbcForensicMedicoLegalRepository(jdbc);
        ForensicMedicoLegalEvents events = new OutboxForensicMedicoLegalEvents(jdbc);
        ForensicMedicoLegalService.PatientLookup lookup = (ctx, id) -> {
            try { return patients.summary(ctx, id); }
            catch (PatientAccessException e) {
                throw switch (e.kind()) {
                    case FACILITY_FORBIDDEN -> new Failure(Failure.Kind.FACILITY_FORBIDDEN, "facility not allowed");
                    case FORBIDDEN -> new Failure(Failure.Kind.FORBIDDEN, "role not permitted");
                    default -> new Failure(Failure.Kind.INVALID, e.getMessage());
                };
            }
        };
        return new ForensicMedicoLegalService(tx, repo, lookup, events, idem, clock).withAudit(auditRecorder);
    }
}
