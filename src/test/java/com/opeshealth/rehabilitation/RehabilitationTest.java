package com.opeshealth.rehabilitation;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.rehabilitation.application.RehabilitationService;
import com.opeshealth.rehabilitation.domain.Rehabilitation;
import com.opeshealth.rehabilitation.domain.Rehabilitation.*;
import com.opeshealth.rehabilitation.domain.RehabilitationInstruments;
import com.opeshealth.rehabilitation.infrastructure.JdbcRehabilitationRepository;
import com.opeshealth.rehabilitation.infrastructure.OutboxRehabilitationEvents;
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

/** Module 33 (Rehabilitation and physiotherapy) on real PostgreSQL as the NOBYPASSRLS role: published-rule vectors, roles, idempotency, If-Match, facility scope and RLS. */
class RehabilitationTest {
    private static EmbeddedPostgres pg;
    private static RehabilitationService svc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(RehabilitationTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE m_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_m1','M1'),('ten_m2','M2')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("m_login", "postgres"), "m_login", "x");
        JdbcTemplate app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new RehabilitationService(tx, new JdbcRehabilitationRepository(app), (c, id) -> "p1".equals(id) ? java.util.Optional.of(new com.opeshealth.patient_access.application.PatientSummary(id, "f1", "N1", "Test Patient", 30, "female", null, "en")) : java.util.Optional.empty(), new OutboxRehabilitationEvents(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role) { return new TenantContext(tenant, Set.of("f1"), "u-" + role + "-" + tenant, Set.of(role), false); }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    private static RehabilitationService.AssessmentInput in(String key, Map<String, Object> inputs) { return new RehabilitationService.AssessmentInput("f1", "p1", key, inputs); }


    @Test
    void barthelAndTugVectors() {
        var full = Map.<String, Object>of("feeding", 10, "bathing", 5, "grooming", 5, "dressing", 10, "bowels", 10, "bladder", 10, "toilet", 10, "transfers", 15, "mobility", 15, "stairs", 10);
        assertThat(e("barthel_index", full).score().intValue()).isEqualTo(100);
        assertThat(e("barthel_index", full).band()).isEqualTo("independent");
        var part = Map.<String, Object>of("feeding", 5, "bathing", 0, "grooming", 0, "dressing", 5, "bowels", 10, "bladder", 5, "toilet", 5, "transfers", 10, "mobility", 5, "stairs", 0);   // 45
        assertThat(e("barthel_index", part).score().intValue()).isEqualTo(45);
        assertThat(e("barthel_index", part).band()).isEqualTo("severe_dependence");
        var bad = new java.util.HashMap<String, Object>(full);
        bad.put("transfers", 7);                                                           // not a Barthel level
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> e("barthel_index", bad));
        assertThat(e("timed_up_and_go", Map.of("seconds", 11.9)).band()).isEqualTo("lower_fall_risk");
        assertThat(e("timed_up_and_go", Map.of("seconds", 12)).flags()).containsExactly("increased_fall_risk");
    }

    private static Evaluation e(String code, Map<String, Object> in) { return RehabilitationInstruments.ALL.get(code).evaluate(in); }


    @Test
    void everyRuleCitesItsStandardAndRejectsBadInput() {
        assertThat(RehabilitationInstruments.ALL).isNotEmpty();
        for (var i : RehabilitationInstruments.ALL.values()) {
            assertThat(i.rule().standard()).isNotBlank();
            assertThat(i.rule().edition()).isNotBlank();
            assertThat(i.rule().citation()).isNotBlank();
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> i.evaluate(Map.of("not_an_input", 1)));
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> i.evaluate(Map.of()));
        }
        assertThat(Rehabilitation.VERIFICATION_BANNER).startsWith("verification required");
    }

    @Test
    void recordIsIdempotentRolesFacilityReviewAndRls() {
        var w = ctx("ten_m1", "clinician");
        var inp = in("timed_up_and_go", Map.of("seconds", 13));
        Assessment a = svc.record(w, inp, "k-1");
        assertThat(a.status()).isEqualTo(Status.RECORDED);
        assertThat(a.ruleEdition()).isNotBlank();
        assertThat(svc.record(w, inp, "k-1").id()).isEqualTo(a.id());                                                       // idempotent replay
        assertThat(fail(() -> svc.record(w, in("timed_up_and_go", Map.of("seconds", 9)), "k-1"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> svc.record(w, inp, null))).isEqualTo(Kind.INVALID);                                           // Idempotency-Key required
        assertThat(fail(() -> svc.record(w, in("no_such_instrument", Map.of()), "k-2"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.record(ctx("ten_m1", "patient"), inp, "k-3"))).isEqualTo(Kind.FORBIDDEN);               // role before body
        assertThat(fail(() -> svc.record(ctx("ten_m1", "patient"), null, "k-3"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.record(w, new RehabilitationService.AssessmentInput("f-other", "p1", "timed_up_and_go", Map.of("seconds", 13)), "k-4"))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(svc.standards(w)).isNotEmpty();
        assertThat(fail(() -> svc.record(w, new RehabilitationService.AssessmentInput("f1", null, inp.instrument(), inp.inputs()), "k-5"))).isEqualTo(Kind.INVALID);       // patient is mandatory
        assertThat(fail(() -> svc.record(w, new RehabilitationService.AssessmentInput("f1", "p-missing", inp.instrument(), inp.inputs()), "k-6"))).isEqualTo(Kind.NOT_FOUND);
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
