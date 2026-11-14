package com.opeshealth.diagnostics.infrastructure.bloodbank;

import com.opeshealth.diagnostics.application.DiagnosticsEvents;
import com.opeshealth.diagnostics.application.PatientDirectory;
import com.opeshealth.diagnostics.application.bloodbank.BloodBankRecords;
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

/** Wiring of Blood Bank & Transfusion records (module 17) (D512) onto the shared generic clinical record service, the module's own PatientDirectory port and outbox. */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class BloodBankConfig {
    @Autowired private AuditRecorder auditRecorder;

    @Bean @ConditionalOnMissingBean(ClinicalRecordStore.class) ClinicalRecordStore bloodbankClinicalRecordStore(JdbcTemplate jdbc) { return new JdbcClinicalRecordStore(jdbc); }

    @Bean(name = "bloodBankRecordService")
    ClinicalRecordService bloodBankRecordService(TenantScopedTransactions tx, ClinicalRecordStore store, @Qualifier("diagnosticsPatientDirectory") PatientDirectory dir, DiagnosticsEvents events, IdempotencyKeys idem, Clock clock) {
        return new ClinicalRecordService(BloodBankRecords.FORM_RECORDS, tx, store, (ctx, id) -> dir.find(ctx, id).map(p -> new RecordPatients.Located(p.id(), p.facilityId())), events::publish, idem, clock)
                .withAudit(auditRecorder);
    }
    @Bean(name = "bloodUnitService")
    ClinicalRecordService bloodUnitService(TenantScopedTransactions tx, ClinicalRecordStore store, @Qualifier("diagnosticsPatientDirectory") PatientDirectory dir, DiagnosticsEvents events, IdempotencyKeys idem, Clock clock) {
        return new ClinicalRecordService(BloodBankRecords.UNITS, tx, store, (ctx, id) -> dir.find(ctx, id).map(p -> new RecordPatients.Located(p.id(), p.facilityId())), events::publish, idem, clock)
                .withAudit(auditRecorder);
    }
}
