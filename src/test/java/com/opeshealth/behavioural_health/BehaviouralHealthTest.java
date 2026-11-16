package com.opeshealth.behavioural_health;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.behavioural_health.application.BehaviouralHealthService;
import com.opeshealth.behavioural_health.domain.BehaviouralHealth;
import com.opeshealth.behavioural_health.domain.BehaviouralHealth.*;
import com.opeshealth.behavioural_health.domain.BehaviouralHealthInstruments;
import com.opeshealth.behavioural_health.infrastructure.JdbcBehaviouralHealthRepository;
import com.opeshealth.behavioural_health.infrastructure.OutboxBehaviouralHealthEvents;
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

/** Module 32 (Behavioural health and psychiatry) on real PostgreSQL as the NOBYPASSRLS role: published-rule vectors, roles, idempotency, If-Match, facility scope and RLS. */
class BehaviouralHealthTest {
    private static EmbeddedPostgres pg;
    private static BehaviouralHealthService svc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(BehaviouralHealthTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE m_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_m1','M1'),('ten_m2','M2')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("m_login", "postgres"), "m_login", "x");
        JdbcTemplate app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new BehaviouralHealthService(tx, new JdbcBehaviouralHealthRepository(app), (c, id) -> "p1".equals(id) ? java.util.Optional.of(new com.opeshealth.patient_access.application.PatientSummary(id, "f1", "N1", "Test Patient", 30, "female", null, "en")) : java.util.Optional.empty(), new OutboxBehaviouralHealthEvents(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role) { return new TenantContext(tenant, Set.of("f1"), "u-" + role + "-" + tenant, Set.of(role), false); }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    private static BehaviouralHealthService.AssessmentInput in(String key, Map<String, Object> inputs) { return new BehaviouralHealthService.AssessmentInput("f1", "p1", key, inputs); }


    @Test
    void phq9GadAuditVectors() {
        var all0 = new java.util.HashMap<String, Object>();
        for (int i = 1; i <= 9; i++) all0.put("q" + i, 0);
        assertThat(e("phq9", all0).band()).isEqualTo("minimal");
        var m = new java.util.HashMap<String, Object>(all0);
        m.put("q9", 1); m.put("q1", 3); m.put("q2", 3); m.put("q3", 3);                  // 10 -> moderate, item 9 positive
        var r = e("phq9", m);
        assertThat(r.score().intValue()).isEqualTo(10);
        assertThat(r.band()).isEqualTo("moderate");
        assertThat(r.flags()).containsExactly("item9_positive_assess_suicide_risk");
        for (int i = 1; i <= 9; i++) all0.put("q" + i, 3);
        assertThat(e("phq9", all0).score().intValue()).isEqualTo(27);
        assertThat(e("phq9", all0).band()).isEqualTo("severe");
        var g = new java.util.HashMap<String, Object>();
        for (int i = 1; i <= 7; i++) g.put("q" + i, 2);                                    // 14 -> moderate
        assertThat(e("gad7", g).band()).isEqualTo("moderate");
        g.put("q1", 3);                                                                    // 15 -> severe, flag
        assertThat(e("gad7", g).band()).isEqualTo("severe");
        assertThat(e("gad7", g).flags()).isNotEmpty();
        assertThat(e("audit_c", Map.of("q1", 2, "q2", 1, "q3", 0, "sex", "female")).band()).isEqualTo("positive");   // 3, women 3+
        assertThat(e("audit_c", Map.of("q1", 2, "q2", 1, "q3", 0, "sex", "male")).band()).isEqualTo("negative");     // 3, men need 4
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> e("gad7", Map.of("q1", 4, "q2", 0, "q3", 0, "q4", 0, "q5", 0, "q6", 0, "q7", 0)));
    }

    private static Evaluation e(String code, Map<String, Object> in) { return BehaviouralHealthInstruments.ALL.get(code).evaluate(in); }


    @Test
    void everyRuleCitesItsStandardAndRejectsBadInput() {
        assertThat(BehaviouralHealthInstruments.ALL).isNotEmpty();
        for (var i : BehaviouralHealthInstruments.ALL.values()) {
            assertThat(i.rule().standard()).isNotBlank();
            assertThat(i.rule().edition()).isNotBlank();
            assertThat(i.rule().citation()).isNotBlank();
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> i.evaluate(Map.of("not_an_input", 1)));
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> i.evaluate(Map.of()));
        }
        assertThat(BehaviouralHealth.VERIFICATION_BANNER).startsWith("verification required");
    }

    @Test
    void recordIsIdempotentRolesFacilityReviewAndRls() {
        var w = ctx("ten_m1", "clinician");
        var inp = in("phq9", Map.of("q1", 1, "q2", 1, "q3", 1, "q4", 1, "q5", 1, "q6", 1, "q7", 1, "q8", 1, "q9", 0));
        Assessment a = svc.record(w, inp, "k-1");
        assertThat(a.status()).isEqualTo(Status.RECORDED);
        assertThat(a.ruleEdition()).isNotBlank();
        assertThat(svc.record(w, inp, "k-1").id()).isEqualTo(a.id());                                                       // idempotent replay
        assertThat(fail(() -> svc.record(w, in("phq9", Map.of("q1", 2, "q2", 1, "q3", 1, "q4", 1, "q5", 1, "q6", 1, "q7", 1, "q8", 1, "q9", 0)), "k-1"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> svc.record(w, inp, null))).isEqualTo(Kind.INVALID);                                           // Idempotency-Key required
        assertThat(fail(() -> svc.record(w, in("no_such_instrument", Map.of()), "k-2"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.record(ctx("ten_m1", "patient"), inp, "k-3"))).isEqualTo(Kind.FORBIDDEN);               // role before body
        assertThat(fail(() -> svc.record(ctx("ten_m1", "patient"), null, "k-3"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.record(w, new BehaviouralHealthService.AssessmentInput("f-other", "p1", "phq9", Map.of("q1", 1, "q2", 1, "q3", 1, "q4", 1, "q5", 1, "q6", 1, "q7", 1, "q8", 1, "q9", 0)), "k-4"))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(svc.standards(w)).isNotEmpty();
        assertThat(fail(() -> svc.record(w, new BehaviouralHealthService.AssessmentInput("f1", null, inp.instrument(), inp.inputs()), "k-5"))).isEqualTo(Kind.INVALID);       // patient is mandatory
        assertThat(fail(() -> svc.record(w, new BehaviouralHealthService.AssessmentInput("f1", "p-missing", inp.instrument(), inp.inputs()), "k-6"))).isEqualTo(Kind.NOT_FOUND);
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
