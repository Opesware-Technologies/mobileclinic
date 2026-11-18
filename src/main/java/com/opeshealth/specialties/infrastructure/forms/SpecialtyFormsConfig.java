package com.opeshealth.specialties.infrastructure.forms;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.specialties.application.PatientDirectory;
import com.opeshealth.specialties.application.SpecialtiesEvents;
import com.opeshealth.specialties.application.ent.EntModule;
import com.opeshealth.specialties.application.oncology.OncologyModule;
import com.opeshealth.specialties.application.dental.DentalModule;
import com.opeshealth.specialties.application.ophthalmology.OphthalmologyModule;
import com.opeshealth.specialties.application.forms.SpecialtyFormsRepository;
import com.opeshealth.specialties.application.forms.SpecialtyFormsService;
import com.opeshealth.specialties.application.forms.SpecialtyModule;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** Wiring of the Pass 11a specialty clinic modules (one service per module over the shared form-record engine). */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class SpecialtyFormsConfig {
    private final TenantScopedTransactions tx;
    private final PatientDirectory patients;
    private final SpecialtiesEvents events;
    private final IdempotencyKeys idem;
    private final Clock clock;
    private final AuditRecorder audit;

    public SpecialtyFormsConfig(TenantScopedTransactions tx, @Qualifier("specialtiesPatientDirectory") PatientDirectory patients, SpecialtiesEvents events, IdempotencyKeys idem, Clock clock, AuditRecorder audit) {
        this.tx = tx; this.patients = patients; this.events = events; this.idem = idem; this.clock = clock; this.audit = audit;
    }

    @Bean SpecialtyFormsRepository specialtyFormsRepository(JdbcTemplate jdbc) { return new JdbcSpecialtyFormsRepository(jdbc); }

    private SpecialtyFormsService service(SpecialtyModule m, SpecialtyFormsRepository repo) {
        return new SpecialtyFormsService(m, tx, repo, patients, events, idem, clock).withAudit(audit);
    }

    @Bean SpecialtyFormsService entFormsService(SpecialtyFormsRepository repo) { return service(EntModule.SPEC, repo); }
    @Bean SpecialtyFormsService ophthalmologyFormsService(SpecialtyFormsRepository repo) { return service(OphthalmologyModule.SPEC, repo); }
    @Bean SpecialtyFormsService dentalFormsService(SpecialtyFormsRepository repo) { return service(DentalModule.SPEC, repo); }
    @Bean com.opeshealth.specialties.application.oncology.RegimenRepository oncologyRegimenRepository(JdbcTemplate jdbc) {
        return new com.opeshealth.specialties.infrastructure.oncology.JdbcRegimenRepository(jdbc);
    }

    @Bean com.opeshealth.specialties.application.oncology.RegimenCatalogueService regimenCatalogueService(com.opeshealth.specialties.application.oncology.RegimenRepository regimens) {
        return new com.opeshealth.specialties.application.oncology.RegimenCatalogueService(tx, regimens, events, idem, clock).withAudit(audit);
    }

    @Bean SpecialtyFormsService oncologyFormsService(SpecialtyFormsRepository repo, com.opeshealth.specialties.application.oncology.RegimenRepository regimens) {
        return service(OncologyModule.SPEC, repo).withRegimens(regimens);
    }

    @Bean com.opeshealth.specialties.application.oncology.OncologyReferenceRepository oncologyReferenceRepository(JdbcTemplate jdbc) {
        return new com.opeshealth.specialties.infrastructure.oncology.JdbcOncologyReferenceRepository(jdbc);
    }

    /** Module 28 TNM grouping, CTCAE grading and ICD-O format check over clinic-imported reference sets. */
    @Bean com.opeshealth.specialties.application.oncology.OncologyReferenceService oncologyReferenceService(com.opeshealth.specialties.application.oncology.OncologyReferenceRepository repo) {
        return new com.opeshealth.specialties.application.oncology.OncologyReferenceService(tx, repo, patients, events, idem, clock).withAudit(audit);
    }
}
