package com.opeshealth.occupational_health;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.occupational_health.application.OccupationalHealthService;
import com.opeshealth.occupational_health.domain.OccupationalHealth;
import com.opeshealth.occupational_health.domain.OccupationalHealth.*;
import com.opeshealth.occupational_health.domain.OccupationalHealthInstruments;
import com.opeshealth.occupational_health.infrastructure.JdbcOccupationalHealthRepository;
import com.opeshealth.occupational_health.infrastructure.OutboxOccupationalHealthEvents;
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

/** Module 40 (Occupational health) on real PostgreSQL as the NOBYPASSRLS role: published-rule vectors, roles, idempotency, If-Match, facility scope and RLS. */
class OccupationalHealthTest {
    private static EmbeddedPostgres pg;
    private static OccupationalHealthService svc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(OccupationalHealthTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE m_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_m1','M1'),('ten_m2','M2')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("m_login", "postgres"), "m_login", "x");
        JdbcTemplate app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new OccupationalHealthService(tx, new JdbcOccupationalHealthRepository(app), (c, id) -> java.util.Optional.empty(), new OutboxOccupationalHealthEvents(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role) { return new TenantContext(tenant, Set.of("f1"), "u-" + role + "-" + tenant, Set.of(role), false); }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    private static OccupationalHealthService.AssessmentInput in(String key, Map<String, Object> inputs) { return new OccupationalHealthService.AssessmentInput("f1", null, key, inputs); }


    @Test
    void noiseAndThresholdShiftVectors() {
        assertThat(e("noise_dose_niosh", Map.of("level_dba", 85, "duration_hours", 8)).score().doubleValue()).isEqualTo(100.0);
        assertThat(e("noise_dose_niosh", Map.of("level_dba", 88, "duration_hours", 4)).score().doubleValue()).isEqualTo(100.0);    // 3 dB exchange: 4 h at 88
        assertThat(e("noise_dose_niosh", Map.of("level_dba", 82, "duration_hours", 8)).band()).isEqualTo("below_rel");
        assertThat(e("noise_dose_osha", Map.of("level_dba", 90, "duration_hours", 8)).score().doubleValue()).isEqualTo(100.0);
        assertThat(e("noise_dose_osha", Map.of("level_dba", 95, "duration_hours", 4)).score().doubleValue()).isEqualTo(100.0);    // 5 dB exchange: 4 h at 95
        assertThat(e("noise_dose_osha", Map.of("level_dba", 90, "duration_hours", 4)).band()).isEqualTo("at_or_above_action_level");
        assertThat(e("osha_standard_threshold_shift", Map.of("baseline_2k", 10, "baseline_3k", 10, "baseline_4k", 10, "current_2k", 20, "current_3k", 20, "current_4k", 20)).band()).isEqualTo("standard_threshold_shift");
        assertThat(e("osha_standard_threshold_shift", Map.of("baseline_2k", 10, "baseline_3k", 10, "baseline_4k", 10, "current_2k", 15, "current_3k", 15, "current_4k", 15)).flags()).isEmpty();
    }

    private static Evaluation e(String code, Map<String, Object> in) { return OccupationalHealthInstruments.ALL.get(code).evaluate(in); }


    @Test
    void everyRuleCitesItsStandardAndRejectsBadInput() {
        assertThat(OccupationalHealthInstruments.ALL).isNotEmpty();
        for (var i : OccupationalHealthInstruments.ALL.values()) {
            assertThat(i.rule().standard()).isNotBlank();
            assertThat(i.rule().edition()).isNotBlank();
            assertThat(i.rule().citation()).isNotBlank();
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> i.evaluate(Map.of("not_an_input", 1)));
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> i.evaluate(Map.of()));
        }
        assertThat(OccupationalHealth.VERIFICATION_BANNER).startsWith("verification required");
    }

    @Test
    void recordIsIdempotentRolesFacilityReviewAndRls() {
        var w = ctx("ten_m1", "clinician");
        var inp = in("noise_dose_niosh", Map.of("level_dba", 91, "duration_hours", 6));
        Assessment a = svc.record(w, inp, "k-1");
        assertThat(a.status()).isEqualTo(Status.RECORDED);
        assertThat(a.ruleEdition()).isNotBlank();
        assertThat(svc.record(w, inp, "k-1").id()).isEqualTo(a.id());                                                       // idempotent replay
        assertThat(fail(() -> svc.record(w, in("noise_dose_niosh", Map.of("level_dba", 80, "duration_hours", 2)), "k-1"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> svc.record(w, inp, null))).isEqualTo(Kind.INVALID);                                           // Idempotency-Key required
        assertThat(fail(() -> svc.record(w, in("no_such_instrument", Map.of()), "k-2"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.record(ctx("ten_m1", "patient"), inp, "k-3"))).isEqualTo(Kind.FORBIDDEN);               // role before body
        assertThat(fail(() -> svc.record(ctx("ten_m1", "patient"), null, "k-3"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.record(w, new OccupationalHealthService.AssessmentInput("f-other", null, "noise_dose_niosh", Map.of("level_dba", 91, "duration_hours", 6)), "k-4"))).isEqualTo(Kind.FACILITY_FORBIDDEN);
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
