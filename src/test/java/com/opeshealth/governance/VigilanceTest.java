package com.opeshealth.governance;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.governance.application.vigilance.VigilanceService;
import com.opeshealth.governance.domain.vigilance.Vigilance.*;
import com.opeshealth.governance.infrastructure.JdbcVigilanceRepository;
import com.opeshealth.governance.infrastructure.OutboxGovernanceEvents;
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

/** Module 99 on real PostgreSQL as the NOBYPASSRLS role: typed validation, the state flow with per-step roles, idempotency, If-Match, facility scope and RLS. */
class VigilanceTest {
    private static EmbeddedPostgres pg;
    private static VigilanceService svc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(VigilanceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE p_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_p1','P1'),('ten_p2','P2')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("p_login", "postgres"), "p_login", "x");
        JdbcTemplate app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new VigilanceService(tx, new JdbcVigilanceRepository(app), (c, id) -> java.util.Optional.of(new com.opeshealth.patient_access.application.PatientSummary(id, "f1", "c", "n", 30, "f", "p", "en")), new OutboxGovernanceEvents(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role, String actor) { return new TenantContext(tenant, Set.of("f1"), actor, Set.of(role), false); }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    @Test
    void flowRolesIdempotencyAndTypedValidation() {
        var desk = ctx("ten_p1", "admin", "d1");
        Rec r = svc.create(desk, "f1", "pat-1", Map.of("suspectProduct", "synthetic", "reactionDescription", "synthetic", "onsetDate", "2026-01-15", "serious", "true", "seriousnessCriterion", "death"), "k-1");
        assertThat(r.status()).isEqualTo(Status.REPORTED);
        assertThat(svc.create(desk, "f1", "pat-1", Map.of("suspectProduct", "synthetic", "reactionDescription", "synthetic", "onsetDate", "2026-01-15", "serious", "true", "seriousnessCriterion", "death"), "k-1").id()).isEqualTo(r.id());
        assertThat(fail(() -> svc.create(desk, "f1", "pat-1", Map.of("suspectProduct", "different", "reactionDescription", "synthetic", "onsetDate", "2026-01-15", "serious", "true", "seriousnessCriterion", "death"), "k-1"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> svc.create(ctx("ten_p1", "patient", "x"), "f1", "pat-1", Map.of("suspectProduct", "synthetic", "reactionDescription", "synthetic", "onsetDate", "2026-01-15", "serious", "true", "seriousnessCriterion", "death"), "k-2"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.create(ctx("ten_p1", "admin", "d1"), "f1", "pat-1", Map.of("reactionDescription", "synthetic", "onsetDate", "2026-01-15", "serious", "true", "seriousnessCriterion", "death"), "k-bad"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.create(ctx("ten_p1", "admin", "d1"), "f2", "pat-1", Map.of("suspectProduct", "synthetic", "reactionDescription", "synthetic", "onsetDate", "2026-01-15", "serious", "true", "seriousnessCriterion", "death"), "k-fac"))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        Rec fresh = svc.create(ctx("ten_p1", "admin", "d1"), "f1", "pat-1", Map.of("suspectProduct", "synthetic", "reactionDescription", "synthetic", "onsetDate", "2026-01-15", "serious", "true", "seriousnessCriterion", "death"), "k-fresh");
        assertThat(fail(() -> svc.regulatorSubmission(ctx("ten_p1", "admin", "u"), fresh.id(), fresh.version(), Map.of("regulatorRef", "synthetic", "submittedOn", "2026-01-15")))).isEqualTo(Kind.STATE_CONFLICT);   // out of order
        assertThat(fail(() -> svc.causalityAssessment(ctx("ten_p1", "patient", "x"), r.id(), r.version(), Map.of("causality", "certain", "rationale", "synthetic")))).isEqualTo(Kind.FORBIDDEN);
        Rec s0 = svc.causalityAssessment(ctx("ten_p1", "admin", "u-0"), r.id(), r.version(), Map.of("causality", "certain", "rationale", "synthetic"));
        assertThat(s0.status()).isEqualTo(Status.ASSESSED);
        assertThat(s0.v()).containsKey("causalityAssessmentBy");
        assertThat(fail(() -> svc.causalityAssessment(ctx("ten_p1", "admin", "u-0"), r.id(), r.version(), Map.of("causality", "certain", "rationale", "synthetic")))).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(fail(() -> svc.regulatorSubmission(ctx("ten_p1", "patient", "x"), s0.id(), s0.version(), Map.of("regulatorRef", "synthetic", "submittedOn", "2026-01-15")))).isEqualTo(Kind.FORBIDDEN);
        Rec s1 = svc.regulatorSubmission(ctx("ten_p1", "admin", "u-1"), s0.id(), s0.version(), Map.of("regulatorRef", "synthetic", "submittedOn", "2026-01-15"));
        assertThat(s1.status()).isEqualTo(Status.SUBMITTED);
        assertThat(s1.v()).containsKey("regulatorSubmissionBy");
        assertThat(fail(() -> svc.regulatorSubmission(ctx("ten_p1", "admin", "u-1"), s0.id(), s0.version(), Map.of("regulatorRef", "synthetic", "submittedOn", "2026-01-15")))).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(fail(() -> svc.closure(ctx("ten_p1", "patient", "x"), s1.id(), s1.version(), Map.of("outcome", "synthetic")))).isEqualTo(Kind.FORBIDDEN);
        Rec s2 = svc.closure(ctx("ten_p1", "admin", "u-2"), s1.id(), s1.version(), Map.of("outcome", "synthetic"));
        assertThat(s2.status()).isEqualTo(Status.CLOSED);
        assertThat(s2.v()).containsKey("closureBy");
        assertThat(fail(() -> svc.closure(ctx("ten_p1", "admin", "u-2"), s1.id(), s1.version(), Map.of("outcome", "synthetic")))).isEqualTo(Kind.VERSION_CONFLICT);
    }

    @Test
    void rowLevelSecurityIsolatesTenants() {
        Rec r = svc.create(ctx("ten_p1", "admin", "d1"), "f1", "pat-1", Map.of("suspectProduct", "synthetic", "reactionDescription", "synthetic", "onsetDate", "2026-01-15", "serious", "true", "seriousnessCriterion", "death"), "k-rls");
        var other = ctx("ten_p2", "admin", "o1");
        assertThat(fail(() -> svc.get(other, r.id()))).isEqualTo(Kind.NOT_FOUND);
        assertThat(svc.list(other, null, null, 50).items()).isEmpty();
    }
}
