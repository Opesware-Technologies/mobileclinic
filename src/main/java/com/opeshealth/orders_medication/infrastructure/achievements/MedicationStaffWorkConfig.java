package com.opeshealth.orders_medication.infrastructure.achievements;

import static com.opeshealth.platform.infrastructure.achievements.JdbcStaffWorkSource.Spec.rows;

import com.opeshealth.platform.application.achievements.StaffWorkSource;
import com.opeshealth.platform.infrastructure.achievements.JdbcStaffWorkSource;
import java.util.List;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * "My achievements" read-only port of orders_medication: counts of work the CALLER recorded in this module's own tables (actor column = the verified caller).
 * Counts and patient ids only (ids are de-duplicated into one aggregate by workforce and never returned).
 */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MedicationStaffWorkConfig {
    /** The metric specs, also used directly by tests. */
    public static List<JdbcStaffWorkSource.Spec> specs() {
        return List.of(
                rows("emar.doses_given", Set.of("triage_nurse", "ward_nurse", "clinician"), "orders_medication.emar_administration", "administered_by", "administered_at", "status = 'given'", "patient_id"),
                rows("rx.prescriptions_written", Set.of("clinician"), "orders_medication.rx_order", "created_by", "created_at", "origin = 'native'", "patient_id"),
                rows("rx.verified", Set.of("pharmacist"), "orders_medication.rx_order", "verified_by", "verified_at", null, "patient_id"),
                rows("rx.dispensed", Set.of("pharmacist"), "orders_medication.rx_dispensing", "actor", "occurred_at", "kind = 'dispense'", null),
                rows("rx.interventions", Set.of("pharmacist"), "orders_medication.rx_verification_override", "actor", "occurred_at", null, null));
    }

    @Bean
    StaffWorkSource ordersmedicationStaffWork(JdbcTemplate jdbc) { return source(jdbc); }

    public static StaffWorkSource source(JdbcTemplate jdbc) { return new JdbcStaffWorkSource(jdbc, specs()); }
}
