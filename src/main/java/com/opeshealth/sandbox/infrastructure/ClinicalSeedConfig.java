package com.opeshealth.sandbox.infrastructure;

import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.sandbox.application.ClinicalJourneySeeder;
import com.opeshealth.sandbox.application.SeedClock;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * ONE-SHOT synthetic clinical dataset (deploy/compose/RUNBOOK.md, "Synthetic clinical dataset"). Exists ONLY when
 * {@code opes.seed.clinical.enabled=true} (default OFF, never set for the running app). It then also replaces the application clock with a
 * {@link SeedClock} so records carry their journey dates; with {@code run-on-startup} the process seeds and exits.
 * The seeder re-checks every guard itself (environment, profile, demo tenant).
 */
@Configuration
@ConditionalOnProperty(name = {"opes.seed.clinical.enabled", "opes.api.v1.enabled"}, havingValue = "true")
public class ClinicalSeedConfig {
    private static final Logger LOG = LoggerFactory.getLogger(ClinicalSeedConfig.class);

    @Bean @Primary
    SeedClock seedClock() { return new SeedClock(); }

    @Bean
    ClinicalJourneySeeder.TenantInfo clinicalSeedTenantInfo(TenantScopedTransactions tx, JdbcTemplate jdbc) {
        return new ClinicalJourneySeeder.TenantInfo() {
            @Override public boolean isDemoTenant(TenantContext ctx) {
                return Boolean.TRUE.equals(tx.execute(ctx, () -> jdbc.query("select is_demo from platform.tenants where tenant_id = ?", rs -> rs.next() && rs.getBoolean(1), ctx.tenantId())));
            }
            @Override public boolean facilityExists(TenantContext ctx, String facilityId) {
                Integer n = tx.execute(ctx, () -> jdbc.queryForObject("select count(*) from platform.facilities where tenant_id = ? and facility_id = ?", Integer.class, ctx.tenantId(), facilityId));
                return n != null && n > 0;
            }
            @Override public List<ClinicalJourneySeeder.Actor> staff(TenantContext ctx) {
                return tx.execute(ctx, () -> jdbc.query("select subject_id, display_name, facility_ids, login_roles from platform.user_memberships where tenant_id = ? and status = 'active'",
                        (rs, i) -> new ClinicalJourneySeeder.Actor(rs.getString(1), rs.getString(2), Set.of((String[]) rs.getArray(3).getArray()), Set.of((String[]) rs.getArray(4).getArray())), ctx.tenantId()));
            }
        };
    }

    @Bean
    ClinicalJourneySeeder clinicalJourneySeeder(Environment env, TenantScopedTransactions tx, ClinicalJourneySeeder.TenantInfo info, IdempotencyKeys idem, SeedClock clock,
            @Value("${opes.seed.clinical.enabled:false}") boolean enabled, @Value("${opes.security.environment:production}") String environment,
            @Value("${opes.seed.clinical.allow-prod-profile:false}") boolean allowProd, @Value("${opes.seed.clinical.tenant-id:}") String tenant,
            @Value("${opes.seed.clinical.facility-id:}") String facility, @Value("${opes.seed.clinical.patients:120}") int patients, @Value("${opes.seed.clinical.drugs:500}") int drugs,
            @Value("${opes.seed.clinical.enable-gates:}") String gates,
            ObjectProvider<com.opeshealth.patient_access.application.PatientService> patientsSvc,
            ObjectProvider<com.opeshealth.outpatient_clinical.application.flow.QueueService> queue,
            ObjectProvider<com.opeshealth.outpatient_clinical.application.flow.SchedulingService> scheduling,
            ObjectProvider<com.opeshealth.outpatient_clinical.application.TriageService> triage,
            ObjectProvider<com.opeshealth.outpatient_clinical.application.EncounterService> encounters,
            ObjectProvider<com.opeshealth.outpatient_clinical.application.FollowUpService> followUps,
            ObjectProvider<com.opeshealth.diagnostics.application.LabService> labs,
            ObjectProvider<com.opeshealth.diagnostics.application.RadiologyService> radiology,
            ObjectProvider<com.opeshealth.diagnostics.application.DiagnosticsControlsService> dctl,
            ObjectProvider<com.opeshealth.orders_medication.application.RxService> rx,
            ObjectProvider<com.opeshealth.orders_medication.application.StockService> stock,
            ObjectProvider<com.opeshealth.orders_medication.application.ProductIdentifierService> pids,
            ObjectProvider<com.opeshealth.orders_medication.application.EmarService> emar,
            ObjectProvider<com.opeshealth.inpatient_acute.application.InpatientService> inpatient,
            ObjectProvider<com.opeshealth.inpatient_acute.application.News2Service> news2,
            ObjectProvider<com.opeshealth.revenue_cycle.application.ChargePostingService> charges,
            ObjectProvider<com.opeshealth.revenue_cycle.application.BillingService> billing,
            ObjectProvider<com.opeshealth.revenue_cycle.application.CatalogueService> catalogue,
            ObjectProvider<com.opeshealth.revenue_cycle.application.PricingService> pricing,
            ObjectProvider<com.opeshealth.revenue_cycle.application.TariffLedgerService> tariffs,
            ObjectProvider<com.opeshealth.platform.application.ClinicalGateService> gateSvc) {
        var settings = new ClinicalJourneySeeder.Settings(enabled, environment, Arrays.asList(env.getActiveProfiles()), allowProd, tenant, facility, patients, drugs,
                Arrays.stream(gates.split(",")).map(String::trim).filter(g -> !g.isEmpty()).toList());
        var services = new ClinicalJourneySeeder.Services(patientsSvc.getIfAvailable(), queue.getIfAvailable(), scheduling.getIfAvailable(), triage.getIfAvailable(), encounters.getIfAvailable(),
                followUps.getIfAvailable(), labs.getIfAvailable(), radiology.getIfAvailable(), dctl.getIfAvailable(), rx.getIfAvailable(), stock.getIfAvailable(), pids.getIfAvailable(),
                emar.getIfAvailable(), inpatient.getIfAvailable(), news2.getIfAvailable(), charges.getIfAvailable(), billing.getIfAvailable(), catalogue.getIfAvailable(), pricing.getIfAvailable(),
                tariffs.getIfAvailable(), gateSvc.getIfAvailable());
        return new ClinicalJourneySeeder(settings, tx, info, idem, clock, services);
    }

    @Bean
    @ConditionalOnProperty(name = "opes.seed.clinical.run-on-startup", havingValue = "true")
    ApplicationRunner clinicalSeedRunner(ClinicalJourneySeeder seeder, ApplicationContext ctx, @Value("${opes.seed.clinical.exit-after:true}") boolean exit) {
        return args -> {
            int code = 0;
            try {
                LOG.info("clinical seed: {}", ClinicalJourneySeeder.describe(seeder.seed()));
            } catch (RuntimeException e) {
                LOG.error("clinical seed refused or failed: {}", e.getMessage());
                code = 2;
            }
            if (exit) { final int c = code; System.exit(SpringApplication.exit(ctx, () -> c)); }
        };
    }

}
