package com.opeshealth.outpatient_clinical.infrastructure.emergency;

import com.opeshealth.outpatient_clinical.application.OutpatientEvents;
import com.opeshealth.outpatient_clinical.application.PatientDirectory;
import com.opeshealth.outpatient_clinical.application.emergency.EmergencyRecords;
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

/** Wiring of Emergency Department records (module 20) (D512) onto the shared generic clinical record service, the module's own PatientDirectory port and outbox. */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class EmergencyConfig {
    @Autowired private AuditRecorder auditRecorder;

    @Bean(name = "emergencyRecordService")
    ClinicalRecordService emergencyRecordService(TenantScopedTransactions tx, ClinicalRecordStore store, @Qualifier("outpatientPatientDirectory") PatientDirectory dir, OutpatientEvents events, IdempotencyKeys idem, Clock clock) {
        return new ClinicalRecordService(EmergencyRecords.FORM_RECORDS, tx, store, (ctx, id) -> dir.find(ctx, id).map(p -> new RecordPatients.Located(p.id(), p.facilityId())), events::publish, idem, clock)
                .withAudit(auditRecorder);
    }
    @Bean(name = "emergencyVisitService")
    ClinicalRecordService emergencyVisitService(TenantScopedTransactions tx, ClinicalRecordStore store, @Qualifier("outpatientPatientDirectory") PatientDirectory dir, OutpatientEvents events, IdempotencyKeys idem, Clock clock) {
        return new ClinicalRecordService(EmergencyRecords.VISITS, tx, store, (ctx, id) -> dir.find(ctx, id).map(p -> new RecordPatients.Located(p.id(), p.facilityId())), events::publish, idem, clock)
                .withAudit(auditRecorder);
    }
}
