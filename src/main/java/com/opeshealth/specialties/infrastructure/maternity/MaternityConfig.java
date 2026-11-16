package com.opeshealth.specialties.infrastructure.maternity;

import com.opeshealth.specialties.application.SpecialtiesEvents;
import com.opeshealth.specialties.application.PatientDirectory;
import com.opeshealth.specialties.application.maternity.MaternityRecords;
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

/** Wiring of module 23 records onto the shared generic clinical record service, the module's own PatientDirectory port and outbox. */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MaternityConfig {
    @Autowired private AuditRecorder auditRecorder;

    @Bean(name = "maternityRecordService")
    ClinicalRecordService maternityRecordService(TenantScopedTransactions tx, ClinicalRecordStore store, @Qualifier("specialtiesPatientDirectory") PatientDirectory dir, SpecialtiesEvents events, IdempotencyKeys idem, Clock clock) {
        return new ClinicalRecordService(MaternityRecords.FORM_RECORDS, tx, store, (ctx, id) -> dir.find(ctx, id).map(p -> new RecordPatients.Located(p.id(), p.facilityId())), events::publish, idem, clock)
                .withAudit(auditRecorder);
    }
}
