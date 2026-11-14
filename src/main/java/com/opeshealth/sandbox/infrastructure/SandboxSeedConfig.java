package com.opeshealth.sandbox.infrastructure;

import com.opeshealth.hospital_operations.application.OperationsService;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.sandbox.application.SandboxSeeder;
import java.util.Arrays;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Registers the sandbox seeder ONLY when {@code opes.sandbox.seed.enabled=true} (default OFF) and the v1 API services exist. The seeder itself
 * re-checks the guard (environment demo|test|local, no production profile, demo tenant), so a mis-wired bean still refuses in production.
 */
@Configuration
@ConditionalOnProperty(name = {"opes.sandbox.seed.enabled", "opes.api.v1.enabled"}, havingValue = "true")
public class SandboxSeedConfig {
    private static final Logger LOG = LoggerFactory.getLogger(SandboxSeedConfig.class);

    @Bean
    SandboxSeeder.TenantInfo sandboxTenantInfo(TenantScopedTransactions tx, JdbcTemplate jdbc) {
        return new SandboxSeeder.TenantInfo() {
            @Override public boolean isDemoTenant(TenantContext ctx) {
                return Boolean.TRUE.equals(tx.execute(ctx, () -> jdbc.query("select is_demo from platform.tenants where tenant_id = ?", rs -> rs.next() && rs.getBoolean(1), ctx.tenantId())));
            }

            @Override public boolean facilityExists(TenantContext ctx, String facilityId) {
                Integer n = tx.execute(ctx, () -> jdbc.queryForObject("select count(*) from platform.facilities where tenant_id = ? and facility_id = ?", Integer.class, ctx.tenantId(), facilityId));
                return n != null && n > 0;
            }
        };
    }

    @Bean
    SandboxSeeder sandboxSeeder(@Value("${opes.sandbox.seed.enabled:false}") boolean enabled, @Value("${opes.security.environment:production}") String environment,
            @Value("${opes.sandbox.seed.tenant-id:ten_opes_demo_sandbox}") String tenantId, Environment env, TenantScopedTransactions tx, SandboxSeeder.TenantInfo info,
            IdempotencyKeys idem, PatientService patients, OperationsService operations) {
        return new SandboxSeeder(enabled, environment, Arrays.asList(env.getActiveProfiles()), tenantId, tx, info, idem, patients, operations);
    }

    @Bean
    ApplicationRunner sandboxSeedRunner(SandboxSeeder seeder) {
        return args -> LOG.info("sandbox seed: {}", seeder.seed());
    }
}
