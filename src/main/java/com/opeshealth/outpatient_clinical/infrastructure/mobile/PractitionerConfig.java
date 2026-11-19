package com.opeshealth.outpatient_clinical.infrastructure.mobile;

import com.opeshealth.outpatient_clinical.application.OutpatientEvents;
import com.opeshealth.outpatient_clinical.application.mobile.PractitionerService;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** Wires the mobile practitioner dashboard and result acknowledgement (flag api.mobile_practitioner). */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PractitionerConfig {
    @Bean
    PractitionerService practitionerService(TenantScopedTransactions tx, JdbcTemplate jdbc, OutpatientEvents events, IdempotencyKeys idem, AuditRecorder audit, Clock clock) {
        return new PractitionerService(tx, new JdbcPractitionerReadModel(jdbc), events, idem, audit, clock);
    }
}
