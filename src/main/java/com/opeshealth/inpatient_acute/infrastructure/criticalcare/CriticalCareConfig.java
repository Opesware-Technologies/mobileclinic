package com.opeshealth.inpatient_acute.infrastructure.criticalcare;

import com.opeshealth.inpatient_acute.application.InpatientEvents;
import com.opeshealth.inpatient_acute.application.PatientDirectory;
import com.opeshealth.inpatient_acute.application.criticalcare.CriticalCareRecords;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.records.ClinicalRecordService;
import com.opeshealth.platform.application.records.ClinicalRecordStore;
import com.opeshealth.platform.application.records.RecordPatients;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wiring of module 21 records onto the shared generic clinical record service, the module's own PatientDirectory port and outbox. */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class CriticalCareConfig {
    @Autowired private AuditRecorder auditRecorder;

    @Bean(name = "criticalCareRecordService")
    ClinicalRecordService criticalCareRecordService(TenantScopedTransactions tx, ClinicalRecordStore store, @Qualifier("inpatientPatientDirectory") PatientDirectory dir, InpatientEvents events, IdempotencyKeys idem, Clock clock) {
        return new ClinicalRecordService(CriticalCareRecords.FORM_RECORDS, tx, store, (ctx, id) -> dir.find(ctx, id).map(p -> new RecordPatients.Located(p.id(), p.facilityId())), events::publish, idem, clock)
                .withAudit(auditRecorder);
    }
}
