package com.opeshealth.outpatient_clinical.infrastructure.draft;

import com.opeshealth.outpatient_clinical.application.OutpatientEvents;
import com.opeshealth.outpatient_clinical.application.PatientDirectory;
import com.opeshealth.outpatient_clinical.application.draft.ClinicalDraftService;
import com.opeshealth.outpatient_clinical.application.handover.MobileNotesService;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.handoff.DeviceLinkLookup;
import com.opeshealth.platform.application.handoff.HandoffResources;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** Wires server drafts + editing lease (flag api.mobile_practitioner) and the outpatient resource resolver used by the platform handoff transfers. */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ClinicalDraftConfig {
    @Bean
    ClinicalDraftService clinicalDraftService(TenantScopedTransactions tx, JdbcTemplate jdbc, MobileNotesService notes, @Qualifier("outpatientPatientDirectory") PatientDirectory dir,
                                              DeviceLinkLookup links, OutpatientEvents events, AuditRecorder audit, Clock clock,
                                              @Value("${opes.handoff.lease-seconds:60}") long leaseSeconds) {
        return new ClinicalDraftService(tx, new JdbcClinicalDraftRepository(jdbc), notes, dir, links, events, audit, clock, Duration.ofSeconds(Math.max(15, Math.min(leaseSeconds, 600))));
    }

    @Bean
    HandoffResources outpatientHandoffResources(JdbcTemplate jdbc) { return new JdbcHandoffResources(jdbc); }
}
