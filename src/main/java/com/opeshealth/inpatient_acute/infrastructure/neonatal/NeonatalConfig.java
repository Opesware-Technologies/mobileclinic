package com.opeshealth.inpatient_acute.infrastructure.neonatal;

import com.opeshealth.inpatient_acute.application.InpatientEvents;
import com.opeshealth.inpatient_acute.application.PatientDirectory;
import com.opeshealth.inpatient_acute.application.neonatal.NeonatalRecords;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.records.ClinicalRecordService;
import com.opeshealth.platform.application.records.ClinicalRecordStore;
import com.opeshealth.platform.application.records.RecordPatients;
import com.opeshealth.platform.infrastructure.persistence.JdbcClinicalRecordStore;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** Wiring of Paediatrics, Neonatology & NICU records (module 24) (D512) onto the shared generic clinical record service, the module's own PatientDirectory port and outbox. */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class NeonatalConfig {
    @Autowired private AuditRecorder auditRecorder;

    @Bean @ConditionalOnMissingBean(ClinicalRecordStore.class) ClinicalRecordStore neonatalClinicalRecordStore(JdbcTemplate jdbc) { return new JdbcClinicalRecordStore(jdbc); }

    @Bean(name = "neonatalRecordService")
    ClinicalRecordService neonatalRecordService(TenantScopedTransactions tx, ClinicalRecordStore store, @Qualifier("inpatientPatientDirectory") PatientDirectory dir, InpatientEvents events, IdempotencyKeys idem, Clock clock) {
        return new ClinicalRecordService(NeonatalRecords.FORM_RECORDS, tx, store, (ctx, id) -> dir.find(ctx, id).map(p -> new RecordPatients.Located(p.id(), p.facilityId())), events::publish, idem, clock)
                .withAudit(auditRecorder);
    }
}
