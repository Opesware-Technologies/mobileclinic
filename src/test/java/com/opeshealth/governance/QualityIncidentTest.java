package com.opeshealth.governance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.governance.application.quality.QualityService;
import com.opeshealth.governance.domain.quality.Quality.*;
import com.opeshealth.governance.infrastructure.JdbcQualityRepository;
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
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Module 76 (D1421-D1429) on real PostgreSQL as the NOBYPASSRLS role: lifecycle, configured severity, anonymity, roles, idempotency, RLS. */
class QualityIncidentTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static QualityService svc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(QualityIncidentTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE q_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_q1','Q1'),('ten_q2','Q2')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("q_login", "postgres"), "q_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new QualityService(tx, new JdbcQualityRepository(app), (c, id) -> java.util.Optional.empty(), new OutboxGovernanceEvents(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role) { return new TenantContext(tenant, Set.of("f1"), "u-" + role + "-" + tenant, Set.of(role), false); }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    private static QualityService.ReportInput report(boolean anon) {
        return new QualityService.ReportInput("f1", Type.NEAR_MISS, anon, null, Instant.now().minusSeconds(60), "Ward A", "synthetic narrative");
    }

    @Test
    void lifecycleWithConfiguredSeverityRcaAndCapa() {
        var admin = ctx("ten_q1", "admin");
        assertThat(fail(() -> svc.triage(admin, "none", 1, "x"))).isEqualTo(Kind.NOT_FOUND);
        Incident i = svc.report(ctx("ten_q1", "clinician"), report(false), "k-life");
        assertThat(i.status()).isEqualTo(Status.REPORTED);
        // no scale configured: triage refused (nothing invented)
        assertThat(fail(() -> svc.triage(admin, i.id(), i.version(), "major"))).isEqualTo(Kind.INVALID);
        var lvl = svc.putLevel(admin, "major", null, new QualityService.LevelInput("Major", "Majeur", 2, true, true));
        assertThat(svc.putLevel(admin, "major", lvl.version(), new QualityService.LevelInput("Major", "Majeur", 2, true, true)).version()).isEqualTo(2);
        assertThat(fail(() -> svc.putLevel(admin, "major", 1L, new QualityService.LevelInput("M", "M", 2, true, true)))).isEqualTo(Kind.VERSION_CONFLICT);
        Incident t = svc.triage(admin, i.id(), i.version(), "major");
        assertThat(t.status()).isEqualTo(Status.TRIAGED);
        assertThat(t.severityVersion()).isEqualTo(2L);
        Incident inv = svc.startInvestigation(admin, i.id(), t.version());
        // RCA required by the configured level: close refused until it exists
        assertThat(fail(() -> svc.close(admin, i.id(), inv.version(), "done"))).isEqualTo(Kind.STATE_CONFLICT);
        svc.saveRca(admin, i.id(), new QualityService.RcaInput(null, "f", "c"));
        Capa c = svc.addCapa(admin, i.id(), new QualityService.CapaInput(CapaKind.CORRECTIVE, "fix", "owner1", LocalDate.now().plusDays(7)), "k-capa");
        assertThat(svc.addCapa(admin, i.id(), new QualityService.CapaInput(CapaKind.CORRECTIVE, "fix", "owner1", LocalDate.now().plusDays(7)), "k-capa").id()).isEqualTo(c.id());
        Incident acts = svc.get(admin, i.id());
        assertThat(acts.status()).isEqualTo(Status.ACTIONS);
        assertThat(fail(() -> svc.close(admin, i.id(), acts.version(), "done"))).isEqualTo(Kind.STATE_CONFLICT);   // action unfinished
        assertThat(fail(() -> svc.updateCapa(admin, c.id(), c.version(), new QualityService.CapaUpdate(CapaStatus.DONE, null)))).isEqualTo(Kind.INVALID);
        svc.updateCapa(admin, c.id(), c.version(), new QualityService.CapaUpdate(CapaStatus.DONE, "fixed"));
        Incident closed = svc.close(admin, i.id(), acts.version(), "closed");
        assertThat(closed.status()).isEqualTo(Status.CLOSED);
        assertThat(svc.shareLessons(admin, i.id(), closed.version(), "lesson").lessonsSharedAt()).isNotNull();
    }

    @Test
    void anonymousRolesAndRls() {
        Incident a = svc.report(ctx("ten_q1", "pharmacist"), report(true), "k-anon");
        assertThat(a.reportedBy()).isNull();
        assertThat(fail(() -> svc.get(ctx("ten_q1", "clinician"), a.id()))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.report(ctx("ten_q1", "patient"), report(false), "k-p"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.report(ctx("ten_q1", "clinician"), new QualityService.ReportInput("f1", Type.OTHER, false, null, Instant.now(), null, "different"), "k-anon"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> svc.get(ctx("ten_q2", "admin"), a.id()))).isEqualTo(Kind.NOT_FOUND);
        assertThat(svc.list(ctx("ten_q2", "admin"), null, null, null, 50).items()).isEmpty();
    }
}
