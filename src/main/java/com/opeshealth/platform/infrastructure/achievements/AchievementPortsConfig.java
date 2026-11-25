package com.opeshealth.platform.infrastructure.achievements;

import com.opeshealth.platform.application.achievements.OrganisationNames;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** Platform-side ports used by "My achievements": the caller's organisation display name (platform.tenants, the caller's own row under RLS). */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class AchievementPortsConfig {
    @Bean
    OrganisationNames achievementOrganisationNames(JdbcTemplate jdbc) { return organisationNames(jdbc); }

    public static OrganisationNames organisationNames(JdbcTemplate jdbc) {
        return t -> jdbc.queryForList("select display_name from platform.tenants where tenant_id = ?", String.class, t).stream().filter(n -> n != null && !n.isBlank()).findFirst();
    }
}
