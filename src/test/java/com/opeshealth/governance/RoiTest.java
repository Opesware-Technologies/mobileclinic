package com.opeshealth.governance;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.governance.application.roi.RoiService;
import com.opeshealth.governance.domain.roi.Roi.*;
import com.opeshealth.governance.infrastructure.JdbcRoiRepository;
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

/** Module 78 on real PostgreSQL as the NOBYPASSRLS role: workflow, redactions, disclosure accounting, roles, idempotency, facility scope, RLS. */
class RoiTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RoiService svc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(RoiTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE p_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_p1','P1'),('ten_p2','P2')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("p_login", "postgres"), "p_login", "x");
        app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new RoiService(tx, new JdbcRoiRepository(app), (c, id) -> java.util.Optional.of(new com.opeshealth.patient_access.application.PatientSummary(id, "f1", "c", "n", 30, "f", "p", "en")), new OutboxGovernanceEvents(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    private static TenantContext ctx(String tenant, String role, String actor) { return new TenantContext(tenant, Set.of("f1"), actor, Set.of(role), false); }


    @Test
    void workflowRedactionAndDisclosureAccounting() {
        var admin = ctx("ten_p1", "admin", "adm");
        var desk = ctx("ten_p1", "cashier", "desk");
        var in = new RoiService.CreateInput("f1", "pat-1", "A. Synthetic", RequesterKind.INSURER, "claim");
        Request r = svc.create(desk, in, "k-roi");
        assertThat(svc.create(desk, in, "k-roi").id()).isEqualTo(r.id());
        assertThat(fail(() -> svc.create(desk, new RoiService.CreateInput("f1", "pat-1", "B", RequesterKind.COURT, "x"), "k-roi"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> svc.create(desk, new RoiService.CreateInput("f2", "pat-1", "B", RequesterKind.COURT, "x"), "k-fac"))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(fail(() -> svc.get(desk, r.id()))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.approve(admin, r.id(), r.version()))).isEqualTo(Kind.STATE_CONFLICT);   // authority not checked yet
        Request c = svc.checkAuthority(admin, r.id(), r.version(), "ID seen, signed authorization on file");
        svc.addRedaction(admin, r.id(), "note:psychotherapy", "not covered by the authorization");
        assertThat(svc.redactions(admin, r.id())).hasSize(1);
        Request a = svc.approve(admin, r.id(), c.version());
        assertThat(fail(() -> svc.release(admin, r.id(), c.version(), new RoiService.ReleaseInput("Insurer", null, "discharge summary")))).isEqualTo(Kind.VERSION_CONFLICT);
        Disclosure d = svc.release(admin, r.id(), a.version(), new RoiService.ReleaseInput("Insurer", "1 Synthetic St", "discharge summary"));
        assertThat(d.purpose()).isEqualTo("claim");
        assertThat(svc.get(admin, r.id()).status()).isEqualTo(Status.RELEASED);
        assertThat(fail(() -> svc.addRedaction(admin, r.id(), "x", "y"))).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(svc.accounting(admin, "pat-1", Instant.now().minusSeconds(60), Instant.now().plusSeconds(60))).extracting(Disclosure::id).contains(d.id());
        assertThat(svc.accounting(admin, "pat-1", Instant.now().plusSeconds(60), null)).isEmpty();
        Request r2 = svc.create(desk, in, "k-roi2");
        assertThat(fail(() -> svc.deny(admin, r2.id(), r2.version(), null))).isEqualTo(Kind.INVALID);
        assertThat(svc.deny(admin, r2.id(), r2.version(), "no valid authorization").status()).isEqualTo(Status.DENIED);
    }

    @Test
    void rowLevelSecurityIsolatesTenants() {
        Request r = svc.create(ctx("ten_p1", "admin", "adm"), new RoiService.CreateInput("f1", "pat-9", "A", RequesterKind.PATIENT, "own copy"), "k-rls");
        var other = ctx("ten_p2", "admin", "adm2");
        assertThat(fail(() -> svc.get(other, r.id()))).isEqualTo(Kind.NOT_FOUND);
        assertThat(svc.list(other, null, null, 50).items()).isEmpty();
        assertThat(svc.accounting(other, "pat-9", null, null)).isEmpty();
    }
}
