package com.opeshealth.workforce.infrastructure.achievements;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.achievements.OrganisationNames;
import com.opeshealth.platform.application.achievements.StaffWorkSource;
import com.opeshealth.workforce.application.WorkforceEvents;
import com.opeshealth.workforce.application.achievements.AchievementService;
import java.time.Clock;
import java.time.ZoneId;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Wires "My achievements": every module's {@link StaffWorkSource} bean, the share repository and the code-signing secret. Set
 * opes.achievements.code-secret per environment (codes signed with another secret stop verifying); opes.achievements.zone is the clinic time zone used
 * for period boundaries and streak days.
 */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class AchievementConfig {
    @Bean
    AchievementService achievementService(TenantScopedTransactions tx, JdbcTemplate jdbc, List<StaffWorkSource> sources, OrganisationNames organisations, WorkforceEvents events,
                                          IdempotencyKeys idem, AuditRecorder audit, Clock clock, @Value("${opes.achievements.zone:Africa/Douala}") String zone,
                                          @Value("${opes.achievements.code-secret:medicabria-achievement-dev-secret-change-me}") String secret) {
        return new AchievementService(tx, new JdbcAchievementRepository(jdbc), sources, organisations, events, idem, audit, clock, ZoneId.of(zone), secret);
    }
}
