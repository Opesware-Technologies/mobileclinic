package com.opeshealth.orders_medication.infrastructure;

import com.opeshealth.orders_medication.application.DispenseConsumer;
import com.opeshealth.orders_medication.application.DispenseFeed;
import com.opeshealth.orders_medication.application.StockEvents;
import com.opeshealth.orders_medication.application.StockRepository;
import com.opeshealth.orders_medication.application.StockService;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.OutboxReader;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcOutboxReader;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class OrdersMedicationConfig {
    /** Tenant audit trail every service built here writes to (D250). */
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.platform.application.AuditRecorder auditRecorder;

    @Bean @ConditionalOnMissingBean Clock ordersClock() { return Clock.systemUTC(); }
    @Bean com.opeshealth.orders_medication.application.MedicationPortalService medicationPortalService(TenantScopedTransactions tx, JdbcTemplate jdbc, com.opeshealth.patient_access.application.PortalService portal,
            org.springframework.beans.factory.ObjectProvider<com.opeshealth.workforce.application.StaffDirectory> staff) {
        return new com.opeshealth.orders_medication.application.MedicationPortalService(tx, new JdbcMedicationPortalReads(jdbc), new PatientAccessPortalLinks(portal))
                .withPrescribers(new WorkforcePrescriberDirectory(staff.getIfAvailable()));
    }
    @Bean @ConditionalOnMissingBean(IdempotencyKeys.class) IdempotencyKeys ordersIdempotencyKeys(JdbcTemplate jdbc) { return new JdbcIdempotencyKeys(jdbc); }
    @Bean @ConditionalOnMissingBean(OutboxReader.class) OutboxReader outboxReader(TenantScopedTransactions tx, JdbcTemplate jdbc) { return new JdbcOutboxReader(tx, jdbc); }
    @Bean @ConditionalOnMissingBean(com.opeshealth.platform.application.migration.MigrationRuns.class)
    com.opeshealth.platform.application.migration.MigrationRuns migrationRuns(JdbcTemplate jdbc) { return new com.opeshealth.platform.infrastructure.persistence.JdbcMigrationRuns(jdbc); }

    @Bean
    com.opeshealth.orders_medication.application.StockMigrationService stockMigrationService(TenantScopedTransactions tx, StockRepository repo, StockEvents events,
            com.opeshealth.platform.application.migration.MigrationRuns runs, Clock clock) {
        return new com.opeshealth.orders_medication.application.StockMigrationService(tx, repo, events, runs, clock);
    }

    @Bean com.opeshealth.orders_medication.application.EmarRepository emarRepository(JdbcTemplate jdbc) { return new JdbcEmarRepository(jdbc); }

    @Bean
    com.opeshealth.orders_medication.application.EmarService emarService(TenantScopedTransactions tx, com.opeshealth.orders_medication.application.EmarRepository repo, com.opeshealth.patient_access.application.PatientService patients, IdempotencyKeys idem, Clock clock,
            org.springframework.beans.factory.ObjectProvider<com.opeshealth.patient_access.application.mobile.PatientBannerService> banners,
            org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.identity.LoginRoleRepository> memberships,
            @org.springframework.beans.factory.annotation.Value("${opes.emar.offline.max-age-minutes:720}") long maxOfflineMinutes,
            @org.springframework.beans.factory.annotation.Value("${opes.emar.offline.clock-skew-tolerance-seconds:300}") long skewSeconds, JdbcTemplate jdbcForProducts,
            com.opeshealth.platform.application.access.ClinicalAccessPolicy access) {
        var lookup = new com.opeshealth.orders_medication.application.EmarService.PatientLookup() {
            @Override public java.util.Optional<com.opeshealth.orders_medication.application.EmarService.PatientRef> find(com.opeshealth.platform.domain.TenantContext ctx, String id) {
                try { return patients.summary(ctx, id).map(p -> new com.opeshealth.orders_medication.application.EmarService.PatientRef(p.id(), p.facilityId())); }
                catch (com.opeshealth.patient_access.application.PatientAccessException e) { throw new com.opeshealth.orders_medication.application.StockException(e.kind() == com.opeshealth.patient_access.application.PatientAccessException.Kind.FACILITY_FORBIDDEN ? com.opeshealth.orders_medication.application.StockException.Kind.FACILITY_FORBIDDEN : com.opeshealth.orders_medication.application.StockException.Kind.FORBIDDEN, e.getMessage()); }
            }
            @Override public java.util.Optional<String> wristbandPatient(com.opeshealth.platform.domain.TenantContext ctx, String code) {
                var b = banners.getIfAvailable();
                if (b == null) return java.util.Optional.empty();
                try { return java.util.Optional.of(b.lookup(ctx, code).wristband().patientId()); }
                catch (com.opeshealth.platform.application.forms.FormRegister.Failure e) { return java.util.Optional.empty(); }
            }
            @Override public java.util.List<String> allergies(com.opeshealth.platform.domain.TenantContext ctx, String patientId) {
                var b = banners.getIfAvailable();
                if (b == null) return null;
                try { return b.banner(ctx, patientId).allergies(); }
                catch (com.opeshealth.platform.application.forms.FormRegister.Failure e) { return null; }
            }
        };
        return new com.opeshealth.orders_medication.application.EmarService(tx, repo, lookup, idem, clock).withAudit(auditRecorder).withClinicalAccess(access).withProductIdentifiers(new JdbcProductIdentifierRepository(jdbcForProducts)).withOfflinePolicy(java.time.Duration.ofMinutes(maxOfflineMinutes), java.time.Duration.ofSeconds(skewSeconds))
                .withStaff((ctx, subject) -> {
                    var m = memberships.getIfAvailable();
                    if (m == null) return java.util.Optional.empty();
                    return m.find(subject, false).map(r -> new com.opeshealth.orders_medication.application.EmarService.Staff(r.subjectId(), "active".equals(r.status()), r.loginRoles(), r.facilityIds()));
                });
    }

    @Bean com.opeshealth.orders_medication.application.RxRepository rxRepository(JdbcTemplate jdbc) { return new JdbcRxRepository(jdbc); }

    @Bean
    com.opeshealth.orders_medication.application.RxService rxService(TenantScopedTransactions tx, com.opeshealth.orders_medication.application.RxRepository repo, StockService stock,
            com.opeshealth.outpatient_clinical.application.EncounterService encounters, com.opeshealth.revenue_cycle.application.ChargePostingService charges, StockEvents events, IdempotencyKeys idem, Clock clock,
            org.springframework.beans.factory.ObjectProvider<com.opeshealth.revenue_cycle.application.ChargeAdjustmentService> adjustments,
            org.springframework.beans.factory.ObjectProvider<com.opeshealth.patient_access.application.mobile.PatientBannerService> banners,
            com.opeshealth.orders_medication.application.MedicationSafetyService safetyChecks, com.opeshealth.orders_medication.application.ProductIdentifierRepository identifiers, StockRepository lots,
            @org.springframework.beans.factory.annotation.Value("${opes.pharmacy.override-severities:*}") String overrideSeverities,
            @org.springframework.beans.factory.annotation.Value("${opes.pharmacy.override-min-reason-length:5}") int minReason,
            @org.springframework.beans.factory.annotation.Value("${opes.pharmacy.void-window-minutes:10}") long voidWindowMinutes,
            @org.springframework.beans.factory.annotation.Value("${opes.pharmacy.enforce-overrides:true}") boolean enforceOverrides) {
        var adj = adjustments.getIfAvailable();
        var billing = adj == null ? new RxAdapters.RevenueBilling(charges) : new RxAdapters.RevenueBillingWithAdjustments(charges, adj);
        var banner = banners.getIfAvailable();
        com.opeshealth.orders_medication.application.RxPorts.Patients patients = banner == null ? (ctx, id) -> java.util.Optional.empty() : new RxAdapters.BannerPatients(banner);
        java.util.Set<String> severities = java.util.Arrays.stream(overrideSeverities.split(",")).map(String::trim).map(String::toLowerCase).filter(x -> !x.isEmpty()).collect(java.util.stream.Collectors.toUnmodifiableSet());
        var settings = new com.opeshealth.orders_medication.application.RxService.DispenseSettings(severities.isEmpty() ? java.util.Set.of("*") : severities, Math.max(1, minReason),
                java.time.Duration.ofMinutes(Math.max(0, voidWindowMinutes)), enforceOverrides);
        return new com.opeshealth.orders_medication.application.RxService(tx, repo, stock, new RxAdapters.EncounterConsultations(encounters), billing, events, idem, clock).withAudit(auditRecorder)
                .withDispenseSafety(new com.opeshealth.orders_medication.application.RxService.DispenseSafetyDeps(safetyChecks, identifiers, lots, patients, settings));
    }

    @Bean com.opeshealth.orders_medication.application.ProductIdentifierRepository productIdentifierRepository(JdbcTemplate jdbc) { return new JdbcProductIdentifierRepository(jdbc); }

    @Bean
    com.opeshealth.orders_medication.application.ProductIdentifierService productIdentifierService(TenantScopedTransactions tx, com.opeshealth.orders_medication.application.ProductIdentifierRepository repo, IdempotencyKeys idem, Clock clock) {
        return new com.opeshealth.orders_medication.application.ProductIdentifierService(tx, repo, idem, clock).withAudit(auditRecorder);
    }

    @Bean
    com.opeshealth.orders_medication.application.RxLegacyMigrationService rxLegacyMigrationService(TenantScopedTransactions tx, com.opeshealth.orders_medication.application.RxRepository repo, JdbcTemplate jdbc,
            com.opeshealth.platform.application.migration.MigrationRuns runs, JsonMapper mapper, Clock clock) {
        return new com.opeshealth.orders_medication.application.RxLegacyMigrationService(tx, repo, new JdbcLegacyPrescriptionReader(jdbc), runs, mapper, clock);
    }

    /** Dosing regimens, weight bands and the paediatric definition as configurable, versioned data (D1206). */
    @Bean
    com.opeshealth.platform.application.RuleFamilyDefinition dosingRuleFamily() { return new com.opeshealth.orders_medication.application.DosingRulePolicy(); }

    @Bean
    com.opeshealth.orders_medication.application.DosingService dosingService(TenantScopedTransactions tx, JdbcTemplate jdbc, Clock clock, com.opeshealth.platform.application.ClinicalGates gates,
            org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.RulePolicies> policies) {
        return new com.opeshealth.orders_medication.application.DosingService(tx, new JdbcRegimenMapRepository(jdbc), clock).withGates(gates).withAudit(auditRecorder)
                .withRulePolicies(policies.getIfAvailable(() -> com.opeshealth.platform.application.RulePolicies.LEGACY));
    }

    @Bean com.opeshealth.orders_medication.application.OrderingRepository orderingRepository(JdbcTemplate jdbc, JsonMapper mapper) { return new JdbcOrderingRepository(jdbc, mapper); }

    @Bean
    com.opeshealth.orders_medication.application.CpoeService cpoeService(TenantScopedTransactions tx, com.opeshealth.orders_medication.application.OrderingRepository repo, StockEvents events, IdempotencyKeys idem, Clock clock) {
        return new com.opeshealth.orders_medication.application.CpoeService(tx, repo, events, idem, clock).withAudit(auditRecorder);
    }

    @Bean
    com.opeshealth.orders_medication.application.MedicationManagementService medicationManagementService(TenantScopedTransactions tx, com.opeshealth.orders_medication.application.OrderingRepository repo, StockEvents events,
            IdempotencyKeys idem, Clock clock) {
        return new com.opeshealth.orders_medication.application.MedicationManagementService(tx, repo, events, idem, clock).withAudit(auditRecorder);
    }

    @Bean
    com.opeshealth.orders_medication.application.CdsRuleService cdsRuleService(TenantScopedTransactions tx, com.opeshealth.orders_medication.application.OrderingRepository repo, StockEvents events, IdempotencyKeys idem, Clock clock) {
        return new com.opeshealth.orders_medication.application.CdsRuleService(tx, repo, events, idem, clock).withAudit(auditRecorder);
    }

    @Bean
    com.opeshealth.orders_medication.application.MedicationSafetyService medicationSafetyService(TenantScopedTransactions tx, JdbcTemplate jdbc, Clock clock, com.opeshealth.platform.application.ClinicalGates gates) {
        return new com.opeshealth.orders_medication.application.MedicationSafetyService(tx, new JdbcSafetyDatasetRepository(jdbc), clock).withGates(gates).withAudit(auditRecorder);
    }

    @Bean StockRepository stockRepository(JdbcTemplate jdbc) { return new JdbcStockRepository(jdbc); }
    @Bean StockEvents stockEvents(JdbcTemplate jdbc) { return new OutboxStockEvents(jdbc); }
    @Bean DispenseFeed dispenseFeed(OutboxReader outbox, JsonMapper mapper) { return new OutboxDispenseFeed(outbox, mapper); }

    @Bean
    StockService stockService(TenantScopedTransactions tx, StockRepository repo, StockEvents events, IdempotencyKeys idem, Clock clock) { return new StockService(tx, repo, events, idem, clock).withAudit(auditRecorder); }

    /** Stock receipt sync handler (D126), joined to the sync batch's transaction; gated by api.orders_medication. */
    @Bean
    com.opeshealth.platform.application.EntitySyncHandler stockReceiptSyncHandler(StockRepository repo, StockEvents events, IdempotencyKeys idem, Clock clock, JsonMapper mapper, JdbcTemplate jdbc) {
        var joined = new com.opeshealth.platform.infrastructure.persistence.CallerTransaction();
        return com.opeshealth.orders_medication.infrastructure.sync.StockSyncHandlers.of(new StockService(joined, repo, events, idem, clock).withAudit(auditRecorder), mapper, new com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags(joined, jdbc)).get(0);
    }

    @Bean
    @ConditionalOnProperty(name = "opes.jobs.enabled", havingValue = "true")
    com.opeshealth.orders_medication.application.DispenseJob dispenseJob(DispenseConsumer consumer, com.opeshealth.platform.application.TenantFeatureFlags flags,
            @org.springframework.beans.factory.annotation.Value("${opes.jobs.batch-size:100}") int batchSize) {
        return new com.opeshealth.orders_medication.application.DispenseJob(consumer, flags, batchSize);
    }

    @Bean
    DispenseConsumer dispenseConsumer(TenantScopedTransactions tx, StockRepository repo, DispenseFeed feed, StockEvents events) { return new DispenseConsumer(tx, repo, feed, events).withAudit(auditRecorder); }
}
