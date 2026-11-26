package com.opeshealth.outpatient_clinical.infrastructure.flow;

import com.opeshealth.outpatient_clinical.application.OutpatientEvents;
import com.opeshealth.outpatient_clinical.application.PatientDirectory;
import com.opeshealth.outpatient_clinical.application.flow.*;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** Wires G1 modules 2 and 3 (D1300-D1309). */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class FlowConfig {
    @Bean FlowSettingsService flowSettingsService(TenantScopedTransactions tx, JdbcTemplate jdbc, Clock clock, AuditRecorder audit) {
        return new FlowSettingsService(tx, new JdbcFlowSettingsRepository(jdbc), clock).withAudit(audit);
    }
    @Bean SchedulingService schedulingService(TenantScopedTransactions tx, JdbcTemplate jdbc, FlowSettingsService s, @Qualifier("outpatientPatientDirectory") PatientDirectory dir, OutpatientEvents ev, IdempotencyKeys idem, Clock clock, AuditRecorder audit,
                                                com.opeshealth.patient_access.application.PortalService portal,
                                                org.springframework.beans.factory.ObjectProvider<com.opeshealth.workforce.application.StaffDirectory> staff,
                                                org.springframework.beans.factory.ObjectProvider<com.opeshealth.hospital_operations.application.ResourceDirectory> rooms) {
        return new SchedulingService(tx, new JdbcSchedulingRepository(jdbc), s, dir, ev, idem, clock).withAudit(audit)
                .withPortal(new com.opeshealth.outpatient_clinical.infrastructure.PatientAccessPortalLinks(portal))
                .withDirectory(new com.opeshealth.outpatient_clinical.infrastructure.DirectoryClinicDirectory(staff.getIfAvailable(), rooms.getIfAvailable()));
    }
    @Bean QueueService queueService(TenantScopedTransactions tx, JdbcTemplate jdbc, FlowSettingsService s, @Qualifier("outpatientPatientDirectory") PatientDirectory dir, OutpatientEvents ev, IdempotencyKeys idem, Clock clock, AuditRecorder audit) {
        return new QueueService(tx, new JdbcQueueRepository(jdbc), s, dir, ev, idem, clock).withAudit(audit)
                .withStaff((t, subject, facility) -> Boolean.TRUE.equals(jdbc.queryForObject(
                        "select exists (select 1 from platform.user_memberships where tenant_id = ? and subject_id = ? and status = 'active' and (? = any (facility_ids) or '*' = any (facility_ids)))",
                        Boolean.class, t, subject, facility)));
    }
}
