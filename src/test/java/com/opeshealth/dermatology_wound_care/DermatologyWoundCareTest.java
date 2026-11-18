package com.opeshealth.dermatology_wound_care;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.dermatology_wound_care.application.DermatologyWoundCareService;
import com.opeshealth.dermatology_wound_care.domain.DermatologyWoundCare;
import com.opeshealth.dermatology_wound_care.domain.DermatologyWoundCare.*;
import com.opeshealth.dermatology_wound_care.domain.DermatologyWoundCareInstruments;
import com.opeshealth.dermatology_wound_care.infrastructure.JdbcDermatologyWoundCareRepository;
import com.opeshealth.dermatology_wound_care.infrastructure.OutboxDermatologyWoundCareEvents;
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

/** Module 35 (Dermatology and wound care) on real PostgreSQL as the NOBYPASSRLS role: published-rule vectors, roles, idempotency, If-Match, facility scope and RLS. */
class DermatologyWoundCareTest {
    private static EmbeddedPostgres pg;
    private static DermatologyWoundCareService svc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(DermatologyWoundCareTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE m_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_m1','M1'),('ten_m2','M2')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("m_login", "postgres"), "m_login", "x");
        JdbcTemplate app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new DermatologyWoundCareService(tx, new JdbcDermatologyWoundCareRepository(app), (c, id) -> "p1".equals(id) ? java.util.Optional.of(new com.opeshealth.patient_access.application.PatientSummary(id, "f1", "N1", "Test Patient", 30, "female", null, "en")) : java.util.Optional.empty(), new OutboxDermatologyWoundCareEvents(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role) { return new TenantContext(tenant, Set.of("f1"), "u-" + role + "-" + tenant, Set.of(role), false); }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    private static DermatologyWoundCareService.AssessmentInput in(String key, Map<String, Object> inputs) { return new DermatologyWoundCareService.AssessmentInput("f1", "p1", key, inputs); }


    @Test
    void bradenVectors() {
        assertThat(e("braden_scale", Map.of("sensory_perception", 1, "moisture", 1, "activity", 1, "mobility", 1, "nutrition", 1, "friction_shear", 1)).score().intValue()).isEqualTo(6);
        assertThat(e("braden_scale", Map.of("sensory_perception", 1, "moisture", 1, "activity", 1, "mobility", 1, "nutrition", 1, "friction_shear", 1)).band()).isEqualTo("very_high_risk");
        var top = e("braden_scale", Map.of("sensory_perception", 4, "moisture", 4, "activity", 4, "mobility", 4, "nutrition", 4, "friction_shear", 3));
        assertThat(top.score().intValue()).isEqualTo(23);
        assertThat(top.band()).isEqualTo("no_risk");
        assertThat(top.flags()).isEmpty();
        var mild = e("braden_scale", Map.of("sensory_perception", 3, "moisture", 3, "activity", 3, "mobility", 3, "nutrition", 3, "friction_shear", 2));   // 17
        assertThat(mild.band()).isEqualTo("mild_risk");
        assertThat(e("braden_scale", Map.of("sensory_perception", 2, "moisture", 2, "activity", 2, "mobility", 2, "nutrition", 2, "friction_shear", 2)).band()).isEqualTo("high_risk");   // 12
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> e("braden_scale", Map.of("sensory_perception", 1, "moisture", 1, "activity", 1, "mobility", 1, "nutrition", 1, "friction_shear", 4)));
    }

    private static Evaluation e(String code, Map<String, Object> in) { return DermatologyWoundCareInstruments.ALL.get(code).evaluate(in); }


    @Test
    void everyRuleCitesItsStandardAndRejectsBadInput() {
        assertThat(DermatologyWoundCareInstruments.ALL).isNotEmpty();
        for (var i : DermatologyWoundCareInstruments.ALL.values()) {
            assertThat(i.rule().standard()).isNotBlank();
            assertThat(i.rule().edition()).isNotBlank();
            assertThat(i.rule().citation()).isNotBlank();
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> i.evaluate(Map.of("not_an_input", 1)));
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> i.evaluate(Map.of()));
        }
        assertThat(DermatologyWoundCare.VERIFICATION_BANNER).startsWith("verification required");
    }

    @Test
    void recordIsIdempotentRolesFacilityReviewAndRls() {
        var w = ctx("ten_m1", "clinician");
        var inp = in("braden_scale", Map.of("sensory_perception", 1, "moisture", 2, "activity", 1, "mobility", 2, "nutrition", 1, "friction_shear", 1));
        Assessment a = svc.record(w, inp, "k-1");
        assertThat(a.status()).isEqualTo(Status.RECORDED);
        assertThat(a.ruleEdition()).isNotBlank();
        assertThat(svc.record(w, inp, "k-1").id()).isEqualTo(a.id());                                                       // idempotent replay
        assertThat(fail(() -> svc.record(w, in("braden_scale", Map.of("sensory_perception", 4, "moisture", 2, "activity", 1, "mobility", 2, "nutrition", 1, "friction_shear", 1)), "k-1"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> svc.record(w, inp, null))).isEqualTo(Kind.INVALID);                                           // Idempotency-Key required
        assertThat(fail(() -> svc.record(w, in("no_such_instrument", Map.of()), "k-2"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.record(ctx("ten_m1", "patient"), inp, "k-3"))).isEqualTo(Kind.FORBIDDEN);               // role before body
        assertThat(fail(() -> svc.record(ctx("ten_m1", "patient"), null, "k-3"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.record(w, new DermatologyWoundCareService.AssessmentInput("f-other", "p1", "braden_scale", Map.of("sensory_perception", 1, "moisture", 2, "activity", 1, "mobility", 2, "nutrition", 1, "friction_shear", 1)), "k-4"))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(svc.standards(w)).isNotEmpty();
        assertThat(fail(() -> svc.record(w, new DermatologyWoundCareService.AssessmentInput("f1", null, inp.instrument(), inp.inputs()), "k-5"))).isEqualTo(Kind.INVALID);       // patient is mandatory
        assertThat(fail(() -> svc.record(w, new DermatologyWoundCareService.AssessmentInput("f1", "p-missing", inp.instrument(), inp.inputs()), "k-6"))).isEqualTo(Kind.NOT_FOUND);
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
