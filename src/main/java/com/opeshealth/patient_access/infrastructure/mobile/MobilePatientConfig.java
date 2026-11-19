package com.opeshealth.patient_access.infrastructure.mobile;

import com.opeshealth.patient_access.application.PatientRepository;
import com.opeshealth.patient_access.application.mobile.PatientBannerService;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** Wires the mobile practitioner patient banner and QR wristbands (flag api.mobile_practitioner). */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MobilePatientConfig {
    @Bean
    PatientBannerService patientBannerService(TenantScopedTransactions tx, JdbcTemplate jdbc, PatientRepository patients, IdempotencyKeys idem, AuditRecorder audit, Clock clock) {
        return new PatientBannerService(tx, patients, new JdbcWristbandRepository(jdbc), new OutboxPatientEvents(jdbc), idem, audit, clock).withPrecautions(new JdbcPrecautionRepository(jdbc))
                .withBirthDates((t, id) -> jdbc.query("select date_of_birth from patient_access.patient where tenant_id = ? and id = ?", (rs, i) -> rs.getObject(1, java.time.LocalDate.class), t, id)
                        .stream().filter(java.util.Objects::nonNull).findFirst());
    }
}
