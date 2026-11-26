package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.sandbox.application.ClinicalJourneySeeder;
import com.opeshealth.sandbox.application.SandboxSeedGuard;
import java.util.List;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The synthetic clinical dataset seeder on the whole application: it refuses a non-demo tenant and a production profile without the explicit
 * allowance, runs every step through the public services AS the staff member of that step, and a second run creates nothing.
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ClinicalJourneySeederE2eTest extends E2eBase {
    static final String DEMO = "ten_seed_demo";
    static final String REAL = "ten_seed_real";
    static final String[][] STAFF = {{"sub-admin", "admin", "*"}, {"sub-clin", "clinician", "fac-main"}, {"sub-nurse", "triage_nurse", "fac-main"}, {"sub-lab", "lab_technician", "fac-main"},
            {"sub-rad", "radiographer", "fac-main"}, {"sub-pharm", "pharmacist", "fac-main"}, {"sub-cash", "cashier", "fac-main"}};

    static {
        for (String t : List.of(DEMO, REAL)) {
            OWNER.update("insert into platform.tenants (tenant_id, display_name, is_demo) values (?, ?, ?)", t, "Seed " + t, t.equals(DEMO));
            OWNER.update("insert into platform.facilities (tenant_id, facility_id, display_name) values (?, 'fac-main', 'Synthetic site')", t);
            for (String f : MODULE_FLAGS) OWNER.update("insert into platform.tenant_feature_flags (tenant_id, flag, enabled) values (?, ?, true)", t, f);
            for (String[] s : STAFF)
                OWNER.update("insert into platform.user_memberships (tenant_id, subject_id, display_name, facility_ids, login_roles, created_at, created_by, updated_at, updated_by) "
                        + "values (?, ?, ?, ?::text[], ?::text[], now(), 'test', now(), 'test')", t, t + "-" + s[0], "Synthetic " + s[1], "{" + s[2] + "}", "{" + s[1] + "}");
        }
    }

    @DynamicPropertySource
    static void seedProps(DynamicPropertyRegistry r) {
        r.add("opes.seed.clinical.enabled", () -> "true");
        r.add("opes.seed.clinical.tenant-id", () -> DEMO);
        r.add("opes.seed.clinical.facility-id", () -> "fac-main");
        r.add("opes.seed.clinical.patients", () -> "20");
        r.add("opes.seed.clinical.enable-gates", () -> "triage_scoring,news2_scoring");
    }

    @Autowired ClinicalJourneySeeder seeder;

    static ClinicalJourneySeeder.Settings settings(String tenant, String env, List<String> profiles, boolean allowProd) {
        return new ClinicalJourneySeeder.Settings(true, env, profiles, allowProd, tenant, "fac-main", 20, 500, List.of());
    }

    @Test @Order(1)
    void theGuardRefusesProductionAndNonDemoTenants() {
        assertThatThrownBy(() -> ClinicalJourneySeeder.check(new ClinicalJourneySeeder.Settings(false, "test", List.of(), false, DEMO, "fac-main", 1, 1, List.of()))).isInstanceOf(SandboxSeedGuard.Refused.class);
        assertThatThrownBy(() -> ClinicalJourneySeeder.check(settings(DEMO, "production", List.of(), false))).isInstanceOf(SandboxSeedGuard.Refused.class);
        assertThatThrownBy(() -> ClinicalJourneySeeder.check(settings(DEMO, "test", List.of("prod"), false))).isInstanceOf(SandboxSeedGuard.Refused.class).hasMessageContaining("prod");
        ClinicalJourneySeeder.check(settings(DEMO, "test", List.of("prod"), true));            // explicit one-shot allowance on a test server
        assertThatThrownBy(() -> ClinicalJourneySeeder.check(settings(DEMO, "production", List.of("prod"), true))).isInstanceOf(SandboxSeedGuard.Refused.class);
        assertThatThrownBy(() -> ClinicalJourneySeeder.check(settings(DEMO, "test", List.of(), true))).isInstanceOf(SandboxSeedGuard.Refused.class).hasMessageContaining("allow-prod-profile");
        assertThatThrownBy(() -> realSeeder().seed()).isInstanceOf(SandboxSeedGuard.Refused.class).hasMessageContaining("not a demo tenant");
        assertThat(owned("select count(*) from patient_access.patient where tenant_id = ?", REAL)).isZero();
    }

    @Autowired org.springframework.context.ApplicationContext ctx;

    ClinicalJourneySeeder realSeeder() {
        return new ClinicalJourneySeeder(settings(REAL, "test", List.of(), false), ctx.getBean(com.opeshealth.platform.application.TenantScopedTransactions.class),
                ctx.getBean(ClinicalJourneySeeder.TenantInfo.class), ctx.getBean(com.opeshealth.platform.application.IdempotencyKeys.class),
                ctx.getBean(com.opeshealth.sandbox.application.SeedClock.class), null);
    }

    @Test @Order(2)
    void seedsJourneysAsTheRightStaffAndIsIdempotent() {
        var first = seeder.seed();
        assertThat(first.failed()).as(ClinicalJourneySeeder.describe(first)).isEmpty();
        assertThat(owned("select count(*) from patient_access.patient where tenant_id = ?", DEMO)).isEqualTo(20);
        assertThat(owned("select count(*) from patient_access.patient where tenant_id = ? and phone not like '+2370000%'", DEMO)).isZero();
        assertThat(owned("select count(*) from revenue_cycle.catalogue_item where tenant_id = ? and kind = 'medication'", DEMO)).isEqualTo(500);
        assertThat(owned("select count(*) from orders_medication.stock_lot where tenant_id = ?", DEMO)).isEqualTo(500);
        assertThat(owned("select count(*) from revenue_cycle.tariff_price where tenant_id = ?", DEMO)).isGreaterThanOrEqualTo(600);
        // actor attribution: each record carries the staff member whose job it is
        assertThat(owned("select count(*) from outpatient_clinical.encounter where tenant_id = ? and clinician_actor_id <> ?", DEMO, DEMO + "-sub-clin")).isZero();
        assertThat(owned("select count(*) from outpatient_clinical.encounter where tenant_id = ?", DEMO)).isEqualTo(20);
        assertThat(owned("select count(*) from diagnostics.lab_order where tenant_id = ? and status = 'completed' and performed_by_actor = ?", DEMO, DEMO + "-sub-lab")).isGreaterThan(20);
        assertThat(owned("select count(*) from inpatient_acute.admission where tenant_id = ?", DEMO)).isEqualTo(7);
        assertThat(owned("select count(*) from orders_medication.emar_administration where tenant_id = ? and status = 'given' and administered_by = ?", DEMO, DEMO + "-sub-nurse")).isGreaterThan(0);
        // every consultation note carries its author's signature, every discharge its signed summary (gaps of earlier runs)
        assertThat(owned("select count(*) from outpatient_clinical.encounter_signature where tenant_id = ? and signed_by_actor = ?", DEMO, DEMO + "-sub-clin")).isEqualTo(20);
        assertThat(owned("select count(*) from inpatient_acute.admission a where a.tenant_id = ? and a.status = 'discharged' and not exists (select 1 from inpatient_acute.discharge_summary d where d.tenant_id = a.tenant_id and d.admission_id = a.id)", DEMO)).isZero();
        assertThat(owned("select count(*) from inpatient_acute.discharge_summary where tenant_id = ?", DEMO)).isGreaterThan(0);
        assertThat(owned("select count(*) from revenue_cycle.payment where tenant_id = ? and recorded_by_actor = ?", DEMO, DEMO + "-sub-cash")).isGreaterThan(0);
        assertThat(owned("select count(*) from patient_access.patient where tenant_id = ?", REAL)).isZero();
        // second run: nothing more
        var second = seeder.seed();
        assertThat(second.alreadySeeded()).isTrue();
        assertThat(owned("select count(*) from patient_access.patient where tenant_id = ?", DEMO)).isEqualTo(20);
        assertThat(owned("select count(*) from outpatient_clinical.encounter where tenant_id = ?", DEMO)).isEqualTo(20);
    }
}
