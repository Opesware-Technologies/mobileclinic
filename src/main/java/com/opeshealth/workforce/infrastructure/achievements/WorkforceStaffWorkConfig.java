package com.opeshealth.workforce.infrastructure.achievements;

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
 * "My achievements" read-only port of workforce: counts of work the CALLER recorded in this module's own tables (actor column = the verified caller).
 * Counts and patient ids only (ids are de-duplicated into one aggregate by workforce and never returned).
 */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class WorkforceStaffWorkConfig {
    /** The metric specs, also used directly by tests. */
    public static List<JdbcStaffWorkSource.Spec> specs() {
        return List.of(
                rows("payslips.prepared", Set.of("hr_payroll"), "workforce.payslip", "generated_by_actor", "generated_at", null, null),
                rows("payslips.approved", Set.of("accountant", "hr_payroll"), "workforce.payslip", "approved_by_actor", "approved_at", "approved_at is not null", null));
    }

    @Bean
    StaffWorkSource workforceStaffWork(JdbcTemplate jdbc) { return source(jdbc); }

    public static StaffWorkSource source(JdbcTemplate jdbc) { return new JdbcStaffWorkSource(jdbc, specs()); }
}
