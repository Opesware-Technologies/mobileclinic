package com.opeshealth.revenue_cycle.infrastructure;

import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.revenue_cycle.application.BillingService;
import com.opeshealth.revenue_cycle.application.PatientDirectory;
import com.opeshealth.revenue_cycle.application.RevenueEvents;
import com.opeshealth.revenue_cycle.application.RevenueRepository;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class RevenueConfig {
    @Value("${opes.revenue.money-rules-default-enforced:true}") private boolean moneyDefaultEnforced;

    /** Tenant audit trail every service built here writes to (D250). */
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.platform.application.AuditRecorder auditRecorder;

    @Bean @ConditionalOnMissingBean Clock revenueClock() { return Clock.systemUTC(); }
    @Bean com.opeshealth.revenue_cycle.application.BillingPortalService billingPortalService(TenantScopedTransactions tx, JdbcTemplate jdbc, com.opeshealth.patient_access.application.PortalService portal) {
        return new com.opeshealth.revenue_cycle.application.BillingPortalService(tx, new JdbcBillingPortalReads(jdbc), new PatientAccessPortalLinks(portal));
    }
    @Bean @ConditionalOnMissingBean(IdempotencyKeys.class) IdempotencyKeys revenueIdempotencyKeys(JdbcTemplate jdbc) { return new JdbcIdempotencyKeys(jdbc); }
    @Bean @ConditionalOnMissingBean(com.opeshealth.platform.application.migration.MigrationRuns.class)
    com.opeshealth.platform.application.migration.MigrationRuns migrationRuns(JdbcTemplate jdbc) { return new com.opeshealth.platform.infrastructure.persistence.JdbcMigrationRuns(jdbc); }

    @Bean
    com.opeshealth.revenue_cycle.application.BillingMigrationService billingMigrationService(TenantScopedTransactions tx, RevenueRepository repo, @Qualifier("revenuePatientDirectory") PatientDirectory dir,
            RevenueEvents events, com.opeshealth.platform.application.migration.MigrationRuns runs, Clock clock) {
        return new com.opeshealth.revenue_cycle.application.BillingMigrationService(tx, repo, dir, events, runs, clock);
    }

    @Bean
    com.opeshealth.revenue_cycle.application.TariffLedgerMigrationService tariffLedgerMigrationService(TenantScopedTransactions tx, com.opeshealth.revenue_cycle.application.TariffRepository repo,
            RevenueEvents events, com.opeshealth.platform.application.migration.MigrationRuns runs, Clock clock) {
        return new com.opeshealth.revenue_cycle.application.TariffLedgerMigrationService(tx, repo, events, runs, clock);
    }

    @Bean com.opeshealth.revenue_cycle.application.FinanceReportsService financeReportsService(TenantScopedTransactions tx, JdbcTemplate jdbc) {
        return new com.opeshealth.revenue_cycle.application.FinanceReportsService(tx, new JdbcFinanceReportsRepository(jdbc));
    }

    /** Anti-duplicate platform master catalogue + the tenant links / onboarding reconciliation. */
    @Bean
    com.opeshealth.master_catalogue.application.MasterCatalogueService masterCatalogueService(TenantScopedTransactions tx, JdbcTemplate jdbc, com.opeshealth.revenue_cycle.application.CatalogueRepository catalogue, Clock clock) {
        return new com.opeshealth.master_catalogue.application.MasterCatalogueService(tx, new com.opeshealth.master_catalogue.infrastructure.JdbcMasterCatalogueRepository(jdbc), catalogue, clock).withAudit(auditRecorder);
    }

    @Bean RevenueRepository revenueRepository(JdbcTemplate jdbc) { return new JdbcRevenueRepository(jdbc); }
    @Bean RevenueEvents revenueEvents(JdbcTemplate jdbc) { return new OutboxRevenueEvents(jdbc); }
    @Bean(name = "revenuePatientDirectory") PatientDirectory revenuePatientDirectory(PatientService patients) { return new PatientAccessPatientDirectory(patients); }

    /** Invoice/payment numbering starts are configurable placeholders (TypeScript seeded 81 / 101); see D37. */
    @Bean com.opeshealth.revenue_cycle.application.CashRepository cashRepository(JdbcTemplate jdbc) { return new JdbcCashRepository(jdbc); }

    @Bean com.opeshealth.revenue_cycle.application.GatewayRepository gatewayRepository(JdbcTemplate jdbc) { return new JdbcGatewayRepository(jdbc); }
    /** The only ping adapter: never contacts a provider (fails closed) until a contract-backed adapter replaces it. */
    @Bean @ConditionalOnMissingBean(com.opeshealth.revenue_cycle.application.GatewayPingPort.class) com.opeshealth.revenue_cycle.application.GatewayPingPort gatewayPingPort() { return new FailClosedGatewayPing(); }

    @Bean
    com.opeshealth.revenue_cycle.application.GatewayService gatewayService(TenantScopedTransactions tx, com.opeshealth.revenue_cycle.application.GatewayRepository repo, com.opeshealth.revenue_cycle.application.GatewayPingPort ping,
            RevenueEvents events, IdempotencyKeys idem, Clock clock) {
        return new com.opeshealth.revenue_cycle.application.GatewayService(tx, repo, ping, events, idem, clock).withAudit(auditRecorder);
    }

    @Bean com.opeshealth.revenue_cycle.application.CatalogueRepository catalogueRepository(JdbcTemplate jdbc) { return new JdbcCatalogueRepository(jdbc); }

    @Bean
    com.opeshealth.revenue_cycle.application.CatalogueService catalogueService(TenantScopedTransactions tx, com.opeshealth.revenue_cycle.application.CatalogueRepository repo, IdempotencyKeys idem, Clock clock) {
        return new com.opeshealth.revenue_cycle.application.CatalogueService(tx, repo, idem, clock).withAudit(auditRecorder);
    }

    /** Automatic charge capture (D371): the invoice-number start is the same configurable placeholder as manual invoices. */
    @Bean
    com.opeshealth.revenue_cycle.application.ChargePostingService chargePostingService(TenantScopedTransactions tx, RevenueRepository repo, com.opeshealth.revenue_cycle.application.TariffRepository tariffs,
            com.opeshealth.revenue_cycle.application.CatalogueRepository catalogue, @Qualifier("revenuePatientDirectory") PatientDirectory dir, RevenueEvents events, Clock clock, @Value("${opes.revenue.invoice-start:81}") long invoiceStart) {
        return new com.opeshealth.revenue_cycle.application.ChargePostingService(tx, repo, tariffs, catalogue, dir, events, clock, invoiceStart).withAudit(auditRecorder);
    }

    /** C-14 (W5): tariff quote and charge reversal for the pharmacy confirm/undo flow (public API used by orders_medication). */
    @Bean
    com.opeshealth.revenue_cycle.application.ChargeAdjustmentService chargeAdjustmentService(TenantScopedTransactions tx, JdbcTemplate jdbc, com.opeshealth.revenue_cycle.application.TariffRepository tariffs,
            com.opeshealth.revenue_cycle.application.CatalogueRepository catalogue, RevenueEvents events, Clock clock) {
        return new com.opeshealth.revenue_cycle.application.ChargeAdjustmentService(tx, jdbc, tariffs, catalogue, events, clock).withAudit(auditRecorder);
    }

    @Bean com.opeshealth.revenue_cycle.application.PricingRepository pricingRepository(JdbcTemplate jdbc) { return new JdbcPricingRepository(jdbc); }

    /** Easy pricing configuration (D801-D809): readiness, CSV price import/export, starter template, settings. */
    @Bean
    com.opeshealth.revenue_cycle.application.PricingService pricingService(TenantScopedTransactions tx, com.opeshealth.revenue_cycle.application.CatalogueRepository catalogue, com.opeshealth.revenue_cycle.application.TariffRepository tariffs,
            com.opeshealth.revenue_cycle.application.PricingRepository pricing, RevenueEvents events, Clock clock, org.springframework.beans.factory.ObjectProvider<com.opeshealth.inpatient_acute.application.InpatientService> inpatient) {
        var svc = new com.opeshealth.revenue_cycle.application.PricingService(tx, catalogue, tariffs, pricing, events, clock).withAudit(auditRecorder);
        var ip = inpatient.getIfAvailable();
        return ip == null ? svc : svc.withWards(new InpatientWardCategories(ip));
    }

    @Bean
    com.opeshealth.revenue_cycle.application.GeneralLedgerService generalLedgerService(TenantScopedTransactions tx, JdbcTemplate jdbc, IdempotencyKeys idem, Clock clock) {
        return new com.opeshealth.revenue_cycle.application.GeneralLedgerService(tx, new JdbcGeneralLedgerRepository(jdbc), idem, clock).withAudit(auditRecorder);
    }

    @Bean com.opeshealth.revenue_cycle.application.TariffRepository tariffRepository(JdbcTemplate jdbc) { return new JdbcTariffRepository(jdbc); }

    @Bean
    com.opeshealth.revenue_cycle.application.CreditNoteService creditNoteService(TenantScopedTransactions tx, JdbcTemplate jdbc, com.opeshealth.revenue_cycle.application.TariffLedgerService ledger, IdempotencyKeys idem, Clock clock) {
        return new com.opeshealth.revenue_cycle.application.CreditNoteService(tx, jdbc, ledger, idem, clock).withAudit(auditRecorder);
    }

    @Bean com.opeshealth.revenue_cycle.application.PayerConnector payerConnector() { return new com.opeshealth.revenue_cycle.application.MockPayerConnector(); }

    @Bean
    com.opeshealth.revenue_cycle.application.ClaimService claimService(TenantScopedTransactions tx, JdbcTemplate jdbc, com.opeshealth.revenue_cycle.application.PayerConnector payer,
            com.opeshealth.revenue_cycle.application.PatientDirectory patients, IdempotencyKeys idem, tools.jackson.databind.json.JsonMapper mapper, Clock clock) {
        return new com.opeshealth.revenue_cycle.application.ClaimService(tx, jdbc, payer, patients, idem, mapper, clock).withAudit(auditRecorder);
    }

    @Bean
    com.opeshealth.revenue_cycle.application.TariffLedgerService tariffLedgerService(TenantScopedTransactions tx, com.opeshealth.revenue_cycle.application.TariffRepository repo, RevenueEvents events, IdempotencyKeys idem, Clock clock) {
        return new com.opeshealth.revenue_cycle.application.TariffLedgerService(tx, repo, events, idem, clock).withAudit(auditRecorder);
    }

    /** W4 money rules (D1110-D1119). The platform default is ENFORCED; a tenant row (PUT /revenue-cycle/money-rules) overrides it. */
    @Bean
    com.opeshealth.revenue_cycle.application.MoneyControls moneyControls(TenantScopedTransactions tx, JdbcTemplate jdbc, RevenueRepository repo, com.opeshealth.revenue_cycle.application.TariffRepository tariffs,
            IdempotencyKeys idem, Clock clock, @Value("${opes.revenue.money-rules-default-enforced:true}") boolean defaultEnforced) {
        return new com.opeshealth.revenue_cycle.application.MoneyControls(tx, jdbc, repo, tariffs, idem, clock, defaultEnforced).withAudit(auditRecorder);
    }

    @Bean
    BillingService billingService(TenantScopedTransactions tx, RevenueRepository repo, @Qualifier("revenuePatientDirectory") PatientDirectory dir, RevenueEvents events, IdempotencyKeys idem, Clock clock,
                                  @Value("${opes.revenue.invoice-start:81}") long invoiceStart, @Value("${opes.revenue.payment-start:101}") long paymentStart, com.opeshealth.revenue_cycle.application.CashRepository cash,
                                  com.opeshealth.revenue_cycle.application.MoneyControls money) {
        return new BillingService(tx, repo, dir, events, idem, clock, invoiceStart, paymentStart, cash).withAudit(auditRecorder).withMoneyControls(money);
    }

    /** Invoice + payment sync handlers (D123-D125): the billing service joined to the sync batch's transaction (CallerTransaction); gated by api.revenue_cycle. */
    private java.util.List<com.opeshealth.platform.application.EntitySyncHandler> revenueSync(RevenueRepository repo, PatientDirectory dir, RevenueEvents events, IdempotencyKeys idem, Clock clock,
            long invoiceStart, long paymentStart, com.opeshealth.revenue_cycle.application.CashRepository cash, tools.jackson.databind.json.JsonMapper mapper, JdbcTemplate jdbc) {
        var joined = new com.opeshealth.platform.infrastructure.persistence.CallerTransaction();
        var money = new com.opeshealth.revenue_cycle.application.MoneyControls(joined, jdbc, repo, new JdbcTariffRepository(jdbc), idem, clock, moneyDefaultEnforced).withAudit(auditRecorder);   // offline-synced invoices and payments obey the same money rules
        return com.opeshealth.revenue_cycle.infrastructure.sync.RevenueSyncHandlers.of(new BillingService(joined, repo, dir, events, idem, clock, invoiceStart, paymentStart, cash).withAudit(auditRecorder).withMoneyControls(money), mapper,
                new com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags(joined, jdbc));
    }

    @Bean
    com.opeshealth.platform.application.EntitySyncHandler invoiceSyncHandler(RevenueRepository repo, @Qualifier("revenuePatientDirectory") PatientDirectory dir, RevenueEvents events, IdempotencyKeys idem, Clock clock,
            @Value("${opes.revenue.invoice-start:81}") long invoiceStart, @Value("${opes.revenue.payment-start:101}") long paymentStart, com.opeshealth.revenue_cycle.application.CashRepository cash,
            tools.jackson.databind.json.JsonMapper mapper, JdbcTemplate jdbc) {
        return revenueSync(repo, dir, events, idem, clock, invoiceStart, paymentStart, cash, mapper, jdbc).get(0);
    }

    @Bean
    com.opeshealth.platform.application.EntitySyncHandler paymentSyncHandler(RevenueRepository repo, @Qualifier("revenuePatientDirectory") PatientDirectory dir, RevenueEvents events, IdempotencyKeys idem, Clock clock,
            @Value("${opes.revenue.invoice-start:81}") long invoiceStart, @Value("${opes.revenue.payment-start:101}") long paymentStart, com.opeshealth.revenue_cycle.application.CashRepository cash,
            tools.jackson.databind.json.JsonMapper mapper, JdbcTemplate jdbc) {
        return revenueSync(repo, dir, events, idem, clock, invoiceStart, paymentStart, cash, mapper, jdbc).get(1);
    }

    @Bean
    com.opeshealth.revenue_cycle.application.CashService cashService(TenantScopedTransactions tx, com.opeshealth.revenue_cycle.application.CashRepository repo, @Qualifier("revenuePatientDirectory") PatientDirectory dir,
                                                                      RevenueEvents events, IdempotencyKeys idem, Clock clock,
                                                                      org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.RulePolicies> policies) {
        return new com.opeshealth.revenue_cycle.application.CashService(tx, repo, dir, events, idem, clock).withAudit(auditRecorder)
                .withRulePolicies(policies.getIfAvailable(() -> com.opeshealth.platform.application.RulePolicies.LEGACY));
    }

    @Bean
    com.opeshealth.revenue_cycle.application.CashMigrationService cashMigrationService(TenantScopedTransactions tx, com.opeshealth.revenue_cycle.application.CashRepository repo, @Qualifier("revenuePatientDirectory") PatientDirectory dir,
            RevenueEvents events, com.opeshealth.platform.application.migration.MigrationRuns runs, Clock clock) {
        return new com.opeshealth.revenue_cycle.application.CashMigrationService(tx, repo, dir, events, runs, clock);
    }
}
