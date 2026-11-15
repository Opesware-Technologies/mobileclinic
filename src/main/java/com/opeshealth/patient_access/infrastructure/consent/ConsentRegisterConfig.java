package com.opeshealth.patient_access.infrastructure.consent;

import com.opeshealth.patient_access.application.PatientAccessException;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.application.consent.ConsentRegister;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegisterService;
import com.opeshealth.platform.infrastructure.persistence.JdbcFormRegisterStore;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** Wires the module 4 consent register (D504) onto the shared-kernel register; patients come from this module's PatientService. */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ConsentRegisterConfig {

    public static FormRegister.Patients patients(PatientService patients) {
        return (ctx, id) -> {
            try {
                return patients.summary(ctx, id).map(p -> new FormRegister.PatientRef(p.id(), p.facilityId()));
            } catch (PatientAccessException e) {
                throw switch (e.kind()) {
                    case FACILITY_FORBIDDEN -> new Failure(Failure.Kind.FACILITY_FORBIDDEN, "facility not allowed");
                    case FORBIDDEN -> new Failure(Failure.Kind.FORBIDDEN, "role not permitted");
                    default -> new Failure(Failure.Kind.INVALID, e.getMessage());
                };
            }
        };
    }

    @Bean(name = "consentFormRegister")
    FormRegisterService consentFormRegister(TenantScopedTransactions tx, JdbcTemplate jdbc, PatientService patients, IdempotencyKeys idem, Clock clock) {
        return new FormRegisterService(ConsentRegister.SPEC, tx, new JdbcFormRegisterStore(jdbc), patients(patients), idem, clock);
    }
}
