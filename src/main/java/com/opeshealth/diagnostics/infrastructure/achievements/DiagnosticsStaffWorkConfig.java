package com.opeshealth.diagnostics.infrastructure.achievements;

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
 * "My achievements" read-only port of diagnostics: counts of work the CALLER recorded in this module's own tables (actor column = the verified caller).
 * Counts and patient ids only (ids are de-duplicated into one aggregate by workforce and never returned).
 */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class DiagnosticsStaffWorkConfig {
    /** The metric specs, also used directly by tests. */
    public static List<JdbcStaffWorkSource.Spec> specs() {
        return List.of(
                rows("lab.orders_placed", Set.of("clinician"), "diagnostics.lab_order", "requested_by_actor", "requested_at", null, "patient_id"),
                rows("imaging.orders_placed", Set.of("clinician"), "diagnostics.radiology_study", "ordered_by_actor", "ordered_at", null, "patient_id"),
                rows("lab.results_performed", Set.of("lab_technician"), "diagnostics.lab_order", "performed_by_actor", "completed_at", "completed_at is not null", "patient_id"),
                rows("lab.results_verified", Set.of("lab_technician"), "diagnostics.lab_order", "verified_by_actor", "completed_at", "completed_at is not null", "patient_id"),
                rows("lab.results_released", Set.of("lab_technician"), "diagnostics.lab_result_version", "signed_by_actor", "signed_at", null, null),
                rows("lab.critical_communicated", Set.of("lab_technician"), "diagnostics.lab_critical_escalation", "recorded_by_actor", "recorded_at", null, null),
                rows("imaging.studies_completed", Set.of("radiographer"), "diagnostics.radiology_study", "completed_by_actor", "completed_at", "completed_at is not null", "patient_id"),
                rows("imaging.reports_signed", Set.of("radiographer"), "diagnostics.radiology_study", "signed_by_actor", "signed_at", "signed_at is not null", "patient_id"));
    }

    @Bean
    StaffWorkSource diagnosticsStaffWork(JdbcTemplate jdbc) { return source(jdbc); }

    public static StaffWorkSource source(JdbcTemplate jdbc) { return new JdbcStaffWorkSource(jdbc, specs()); }
}
