package com.opeshealth.workforce.infrastructure;

import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.workforce.application.ShiftService;
import com.opeshealth.workforce.application.StaffService;
import com.opeshealth.workforce.application.WorkforceEvents;
import com.opeshealth.workforce.application.WorkforceRepository;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class WorkforceConfig {
    /** Tenant audit trail every service built here writes to (D250). */
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.platform.application.AuditRecorder auditRecorder;

    @Bean com.opeshealth.workforce.application.StaffDirectory staffDirectory(JdbcTemplate jdbc) { return new com.opeshealth.workforce.application.StaffDirectory(new JdbcStaffDirectoryReads(jdbc)); }
    @Bean @ConditionalOnMissingBean Clock workforceClock() { return Clock.systemUTC(); }
    @Bean @ConditionalOnMissingBean(IdempotencyKeys.class) IdempotencyKeys workforceIdempotencyKeys(JdbcTemplate jdbc) { return new JdbcIdempotencyKeys(jdbc); }
    @Bean com.opeshealth.workforce.application.PayrollSummaryService payrollSummaryService(com.opeshealth.platform.application.TenantScopedTransactions tx, JdbcTemplate jdbc) {
        return new com.opeshealth.workforce.application.PayrollSummaryService(tx, new JdbcPayrollSummaryRepository(jdbc));
    }
    @Bean WorkforceRepository workforceRepository(JdbcTemplate jdbc) { return new JdbcWorkforceRepository(jdbc); }
    @Bean WorkforceEvents workforceEvents(JdbcTemplate jdbc) { return new OutboxWorkforceEvents(jdbc); }

    @Bean @ConditionalOnMissingBean(com.opeshealth.platform.application.migration.MigrationRuns.class)
    com.opeshealth.platform.application.migration.MigrationRuns migrationRuns(JdbcTemplate jdbc) { return new com.opeshealth.platform.infrastructure.persistence.JdbcMigrationRuns(jdbc); }

    @Bean
    com.opeshealth.workforce.application.WorkforceMigrationService workforceMigrationService(TenantScopedTransactions tx, WorkforceRepository repo, WorkforceEvents events,
            com.opeshealth.platform.application.migration.MigrationRuns runs, Clock clock, com.opeshealth.workforce.application.PayrollParameters payrollParameters) {
        return new com.opeshealth.workforce.application.WorkforceMigrationService(tx, repo, events, runs, clock).withPayrollParameters(payrollParameters);
    }

    /** Pass 6E: staff shifts (end > start, no overlap); POST /api/v1/workforce/migrations/staff-shifts. */
    @Bean
    com.opeshealth.workforce.application.ShiftMigrationService shiftMigrationService(TenantScopedTransactions tx, WorkforceRepository repo, WorkforceEvents events,
            com.opeshealth.platform.application.migration.MigrationRuns runs, Clock clock) {
        return new com.opeshealth.workforce.application.ShiftMigrationService(tx, repo, events, runs, clock);
    }

    @Bean com.opeshealth.workforce.application.PayrollParameters payrollParameters(JdbcTemplate jdbc) { return new JdbcPayrollParameters(jdbc); }

    @Bean com.opeshealth.workforce.application.PayConfigRepository payConfigRepository(JdbcTemplate jdbc) { return new JdbcPayConfigRepository(jdbc); }

    /** Clinic salary configuration (D830-D839): grades, per-employee pay components, pay period settings, readiness and CSV tools. */
    @Bean
    com.opeshealth.workforce.application.PayConfigService payConfigService(TenantScopedTransactions tx, com.opeshealth.workforce.application.PayConfigRepository repo, Clock clock) {
        return new com.opeshealth.workforce.application.PayConfigService(tx, repo, clock).withAudit(auditRecorder);
    }

    @Bean
    StaffService staffService(TenantScopedTransactions tx, WorkforceRepository repo, WorkforceEvents events, IdempotencyKeys idem, Clock clock, com.opeshealth.workforce.application.PayrollParameters payrollParameters,
                              com.opeshealth.workforce.application.PayConfigRepository payConfig) {
        return new StaffService(tx, repo, events, idem, clock).withAudit(auditRecorder).withPayrollParameters(payrollParameters).withPayConfig(payConfig);
    }

    /** Payroll runs and draft adjustments (V60420). */
    @Bean
    com.opeshealth.workforce.application.PayrollRunService payrollRunService(TenantScopedTransactions tx, WorkforceRepository repo, WorkforceEvents events, IdempotencyKeys idem, Clock clock,
                                                                         com.opeshealth.workforce.application.PayrollParameters payrollParameters) {
        return new com.opeshealth.workforce.application.PayrollRunService(tx, repo, events, idem, clock, payrollParameters).withAudit(auditRecorder);
    }

    @Bean
    ShiftService shiftService(TenantScopedTransactions tx, WorkforceRepository repo, WorkforceEvents events, IdempotencyKeys idem, Clock clock) { return new ShiftService(tx, repo, events, idem, clock).withAudit(auditRecorder); }

    /** Staff self-service on the roster (V60590, "My shifts"). */
    @Bean
    com.opeshealth.workforce.application.MyShiftsService myShiftsService(TenantScopedTransactions tx, WorkforceRepository repo, JdbcTemplate jdbc, WorkforceEvents events, IdempotencyKeys idem, Clock clock) {
        return new com.opeshealth.workforce.application.MyShiftsService(tx, repo, new JdbcSelfServiceRepository(jdbc), events, idem, clock).withAudit(auditRecorder);
    }

    /** Staff IDs and profiles (V60580-V60581). */
    @Bean
    com.opeshealth.workforce.application.StaffProfileService staffProfileService(TenantScopedTransactions tx, JdbcTemplate jdbc, IdempotencyKeys idem, Clock clock) {
        return new com.opeshealth.workforce.application.StaffProfileService(tx, new JdbcStaffProfileRepository(jdbc), idem, clock).withAudit(auditRecorder);
    }

    /** Port for the native-auth broker: staff ID -> tenant + Keycloak subject (pre-auth, narrow RLS lookup policy). */
    @Bean
    com.opeshealth.workforce.application.StaffIdDirectory staffIdDirectory(JdbcTemplate jdbc, org.springframework.transaction.PlatformTransactionManager tm) { return new JdbcStaffIdDirectory(jdbc, tm); }

    @Bean
    com.opeshealth.platform.application.nativeauth.StaffIdResolver staffIdSignInResolver(com.opeshealth.workforce.application.StaffIdDirectory directory) { return new StaffIdSignInAdapter(directory); }

    @Bean com.opeshealth.workforce.application.CredentialRepository credentialRepository(JdbcTemplate jdbc) { return new JdbcCredentialRepository(jdbc); }

    @Bean
    com.opeshealth.workforce.application.CredentialService credentialService(TenantScopedTransactions tx, com.opeshealth.workforce.application.CredentialRepository repo, WorkforceEvents events, IdempotencyKeys idem, Clock clock) {
        return new com.opeshealth.workforce.application.CredentialService(tx, repo, events, idem, clock).withAudit(auditRecorder);
    }
}
