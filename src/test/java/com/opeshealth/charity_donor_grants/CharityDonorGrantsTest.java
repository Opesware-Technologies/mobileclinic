package com.opeshealth.charity_donor_grants;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.charity_donor_grants.application.CharityDonorGrantsService;
import com.opeshealth.charity_donor_grants.domain.CharityDonorGrants;
import com.opeshealth.charity_donor_grants.domain.CharityDonorGrants.*;
import com.opeshealth.charity_donor_grants.domain.CharityDonorGrantsInstruments;
import com.opeshealth.charity_donor_grants.infrastructure.JdbcCharityDonorGrantsRepository;
import com.opeshealth.charity_donor_grants.infrastructure.OutboxCharityDonorGrantsEvents;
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

/** Module 57 (Charity, donor and grant management) on real PostgreSQL as the NOBYPASSRLS role: published-rule vectors, roles, idempotency, If-Match, facility scope and RLS. */
class CharityDonorGrantsTest {
    private static EmbeddedPostgres pg;
    private static CharityDonorGrantsService svc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(CharityDonorGrantsTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE m_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_m1','M1'),('ten_m2','M2')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("m_login", "postgres"), "m_login", "x");
        JdbcTemplate app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new CharityDonorGrantsService(tx, new JdbcCharityDonorGrantsRepository(app), (c, id) -> java.util.Optional.empty(), new OutboxCharityDonorGrantsEvents(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role) { return new TenantContext(tenant, Set.of("f1"), "u-" + role + "-" + tenant, Set.of(role), false); }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    private static CharityDonorGrantsService.AssessmentInput in(String key, Map<String, Object> inputs) { return new CharityDonorGrantsService.AssessmentInput("f1", null, key, inputs); }


    @Test
    void fundAndBurnVectors() {
        var ok = e("restricted_fund_position", Map.of("opening_balance", 1000, "receipts", 500, "expenditures", 700));
        assertThat(ok.score().doubleValue()).isEqualTo(800.0);
        assertThat(ok.band()).isEqualTo("funds_available");
        var over = e("restricted_fund_position", Map.of("opening_balance", 100, "receipts", 0, "expenditures", 150));
        assertThat(over.score().doubleValue()).isEqualTo(-50.0);
        assertThat(over.flags()).containsExactly("overspent_restricted_fund");
        assertThat(e("restricted_fund_position", Map.of("opening_balance", 100, "receipts", 0, "expenditures", 100)).band()).isEqualTo("fully_utilised");
        // 60 % spent, 40 % of the period elapsed, tolerance 10 -> gap +20 -> overspending
        assertThat(e("grant_burn_rate", Map.of("grant_amount", 1000, "spent_to_date", 600, "elapsed_period_pct", 40, "tolerance_pct", 10)).band()).isEqualTo("overspending");
        assertThat(e("grant_burn_rate", Map.of("grant_amount", 1000, "spent_to_date", 450, "elapsed_period_pct", 40, "tolerance_pct", 10)).band()).isEqualTo("within_tolerance");
        assertThat(e("grant_burn_rate", Map.of("grant_amount", 1000, "spent_to_date", 100, "elapsed_period_pct", 40, "tolerance_pct", 10)).band()).isEqualTo("underspending");
    }

    private static Evaluation e(String code, Map<String, Object> in) { return CharityDonorGrantsInstruments.ALL.get(code).evaluate(in); }


    @Test
    void everyRuleCitesItsStandardAndRejectsBadInput() {
        assertThat(CharityDonorGrantsInstruments.ALL).isNotEmpty();
        for (var i : CharityDonorGrantsInstruments.ALL.values()) {
            assertThat(i.rule().standard()).isNotBlank();
            assertThat(i.rule().edition()).isNotBlank();
            assertThat(i.rule().citation()).isNotBlank();
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> i.evaluate(Map.of("not_an_input", 1)));
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> i.evaluate(Map.of()));
        }
        assertThat(CharityDonorGrants.VERIFICATION_BANNER).startsWith("verification required");
    }

    @Test
    void recordIsIdempotentRolesFacilityReviewAndRls() {
        var w = ctx("ten_m1", "admin");
        var inp = in("restricted_fund_position", Map.of("opening_balance", 1000, "receipts", 0, "expenditures", 1200));
        Assessment a = svc.record(w, inp, "k-1");
        assertThat(a.status()).isEqualTo(Status.RECORDED);
        assertThat(a.ruleEdition()).isNotBlank();
        assertThat(svc.record(w, inp, "k-1").id()).isEqualTo(a.id());                                                       // idempotent replay
        assertThat(fail(() -> svc.record(w, in("restricted_fund_position", Map.of("opening_balance", 1000, "receipts", 0, "expenditures", 100)), "k-1"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> svc.record(w, inp, null))).isEqualTo(Kind.INVALID);                                           // Idempotency-Key required
        assertThat(fail(() -> svc.record(w, in("no_such_instrument", Map.of()), "k-2"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.record(ctx("ten_m1", "patient"), inp, "k-3"))).isEqualTo(Kind.FORBIDDEN);               // role before body
        assertThat(fail(() -> svc.record(ctx("ten_m1", "patient"), null, "k-3"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.record(w, new CharityDonorGrantsService.AssessmentInput("f-other", null, "restricted_fund_position", Map.of("opening_balance", 1000, "receipts", 0, "expenditures", 1200)), "k-4"))).isEqualTo(Kind.FACILITY_FORBIDDEN);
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
