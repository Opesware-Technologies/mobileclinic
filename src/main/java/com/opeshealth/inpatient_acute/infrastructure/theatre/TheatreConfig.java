package com.opeshealth.inpatient_acute.infrastructure.theatre;

import com.opeshealth.inpatient_acute.application.InpatientEvents;
import com.opeshealth.inpatient_acute.application.PatientDirectory;
import com.opeshealth.inpatient_acute.application.theatre.TheatreRecords;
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

/** Wiring of Operating Theatre, Anaesthesia & Surgery records (module 22) (D512) onto the shared generic clinical record service, the module's own PatientDirectory port and outbox. */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class TheatreConfig {
    @Autowired private AuditRecorder auditRecorder;

    @Bean(name = "theatreRecordService")
    ClinicalRecordService theatreRecordService(TenantScopedTransactions tx, ClinicalRecordStore store, @Qualifier("inpatientPatientDirectory") PatientDirectory dir, InpatientEvents events, IdempotencyKeys idem, Clock clock) {
        return new ClinicalRecordService(TheatreRecords.FORM_RECORDS, tx, store, (ctx, id) -> dir.find(ctx, id).map(p -> new RecordPatients.Located(p.id(), p.facilityId())), events::publish, idem, clock)
                .withAudit(auditRecorder);
    }
    @Bean(name = "theatreCaseService")
    ClinicalRecordService theatreCaseService(TenantScopedTransactions tx, ClinicalRecordStore store, @Qualifier("inpatientPatientDirectory") PatientDirectory dir, InpatientEvents events, IdempotencyKeys idem, Clock clock) {
        return new ClinicalRecordService(TheatreRecords.CASES, tx, store, (ctx, id) -> dir.find(ctx, id).map(p -> new RecordPatients.Located(p.id(), p.facilityId())), events::publish, idem, clock)
                .withAudit(auditRecorder);
    }
}
