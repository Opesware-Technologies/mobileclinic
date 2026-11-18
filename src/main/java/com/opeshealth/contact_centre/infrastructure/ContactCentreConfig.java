package com.opeshealth.contact_centre.infrastructure;

import com.opeshealth.contact_centre.application.ContactCentreEvents;
import com.opeshealth.contact_centre.application.ContactCentreRepository;
import com.opeshealth.contact_centre.application.ContactCentreService;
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
public class ContactCentreConfig {
    @Bean @ConditionalOnMissingBean Clock contactCentreClock() { return Clock.systemUTC(); }

    @Bean
    ContactCentreService contactCentreService(TenantScopedTransactions tx, JdbcTemplate jdbc, PatientService patients, IdempotencyKeys idem, Clock clock, com.opeshealth.platform.application.AuditRecorder auditRecorder) {
        ContactCentreRepository repo = new JdbcContactCentreRepository(jdbc);
        ContactCentreEvents events = new OutboxContactCentreEvents(jdbc);
        ContactCentreService.PatientLookup lookup = (ctx, id) -> {
            try { return patients.summary(ctx, id); }
            catch (PatientAccessException e) {
                throw switch (e.kind()) {
                    case FACILITY_FORBIDDEN -> new Failure(Failure.Kind.FACILITY_FORBIDDEN, "facility not allowed");
                    case FORBIDDEN -> new Failure(Failure.Kind.FORBIDDEN, "role not permitted");
                    default -> new Failure(Failure.Kind.INVALID, e.getMessage());
                };
            }
        };
        return new ContactCentreService(tx, repo, lookup, events, idem, clock).withAudit(auditRecorder);
    }
}
