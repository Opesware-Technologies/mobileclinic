package com.opeshealth.revenue_cycle.infrastructure.achievements;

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
 * "My achievements" read-only port of revenue_cycle: counts of work the CALLER recorded in this module's own tables (actor column = the verified caller).
 * Counts and patient ids only (ids are de-duplicated into one aggregate by workforce and never returned).
 */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class RevenueStaffWorkConfig {
    /** The metric specs, also used directly by tests. */
    public static List<JdbcStaffWorkSource.Spec> specs() {
        return List.of(
                rows("payments.recorded", Set.of("cashier"), "revenue_cycle.payment", "recorded_by_actor", "paid_at", null, null),
                rows("payments.reconciled", Set.of("accountant"), "revenue_cycle.payment_reconciliation", "reconciled_by", "reconciled_at", null, null));
    }

    @Bean
    StaffWorkSource revenuecycleStaffWork(JdbcTemplate jdbc) { return source(jdbc); }

    public static StaffWorkSource source(JdbcTemplate jdbc) { return new JdbcStaffWorkSource(jdbc, specs()); }
}
