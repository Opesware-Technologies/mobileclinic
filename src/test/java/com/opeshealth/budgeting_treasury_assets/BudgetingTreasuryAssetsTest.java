package com.opeshealth.budgeting_treasury_assets;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.budgeting_treasury_assets.application.BudgetingTreasuryAssetsService;
import com.opeshealth.budgeting_treasury_assets.domain.BudgetingTreasuryAssets;
import com.opeshealth.budgeting_treasury_assets.domain.BudgetingTreasuryAssets.*;
import com.opeshealth.budgeting_treasury_assets.domain.BudgetingTreasuryAssetsInstruments;
import com.opeshealth.budgeting_treasury_assets.infrastructure.JdbcBudgetingTreasuryAssetsRepository;
import com.opeshealth.budgeting_treasury_assets.infrastructure.OutboxBudgetingTreasuryAssetsEvents;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Module 56 (Budgeting, treasury and fixed assets) on real PostgreSQL as the NOBYPASSRLS role: published-rule vectors, roles, idempotency, If-Match, facility scope and RLS. */
class BudgetingTreasuryAssetsTest {
    private static EmbeddedPostgres pg;
    private static BudgetingTreasuryAssetsService svc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(BudgetingTreasuryAssetsTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE m_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_m1','M1'),('ten_m2','M2')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("m_login", "postgres"), "m_login", "x");
        JdbcTemplate app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new BudgetingTreasuryAssetsService(tx, new JdbcBudgetingTreasuryAssetsRepository(app), (c, id) -> java.util.Optional.empty(), new OutboxBudgetingTreasuryAssetsEvents(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role) { return new TenantContext(tenant, Set.of("f1"), "u-" + role + "-" + tenant, Set.of(role), false); }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    private static BudgetingTreasuryAssetsService.AssessmentInput in(String key, Map<String, Object> inputs) { return new BudgetingTreasuryAssetsService.AssessmentInput("f1", null, key, inputs); }


    @Test
    void depreciationAndVarianceVectors() {
        // cost 10 000, residual 1 000, 9 years: annual 1 000; after 4 years accumulated 4 000, carrying 6 000
        var sl = e("straight_line_depreciation", Map.of("cost", 10000, "residual_value", 1000, "useful_life_years", 9, "years_elapsed", 4));
        assertThat(sl.score().doubleValue()).isEqualTo(6000.0);
        assertThat(sl.band()).isEqualTo("in_service");
        var done = e("straight_line_depreciation", Map.of("cost", 10000, "residual_value", 1000, "useful_life_years", 9, "years_elapsed", 12));
        assertThat(done.score().doubleValue()).isEqualTo(1000.0);
        assertThat(done.flags()).containsExactly("fully_depreciated");
        // cost 10 000, residual 1 000, life 2 -> rate 1 - sqrt(0.1) = 68.3772 %; after 1 year carrying 3 162.28
        var db = e("declining_balance_depreciation", Map.of("cost", 10000, "residual_value", 1000, "useful_life_years", 2, "years_elapsed", 1));
        assertThat(db.score().doubleValue()).isEqualTo(3162.28);
        assertThat(e("declining_balance_depreciation", Map.of("cost", 10000, "residual_value", 1000, "useful_life_years", 2, "years_elapsed", 2)).score().doubleValue()).isEqualTo(1000.0);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> e("straight_line_depreciation", Map.of("cost", 100, "residual_value", 200, "useful_life_years", 5, "years_elapsed", 1)));
        assertThat(e("budget_variance", Map.of("budget", 1000, "actual", 1100, "kind", "expense")).band()).isEqualTo("adverse");
        assertThat(e("budget_variance", Map.of("budget", 1000, "actual", 1100, "kind", "income")).band()).isEqualTo("favourable");
        assertThat(e("budget_variance", Map.of("budget", 1000, "actual", 1000, "kind", "income")).band()).isEqualTo("on_budget");
        assertThat(e("budget_variance", Map.of("budget", 1000, "actual", 1100, "kind", "expense")).details().get("variancePercentOfBudget").toString()).isEqualTo("10.00");
    }

    private static Evaluation e(String code, Map<String, Object> in) { return BudgetingTreasuryAssetsInstruments.ALL.get(code).evaluate(in); }


    @Test
    void everyRuleCitesItsStandardAndRejectsBadInput() {
        assertThat(BudgetingTreasuryAssetsInstruments.ALL).isNotEmpty();
        for (var i : BudgetingTreasuryAssetsInstruments.ALL.values()) {
            assertThat(i.rule().standard()).isNotBlank();
            assertThat(i.rule().edition()).isNotBlank();
            assertThat(i.rule().citation()).isNotBlank();
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> i.evaluate(Map.of("not_an_input", 1)));
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> i.evaluate(Map.of()));
        }
        assertThat(BudgetingTreasuryAssets.VERIFICATION_BANNER).startsWith("verification required");
    }

    @Test
    void recordIsIdempotentRolesFacilityReviewAndRls() {
        var w = ctx("ten_m1", "admin");
        var inp = in("budget_variance", Map.of("budget", 1000, "actual", 900, "kind", "expense"));
        Assessment a = svc.record(w, inp, "k-1");
        assertThat(a.status()).isEqualTo(Status.RECORDED);
        assertThat(a.ruleEdition()).isNotBlank();
        assertThat(svc.record(w, inp, "k-1").id()).isEqualTo(a.id());                                                       // idempotent replay
        assertThat(fail(() -> svc.record(w, in("budget_variance", Map.of("budget", 1000, "actual", 800, "kind", "expense")), "k-1"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> svc.record(w, inp, null))).isEqualTo(Kind.INVALID);                                           // Idempotency-Key required
        assertThat(fail(() -> svc.record(w, in("no_such_instrument", Map.of()), "k-2"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.record(ctx("ten_m1", "patient"), inp, "k-3"))).isEqualTo(Kind.FORBIDDEN);               // role before body
        assertThat(fail(() -> svc.record(ctx("ten_m1", "patient"), null, "k-3"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.record(w, new BudgetingTreasuryAssetsService.AssessmentInput("f-other", null, "budget_variance", Map.of("budget", 1000, "actual", 900, "kind", "expense")), "k-4"))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(svc.standards(w)).isNotEmpty();
        assertThat(fail(() -> svc.standards(ctx("ten_m1", "patient")))).isEqualTo(Kind.FORBIDDEN);

        var r = ctx("ten_m1", "admin");
        assertThat(fail(() -> svc.review(r, a.id(), null, "ok"))).isEqualTo(Kind.INVALID);                                 // If-Match required
        assertThat(fail(() -> svc.review(r, a.id(), 99L, "ok"))).isEqualTo(Kind.VERSION_CONFLICT);
        if (!a.flags().isEmpty()) assertThat(fail(() -> svc.review(r, a.id(), a.version(), null))).isEqualTo(Kind.INVALID);
        Assessment done = svc.review(r, a.id(), a.version(), "reviewed");
        assertThat(done.status()).isEqualTo(Status.REVIEWED);
        assertThat(done.reviewedBy()).isEqualTo(r.actorId());
        assertThat(fail(() -> svc.review(r, a.id(), done.version(), "again"))).isEqualTo(Kind.STATE_CONFLICT);

        // RLS: the other tenant sees nothing and cannot read it
        var other = ctx("ten_m2", "admin");
        assertThat(fail(() -> svc.get(other, a.id()))).isEqualTo(Kind.NOT_FOUND);
        assertThat(svc.list(other, null, null, null, null, 50).items()).isEmpty();
        assertThat(svc.list(r, null, null, null, null, 50).items()).extracting(Assessment::id).contains(a.id());
    }
}
