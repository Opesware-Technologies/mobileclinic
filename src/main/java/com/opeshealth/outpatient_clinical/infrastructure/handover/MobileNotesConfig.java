package com.opeshealth.outpatient_clinical.infrastructure.handover;

import com.opeshealth.outpatient_clinical.application.OutpatientEvents;
import com.opeshealth.outpatient_clinical.application.PatientDirectory;
import com.opeshealth.outpatient_clinical.application.handover.MobileNotesService;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** Wires shift handover (SBAR) and mobile progress notes (flag api.mobile_practitioner). */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MobileNotesConfig {
    @Bean
    MobileNotesService mobileNotesService(TenantScopedTransactions tx, JdbcTemplate jdbc, @Qualifier("outpatientPatientDirectory") PatientDirectory dir, OutpatientEvents events,
                                          IdempotencyKeys idem, AuditRecorder audit, Clock clock) {
        return new MobileNotesService(tx, new JdbcMobileNotesRepository(jdbc), dir, events, idem, audit, clock);
    }
}
