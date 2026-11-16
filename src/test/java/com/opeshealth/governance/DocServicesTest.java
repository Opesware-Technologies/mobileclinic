package com.opeshealth.governance;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.governance.application.docservices.DocServicesService;
import com.opeshealth.governance.domain.docservices.DocServices.*;
import com.opeshealth.governance.infrastructure.JdbcDocServicesRepository;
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
import java.util.Map;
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

/** Module 93 on real PostgreSQL as the NOBYPASSRLS role: rendering, digest, verification outcomes, roles, idempotency, facility scope, RLS. */
class DocServicesTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static DocServicesService svc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(DocServicesTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE p_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_p1','P1'),('ten_p2','P2')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("p_login", "postgres"), "p_login", "x");
        app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new DocServicesService(tx, new JdbcDocServicesRepository(app), new OutboxGovernanceEvents(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role, String actor) { return new TenantContext(tenant, Set.of("f1"), actor, Set.of(role), false); }


    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    private static DocServicesService.IssueInput in(String facility, String text) { return new DocServicesService.IssueInput(facility, "certificate", "tpl-1", text, Map.of("name", "A. Synthetic")); }

    @Test
    void renderDigestAndVerificationOutcomes() {
        var clin = ctx("ten_p1", "clinician", "c1");
        Issued d = svc.issue(clin, in("f1", "Issued to {{name}}."), "k-doc");
        assertThat(d.renderedText()).isEqualTo("Issued to A. Synthetic.");
        assertThat(d.contentSha256()).isEqualTo(com.opeshealth.governance.domain.docservices.DocServices.sha256("Issued to A. Synthetic."));
        assertThat(svc.issue(clin, in("f1", "Issued to {{name}}."), "k-doc").id()).isEqualTo(d.id());
        assertThat(fail(() -> svc.issue(clin, in("f1", "Other {{name}}."), "k-doc"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> svc.issue(clin, in("f1", "Missing {{absent}}."), "k-miss"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.issue(clin, in("f2", "x"), "k-fac"))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(fail(() -> svc.issue(ctx("ten_p1", "cashier", "k1"), in("f1", "x"), "k-role"))).isEqualTo(Kind.FORBIDDEN);
        var cashier = ctx("ten_p1", "cashier", "k1");
        assertThat(svc.verify(cashier, d.verificationCode().toLowerCase(), null).outcome()).isEqualTo(Outcome.VALID);
        assertThat(svc.verify(cashier, d.verificationCode(), d.contentSha256()).outcome()).isEqualTo(Outcome.VALID);
        assertThat(svc.verify(cashier, d.verificationCode(), "0".repeat(64)).outcome()).isEqualTo(Outcome.MISMATCH);
        assertThat(svc.verify(cashier, "NOSUCHCODE", null).outcome()).isEqualTo(Outcome.NOT_FOUND);
        assertThat(svc.verify(ctx("ten_p2", "admin", "adm2"), d.verificationCode(), null).outcome()).isEqualTo(Outcome.NOT_FOUND);   // other tenant (RLS)
        var admin = ctx("ten_p1", "admin", "adm");
        assertThat(fail(() -> svc.revoke(clin, d.id(), d.version(), "r"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.revoke(admin, d.id(), 99, "r"))).isEqualTo(Kind.VERSION_CONFLICT);
        svc.revoke(admin, d.id(), d.version(), "issued in error");
        assertThat(svc.verify(cashier, d.verificationCode(), null).outcome()).isEqualTo(Outcome.REVOKED);
        assertThat(fail(() -> svc.get(ctx("ten_p2", "admin", "adm2"), d.id()))).isEqualTo(Kind.NOT_FOUND);
        assertThat(svc.list(ctx("ten_p2", "admin", "adm2"), null, 50).items()).isEmpty();
    }
}
