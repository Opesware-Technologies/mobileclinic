package com.opeshealth.specialties.infrastructure.clinicforms;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.specialties.application.PatientDirectory;
import com.opeshealth.specialties.application.SpecialtiesEvents;
import com.opeshealth.specialties.application.clinicforms.ClinicFormRepository;
import com.opeshealth.specialties.application.clinicforms.ClinicFormService;
import com.opeshealth.specialties.application.clinicforms.ClinicFormSpec;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** Wiring of the Pass 11a specialty clinic-forms modules (D536): one service per module spec, all on the shared adapter. */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ClinicFormsConfig {
    private final TenantScopedTransactions tx;
    private final PatientDirectory patients;
    private final SpecialtiesEvents events;
    private final IdempotencyKeys idem;
    private final Clock clock;
    private final AuditRecorder audit;
    private final ClinicFormRepository repo;

    public ClinicFormsConfig(TenantScopedTransactions tx, @Qualifier("specialtiesPatientDirectory") PatientDirectory patients, SpecialtiesEvents events, IdempotencyKeys idem,
                             Clock clock, AuditRecorder audit, JdbcTemplate jdbc) {
        this.tx = tx; this.patients = patients; this.events = events; this.idem = idem; this.clock = clock; this.audit = audit;
        this.repo = new JdbcClinicFormRepository(jdbc);
    }

    private ClinicFormService of(ClinicFormSpec spec) { return new ClinicFormService(spec, tx, repo, patients, events, idem, clock).withAudit(audit); }

    @Bean ClinicFormService rehabilitationFormService() { return of(com.opeshealth.specialties.application.rehabilitation.RehabilitationForms.SPEC); }
    @Bean ClinicFormService neurologyFormService() { return of(com.opeshealth.specialties.application.neurology.NeurologyForms.SPEC); }
    @Bean ClinicFormService cardiologyFormService() { return of(com.opeshealth.specialties.application.cardiology.CardiologyForms.SPEC); }
    @Bean ClinicFormService nephrologyFormService() { return of(com.opeshealth.specialties.application.nephrology.NephrologyForms.SPEC); }
    @Bean ClinicFormService behaviouralHealthFormService() { return of(com.opeshealth.specialties.application.behavioural.BehaviouralHealthForms.SPEC); }
}
