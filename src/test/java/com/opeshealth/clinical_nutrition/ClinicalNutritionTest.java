package com.opeshealth.clinical_nutrition;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.clinical_nutrition.application.ClinicalNutritionService;
import com.opeshealth.clinical_nutrition.domain.ClinicalNutrition;
import com.opeshealth.clinical_nutrition.domain.ClinicalNutrition.*;
import com.opeshealth.clinical_nutrition.domain.ClinicalNutritionInstruments;
import com.opeshealth.clinical_nutrition.infrastructure.JdbcClinicalNutritionRepository;
import com.opeshealth.clinical_nutrition.infrastructure.OutboxClinicalNutritionEvents;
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

/** Module 34 (Clinical nutrition and dietetics) on real PostgreSQL as the NOBYPASSRLS role: published-rule vectors, roles, idempotency, If-Match, facility scope and RLS. */
class ClinicalNutritionTest {
    private static EmbeddedPostgres pg;
    private static ClinicalNutritionService svc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ClinicalNutritionTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE m_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_m1','M1'),('ten_m2','M2')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("m_login", "postgres"), "m_login", "x");
        JdbcTemplate app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new ClinicalNutritionService(tx, new JdbcClinicalNutritionRepository(app), (c, id) -> "p1".equals(id) ? java.util.Optional.of(new com.opeshealth.patient_access.application.PatientSummary(id, "f1", "N1", "Test Patient", 30, "female", null, "en")) : java.util.Optional.empty(), new OutboxClinicalNutritionEvents(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role) { return new TenantContext(tenant, Set.of("f1"), "u-" + role + "-" + tenant, Set.of(role), false); }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    private static ClinicalNutritionService.AssessmentInput in(String key, Map<String, Object> inputs) { return new ClinicalNutritionService.AssessmentInput("f1", "p1", key, inputs); }


    @Test
    void mustAndBmiVectors() {
        // 50 kg, 1.80 m -> BMI 15.4 (<18.5 = 2); loss 4 % = 0; acute disease = 2  -> 4 high risk
        var h = e("must", Map.of("weight_kg", 50, "height_cm", 180, "unplanned_weight_loss_pct", 4, "acutely_ill_no_intake_over_5_days", true));
        assertThat(h.score().intValue()).isEqualTo(4);
        assertThat(h.band()).isEqualTo("high_risk");
        // 70 kg, 1.75 m -> BMI 22.9 (0); loss 6 % = 1 -> medium
        var mid = e("must", Map.of("weight_kg", 70, "height_cm", 175, "unplanned_weight_loss_pct", 6, "acutely_ill_no_intake_over_5_days", false));
        assertThat(mid.score().intValue()).isEqualTo(1);
        assertThat(mid.band()).isEqualTo("medium_risk");
        assertThat(e("must", Map.of("weight_kg", 70, "height_cm", 175, "unplanned_weight_loss_pct", 11, "acutely_ill_no_intake_over_5_days", false)).score().intValue()).isEqualTo(2);
        assertThat(e("bmi_who", Map.of("weight_kg", 81, "height_cm", 180)).score().doubleValue()).isEqualTo(25.0);
        assertThat(e("bmi_who", Map.of("weight_kg", 81, "height_cm", 180)).band()).isEqualTo("pre_obese");
        assertThat(e("bmi_who", Map.of("weight_kg", 59, "height_cm", 180)).band()).isEqualTo("underweight");
    }

    private static Evaluation e(String code, Map<String, Object> in) { return ClinicalNutritionInstruments.ALL.get(code).evaluate(in); }


    @Test
    void everyRuleCitesItsStandardAndRejectsBadInput() {
        assertThat(ClinicalNutritionInstruments.ALL).isNotEmpty();
        for (var i : ClinicalNutritionInstruments.ALL.values()) {
            assertThat(i.rule().standard()).isNotBlank();
            assertThat(i.rule().edition()).isNotBlank();
            assertThat(i.rule().citation()).isNotBlank();
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> i.evaluate(Map.of("not_an_input", 1)));
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> i.evaluate(Map.of()));
        }
        assertThat(ClinicalNutrition.VERIFICATION_BANNER).startsWith("verification required");
    }

    @Test
    void recordIsIdempotentRolesFacilityReviewAndRls() {
        var w = ctx("ten_m1", "clinician");
        var inp = in("bmi_who", Map.of("weight_kg", 70, "height_cm", 175));
        Assessment a = svc.record(w, inp, "k-1");
        assertThat(a.status()).isEqualTo(Status.RECORDED);
        assertThat(a.ruleEdition()).isNotBlank();
        assertThat(svc.record(w, inp, "k-1").id()).isEqualTo(a.id());                                                       // idempotent replay
        assertThat(fail(() -> svc.record(w, in("bmi_who", Map.of("weight_kg", 71, "height_cm", 175)), "k-1"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> svc.record(w, inp, null))).isEqualTo(Kind.INVALID);                                           // Idempotency-Key required
        assertThat(fail(() -> svc.record(w, in("no_such_instrument", Map.of()), "k-2"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.record(ctx("ten_m1", "patient"), inp, "k-3"))).isEqualTo(Kind.FORBIDDEN);               // role before body
        assertThat(fail(() -> svc.record(ctx("ten_m1", "patient"), null, "k-3"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.record(w, new ClinicalNutritionService.AssessmentInput("f-other", "p1", "bmi_who", Map.of("weight_kg", 70, "height_cm", 175)), "k-4"))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(svc.standards(w)).isNotEmpty();
        assertThat(fail(() -> svc.record(w, new ClinicalNutritionService.AssessmentInput("f1", null, inp.instrument(), inp.inputs()), "k-5"))).isEqualTo(Kind.INVALID);       // patient is mandatory
        assertThat(fail(() -> svc.record(w, new ClinicalNutritionService.AssessmentInput("f1", "p-missing", inp.instrument(), inp.inputs()), "k-6"))).isEqualTo(Kind.NOT_FOUND);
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
