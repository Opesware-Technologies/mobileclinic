package com.opeshealth.outpatient_clinical.infrastructure.emergency;

import com.opeshealth.outpatient_clinical.application.OutpatientEvents;
import com.opeshealth.outpatient_clinical.application.PatientDirectory;
import com.opeshealth.outpatient_clinical.application.emergency.BroadcastService;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** Wires the module 20 emergency broadcast. */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class BroadcastConfig {
    @Bean
    BroadcastService broadcastService(TenantScopedTransactions tx, JdbcTemplate jdbc, @Qualifier("outpatientPatientDirectory") PatientDirectory dir, OutpatientEvents events, IdempotencyKeys idem, Clock clock, AuditRecorder audit) {
        return new BroadcastService(tx, new JdbcBroadcastRepository(jdbc), dir, events, idem, clock).withAudit(audit);
    }
}
