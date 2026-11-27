package com.opeshealth.control_plane.infrastructure;

import com.opeshealth.control_plane.application.ControlPlaneRepository;
import com.opeshealth.control_plane.application.ControlPlaneService;
import com.opeshealth.control_plane.application.TenantFlagRepository;
import com.opeshealth.control_plane.domain.ControlPlane.ImpersonationPolicy;
import com.opeshealth.governance.application.AuditTrail;
import com.opeshealth.platform.application.TenantScopedTransactions;
import java.time.Clock;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ControlPlaneConfig {
    @Bean @ConditionalOnMissingBean Clock controlPlaneClock() { return Clock.systemUTC(); }

    @Bean ControlPlaneRepository controlPlaneRepository(JdbcTemplate jdbc) { return new JdbcControlPlaneRepository(jdbc); }

    /** All four values are placeholders awaiting an owner decision (docs/CLINICAL_REVIEW_TODO.md). */
    @Bean
    ImpersonationPolicy impersonationPolicy(@Value("${opes.control-plane.impersonation.min-reason-length:10}") int minReason,
                                            @Value("${opes.control-plane.impersonation.default-minutes:30}") int defMinutes,
                                            @Value("${opes.control-plane.impersonation.max-minutes:120}") int maxMinutes,
                                            @Value("${opes.control-plane.impersonation.granted-roles:admin}") String roles) {
        Set<String> granted = Arrays.stream(roles.split(",")).map(String::trim).filter(s -> !s.isEmpty()).collect(Collectors.toSet());
        return new ImpersonationPolicy(minReason, defMinutes, maxMinutes, granted);
    }

    @Bean TenantFlagRepository tenantFlagRepository(JdbcTemplate jdbc) { return new JdbcTenantFlagRepository(jdbc); }

    @Bean
    com.opeshealth.control_plane.application.TenantFlagAdminService tenantFlagAdminService(TenantScopedTransactions tx, ControlPlaneRepository cp, TenantFlagRepository repo,
            AuditTrail audit, com.opeshealth.platform.application.IdempotencyKeys idem) {
        return new com.opeshealth.control_plane.application.TenantFlagAdminService(tx, cp, repo, audit, idem);
    }

    @Bean @ConditionalOnMissingBean(com.opeshealth.platform.application.IdempotencyKeys.class)
    com.opeshealth.platform.application.IdempotencyKeys controlPlaneIdempotencyKeys(JdbcTemplate jdbc) {
        return new com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys(jdbc);
    }

    @Bean com.opeshealth.control_plane.application.PlatformPricingRepository platformPricingRepository(JdbcTemplate jdbc) { return new JdbcPlatformPricingRepository(jdbc); }

    @Bean
    com.opeshealth.control_plane.application.PlatformChargeEngine platformChargeEngine(ControlPlaneRepository repo, com.opeshealth.control_plane.application.PlatformPricingRepository prices, Clock clock) {
        return new com.opeshealth.control_plane.application.PlatformChargeEngine(repo, prices, clock);
    }

    @Bean
    com.opeshealth.control_plane.application.PlatformPricingService platformPricingService(TenantScopedTransactions tx, ControlPlaneRepository repo,
            com.opeshealth.control_plane.application.PlatformPricingRepository prices, com.opeshealth.control_plane.application.PlatformChargeEngine engine, AuditTrail audit) {
        return new com.opeshealth.control_plane.application.PlatformPricingService(tx, repo, prices, engine, audit);
    }

    @Bean
    com.opeshealth.control_plane.application.PlatformApprovalService platformApprovalService(TenantScopedTransactions tx, ControlPlaneRepository repo, com.opeshealth.control_plane.application.PlatformPricingRepository prices, AuditTrail audit) {
        return new com.opeshealth.control_plane.application.PlatformApprovalService(tx, repo, prices, audit);
    }

    @Bean
    com.opeshealth.control_plane.application.SubscriptionPaymentService subscriptionPaymentService(TenantScopedTransactions tx, ControlPlaneRepository repo, AuditTrail audit) {
        return new com.opeshealth.control_plane.application.SubscriptionPaymentService(tx, repo, audit);
    }

    @Bean
    ControlPlaneService controlPlaneService(TenantScopedTransactions tx, ControlPlaneRepository repo, AuditTrail audit, Clock clock, ImpersonationPolicy policy,
            com.opeshealth.control_plane.application.PlatformChargeEngine engine,
            @Value("${opes.control-plane.master-records.min-cell-size:#{null}}") Integer masterRecordMinCellSize,
            org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.mail.WelcomeMailer> welcome) {
        return new ControlPlaneService(tx, repo, audit, clock, policy, engine).withMasterRecordMinCellSize(masterRecordMinCellSize)
                .withWelcomeMailer(welcome.getIfAvailable(() -> com.opeshealth.platform.application.mail.WelcomeMailer.NONE));
    }
}
