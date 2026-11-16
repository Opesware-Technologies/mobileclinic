package com.opeshealth.forensic_medico_legal;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.forensic_medico_legal.application.ForensicMedicoLegalService;
import com.opeshealth.forensic_medico_legal.domain.ForensicMedicoLegal;
import com.opeshealth.forensic_medico_legal.domain.ForensicMedicoLegal.*;
import com.opeshealth.forensic_medico_legal.domain.ForensicMedicoLegalInstruments;
import com.opeshealth.forensic_medico_legal.infrastructure.JdbcForensicMedicoLegalRepository;
import com.opeshealth.forensic_medico_legal.infrastructure.OutboxForensicMedicoLegalEvents;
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

/** Module 41 (Forensic and medico-legal medicine) on real PostgreSQL as the NOBYPASSRLS role: published-rule vectors, roles, idempotency, If-Match, facility scope and RLS. */
class ForensicMedicoLegalTest {
    private static EmbeddedPostgres pg;
    private static ForensicMedicoLegalService svc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ForensicMedicoLegalTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE m_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_m1','M1'),('ten_m2','M2')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("m_login", "postgres"), "m_login", "x");
        JdbcTemplate app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new ForensicMedicoLegalService(tx, new JdbcForensicMedicoLegalRepository(app), (c, id) -> "p1".equals(id) ? java.util.Optional.of(new com.opeshealth.patient_access.application.PatientSummary(id, "f1", "N1", "Test Patient", 30, "female", null, "en")) : java.util.Optional.empty(), new OutboxForensicMedicoLegalEvents(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role) { return new TenantContext(tenant, Set.of("f1"), "u-" + role + "-" + tenant, Set.of(role), false); }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    private static ForensicMedicoLegalService.AssessmentInput in(String key, Map<String, Object> inputs) { return new ForensicMedicoLegalService.AssessmentInput("f1", "p1", key, inputs); }


    @Test
    void gcsAndIssVectors() {
        assertThat(e("glasgow_coma_scale", Map.of("eye", 4, "verbal", 5, "motor", 6)).score().intValue()).isEqualTo(15);
        assertThat(e("glasgow_coma_scale", Map.of("eye", 4, "verbal", 5, "motor", 6)).band()).isEqualTo("mild");
        assertThat(e("glasgow_coma_scale", Map.of("eye", 3, "verbal", 3, "motor", 3)).band()).isEqualTo("moderate");     // 9
        var sev = e("glasgow_coma_scale", Map.of("eye", 1, "verbal", 2, "motor", 5));                                      // 8
        assertThat(sev.band()).isEqualTo("severe");
        assertThat(sev.flags()).isNotEmpty();
        // Baker 1974 worked example: head 4, chest 3, extremities 2 -> 16 + 9 + 4 = 29
        var iss = e("injury_severity_score", Map.of("head_neck", 4, "face", 0, "chest", 3, "abdomen", 0, "extremities", 2, "external", 0));
        assertThat(iss.score().intValue()).isEqualTo(29);
        assertThat(iss.band()).isEqualTo("major_trauma");
        assertThat(e("injury_severity_score", Map.of("head_neck", 6, "face", 0, "chest", 0, "abdomen", 0, "extremities", 0, "external", 0)).score().intValue()).isEqualTo(75);
        assertThat(e("injury_severity_score", Map.of("head_neck", 2, "face", 1, "chest", 2, "abdomen", 0, "extremities", 1, "external", 0)).band()).isEqualTo("not_major_trauma");   // 4+4+1 = 9
    }

    private static Evaluation e(String code, Map<String, Object> in) { return ForensicMedicoLegalInstruments.ALL.get(code).evaluate(in); }


    @Test
    void everyRuleCitesItsStandardAndRejectsBadInput() {
        assertThat(ForensicMedicoLegalInstruments.ALL).isNotEmpty();
        for (var i : ForensicMedicoLegalInstruments.ALL.values()) {
            assertThat(i.rule().standard()).isNotBlank();
            assertThat(i.rule().edition()).isNotBlank();
            assertThat(i.rule().citation()).isNotBlank();
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> i.evaluate(Map.of("not_an_input", 1)));
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> i.evaluate(Map.of()));
        }
        assertThat(ForensicMedicoLegal.VERIFICATION_BANNER).startsWith("verification required");
    }

    @Test
    void recordIsIdempotentRolesFacilityReviewAndRls() {
        var w = ctx("ten_m1", "clinician");
        var inp = in("glasgow_coma_scale", Map.of("eye", 2, "verbal", 2, "motor", 3));
        Assessment a = svc.record(w, inp, "k-1");
        assertThat(a.status()).isEqualTo(Status.RECORDED);
        assertThat(a.ruleEdition()).isNotBlank();
        assertThat(svc.record(w, inp, "k-1").id()).isEqualTo(a.id());                                                       // idempotent replay
        assertThat(fail(() -> svc.record(w, in("glasgow_coma_scale", Map.of("eye", 4, "verbal", 5, "motor", 6)), "k-1"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> svc.record(w, inp, null))).isEqualTo(Kind.INVALID);                                           // Idempotency-Key required
        assertThat(fail(() -> svc.record(w, in("no_such_instrument", Map.of()), "k-2"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.record(ctx("ten_m1", "patient"), inp, "k-3"))).isEqualTo(Kind.FORBIDDEN);               // role before body
        assertThat(fail(() -> svc.record(ctx("ten_m1", "patient"), null, "k-3"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.record(w, new ForensicMedicoLegalService.AssessmentInput("f-other", "p1", "glasgow_coma_scale", Map.of("eye", 2, "verbal", 2, "motor", 3)), "k-4"))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(svc.standards(w)).isNotEmpty();
        assertThat(fail(() -> svc.record(w, new ForensicMedicoLegalService.AssessmentInput("f1", null, inp.instrument(), inp.inputs()), "k-5"))).isEqualTo(Kind.INVALID);       // patient is mandatory
        assertThat(fail(() -> svc.record(w, new ForensicMedicoLegalService.AssessmentInput("f1", "p-missing", inp.instrument(), inp.inputs()), "k-6"))).isEqualTo(Kind.NOT_FOUND);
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
