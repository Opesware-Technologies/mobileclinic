package com.opeshealth.chw_mobile;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.chw_mobile.application.ChwMobileService;
import com.opeshealth.chw_mobile.domain.ChwMobile;
import com.opeshealth.chw_mobile.domain.ChwMobile.*;
import com.opeshealth.chw_mobile.domain.ChwMobileInstruments;
import com.opeshealth.chw_mobile.infrastructure.JdbcChwMobileRepository;
import com.opeshealth.chw_mobile.infrastructure.OutboxChwMobileEvents;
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

/** Module 44 (Community health worker mobile) on real PostgreSQL as the NOBYPASSRLS role: published-rule vectors, roles, idempotency, If-Match, facility scope and RLS. */
class ChwMobileTest {
    private static EmbeddedPostgres pg;
    private static ChwMobileService svc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ChwMobileTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE m_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_m1','M1'),('ten_m2','M2')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("m_login", "postgres"), "m_login", "x");
        JdbcTemplate app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new ChwMobileService(tx, new JdbcChwMobileRepository(app), (c, id) -> java.util.Optional.empty(), new OutboxChwMobileEvents(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role) { return new TenantContext(tenant, Set.of("f1"), "u-" + role + "-" + tenant, Set.of(role), false); }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    private static ChwMobileService.AssessmentInput in(String key, Map<String, Object> inputs) { return new ChwMobileService.AssessmentInput("f1", null, key, inputs); }


    @Test
    void muacAndBreathingVectors() {
        assertThat(e("muac_6_59_months", Map.of("muac_mm", 114, "bilateral_pitting_oedema", false)).band()).isEqualTo("severe_acute_malnutrition");
        assertThat(e("muac_6_59_months", Map.of("muac_mm", 115, "bilateral_pitting_oedema", false)).band()).isEqualTo("moderate_acute_malnutrition");
        assertThat(e("muac_6_59_months", Map.of("muac_mm", 124, "bilateral_pitting_oedema", false)).band()).isEqualTo("moderate_acute_malnutrition");
        assertThat(e("muac_6_59_months", Map.of("muac_mm", 125, "bilateral_pitting_oedema", false)).band()).isEqualTo("normal");
        assertThat(e("muac_6_59_months", Map.of("muac_mm", 140, "bilateral_pitting_oedema", true)).band()).isEqualTo("severe_acute_malnutrition");
        assertThat(e("fast_breathing_imci", Map.of("age_months", 1, "breaths_per_minute", 60)).band()).isEqualTo("fast_breathing");
        assertThat(e("fast_breathing_imci", Map.of("age_months", 1, "breaths_per_minute", 59)).band()).isEqualTo("normal_rate");
        assertThat(e("fast_breathing_imci", Map.of("age_months", 11, "breaths_per_minute", 50)).band()).isEqualTo("fast_breathing");
        assertThat(e("fast_breathing_imci", Map.of("age_months", 12, "breaths_per_minute", 49)).band()).isEqualTo("fast_breathing");
        assertThat(e("fast_breathing_imci", Map.of("age_months", 12, "breaths_per_minute", 39)).band()).isEqualTo("normal_rate");
    }

    private static Evaluation e(String code, Map<String, Object> in) { return ChwMobileInstruments.ALL.get(code).evaluate(in); }


    @Test
    void everyRuleCitesItsStandardAndRejectsBadInput() {
        assertThat(ChwMobileInstruments.ALL).isNotEmpty();
        for (var i : ChwMobileInstruments.ALL.values()) {
            assertThat(i.rule().standard()).isNotBlank();
            assertThat(i.rule().edition()).isNotBlank();
            assertThat(i.rule().citation()).isNotBlank();
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> i.evaluate(Map.of("not_an_input", 1)));
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> i.evaluate(Map.of()));
        }
        assertThat(ChwMobile.VERIFICATION_BANNER).startsWith("verification required");
    }

    @Test
    void recordIsIdempotentRolesFacilityReviewAndRls() {
        var w = ctx("ten_m1", "clinician");
        var inp = in("muac_6_59_months", Map.of("muac_mm", 110, "bilateral_pitting_oedema", false));
        Assessment a = svc.record(w, inp, "k-1");
        assertThat(a.status()).isEqualTo(Status.RECORDED);
        assertThat(a.ruleEdition()).isNotBlank();
        assertThat(svc.record(w, inp, "k-1").id()).isEqualTo(a.id());                                                       // idempotent replay
        assertThat(fail(() -> svc.record(w, in("muac_6_59_months", Map.of("muac_mm", 130, "bilateral_pitting_oedema", false)), "k-1"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> svc.record(w, inp, null))).isEqualTo(Kind.INVALID);                                           // Idempotency-Key required
        assertThat(fail(() -> svc.record(w, in("no_such_instrument", Map.of()), "k-2"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.record(ctx("ten_m1", "patient"), inp, "k-3"))).isEqualTo(Kind.FORBIDDEN);               // role before body
        assertThat(fail(() -> svc.record(ctx("ten_m1", "patient"), null, "k-3"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.record(w, new ChwMobileService.AssessmentInput("f-other", null, "muac_6_59_months", Map.of("muac_mm", 110, "bilateral_pitting_oedema", false)), "k-4"))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(svc.standards(w)).isNotEmpty();
        assertThat(fail(() -> svc.standards(ctx("ten_m1", "patient")))).isEqualTo(Kind.FORBIDDEN);

        var r = ctx("ten_m1", "clinician");
        assertThat(fail(() -> svc.review(r, a.id(), null, "ok"))).isEqualTo(Kind.INVALID);                                 // If-Match required
        assertThat(fail(() -> svc.review(r, a.id(), 99L, "ok"))).isEqualTo(Kind.VERSION_CONFLICT);
        if (!a.flags().isEmpty()) assertThat(fail(() -> svc.review(r, a.id(), a.version(), null))).isEqualTo(Kind.INVALID);
        Assessment done = svc.review(r, a.id(), a.version(), "reviewed");
        assertThat(done.status()).isEqualTo(Status.REVIEWED);
        assertThat(done.reviewedBy()).isEqualTo(r.actorId());
        assertThat(fail(() -> svc.review(r, a.id(), done.version(), "again"))).isEqualTo(Kind.STATE_CONFLICT);

        // RLS: the other tenant sees nothing and cannot read it
        var other = ctx("ten_m2", "clinician");
        assertThat(fail(() -> svc.get(other, a.id()))).isEqualTo(Kind.NOT_FOUND);
        assertThat(svc.list(other, null, null, null, null, 50).items()).isEmpty();
        assertThat(svc.list(r, null, null, null, null, 50).items()).extracting(Assessment::id).contains(a.id());
    }
}
