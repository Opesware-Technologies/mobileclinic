package com.opeshealth.diagnostics.infrastructure.registers;

import com.opeshealth.diagnostics.application.PatientDirectory;
import com.opeshealth.diagnostics.application.pathology.PathologyRegister;
import com.opeshealth.diagnostics.application.procedures.ProcedureRegister;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister;
import com.opeshealth.platform.application.forms.FormRegisterService;
import com.opeshealth.platform.infrastructure.persistence.JdbcFormRegisterStore;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** Wires the module 13 / 15 form registers (D501, D502) onto the shared-kernel register and the diagnostics PatientDirectory port. */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class DiagnosticsRegistersConfig {

    public static FormRegister.Patients patients(PatientDirectory dir) {
        return (ctx, id) -> dir.find(ctx, id).map(p -> new FormRegister.PatientRef(p.id(), p.facilityId()));
    }

    @Bean(name = "pathologyFormRegister")
    FormRegisterService pathologyFormRegister(TenantScopedTransactions tx, JdbcTemplate jdbc, @Qualifier("diagnosticsPatientDirectory") PatientDirectory dir, IdempotencyKeys idem, Clock clock) {
        return new FormRegisterService(PathologyRegister.SPEC, tx, new JdbcFormRegisterStore(jdbc), patients(dir), idem, clock);
    }

    @Bean(name = "proceduresFormRegister")
    FormRegisterService proceduresFormRegister(TenantScopedTransactions tx, JdbcTemplate jdbc, @Qualifier("diagnosticsPatientDirectory") PatientDirectory dir, IdempotencyKeys idem, Clock clock) {
        return new FormRegisterService(ProcedureRegister.SPEC, tx, new JdbcFormRegisterStore(jdbc), patients(dir), idem, clock);
    }
}
