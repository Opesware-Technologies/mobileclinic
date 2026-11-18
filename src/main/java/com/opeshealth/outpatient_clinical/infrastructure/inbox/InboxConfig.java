package com.opeshealth.outpatient_clinical.infrastructure.inbox;

import com.opeshealth.outpatient_clinical.application.OutpatientEvents;
import com.opeshealth.outpatient_clinical.application.PatientDirectory;
import com.opeshealth.outpatient_clinical.application.inbox.InboxService;
import com.opeshealth.outpatient_clinical.application.inbox.InboxRuleService;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** Wires the module 6 clinician inbox (D505). */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class InboxConfig {
    @Bean
    InboxService inboxService(TenantScopedTransactions tx, JdbcTemplate jdbc, @Qualifier("outpatientPatientDirectory") PatientDirectory dir, OutpatientEvents events, IdempotencyKeys idem, Clock clock) {
        return new InboxService(tx, new JdbcInboxRepository(jdbc), dir, events, idem, clock);
    }

    @Bean
    InboxRuleService inboxRuleService(TenantScopedTransactions tx, JdbcTemplate jdbc, @Qualifier("outpatientPatientDirectory") PatientDirectory dir, OutpatientEvents events, Clock clock,
                                      com.opeshealth.platform.application.AuditRecorder audit) {
        return new InboxRuleService(tx, new JdbcInboxRuleRepository(jdbc), new JdbcInboxRepository(jdbc), dir, events, clock).withAudit(audit);
    }
}
