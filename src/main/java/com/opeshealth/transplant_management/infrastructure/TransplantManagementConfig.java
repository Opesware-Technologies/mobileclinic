package com.opeshealth.transplant_management.infrastructure;

import com.opeshealth.transplant_management.application.TransplantManagementEvents;
import com.opeshealth.transplant_management.application.TransplantManagementRepository;
import com.opeshealth.transplant_management.application.TransplantManagementService;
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
public class TransplantManagementConfig {
    @Bean @ConditionalOnMissingBean Clock transplantManagementClock() { return Clock.systemUTC(); }

    @Bean
    TransplantManagementService transplantManagementService(TenantScopedTransactions tx, JdbcTemplate jdbc, PatientService patients, IdempotencyKeys idem, Clock clock, com.opeshealth.platform.application.AuditRecorder auditRecorder) {
        TransplantManagementRepository repo = new JdbcTransplantManagementRepository(jdbc);
        TransplantManagementEvents events = new OutboxTransplantManagementEvents(jdbc);
        TransplantManagementService.PatientLookup lookup = (ctx, id) -> {
            try { return patients.summary(ctx, id); }
            catch (PatientAccessException e) {
                throw switch (e.kind()) {
                    case FACILITY_FORBIDDEN -> new Failure(Failure.Kind.FACILITY_FORBIDDEN, "facility not allowed");
                    case FORBIDDEN -> new Failure(Failure.Kind.FORBIDDEN, "role not permitted");
                    default -> new Failure(Failure.Kind.INVALID, e.getMessage());
                };
            }
        };
        return new TransplantManagementService(tx, repo, lookup, events, idem, clock).withAudit(auditRecorder);
    }
}
