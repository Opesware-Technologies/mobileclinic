package com.opeshealth.governance;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.governance.application.policy.PolicyService;
import com.opeshealth.governance.domain.policy.Policy.*;
import com.opeshealth.governance.infrastructure.JdbcPolicyRepository;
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

/** Module 77 on real PostgreSQL as the NOBYPASSRLS role: publish sets the review date from the typed interval, receipts per version, roles, idempotency, RLS. */
class PolicyDocumentTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static PolicyService svc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(PolicyDocumentTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE p_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_p1','P1'),('ten_p2','P2')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("p_login", "postgres"), "p_login", "x");
        app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new PolicyService(tx, new JdbcPolicyRepository(app), new OutboxGovernanceEvents(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role, String actor) { return new TenantContext(tenant, Set.of("f1"), actor, Set.of(role), false); }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    @Test
    void reviewDateReceiptsPerVersionAndRoles() {
        var admin = ctx("ten_p1", "admin", "adm");
        var in = new PolicyService.CreateInput("Hand hygiene", "synthetic text", "owner1", 90);
        Document d = svc.create(admin, in, "k-pol");
        assertThat(svc.create(admin, in, "k-pol").id()).isEqualTo(d.id());
        assertThat(fail(() -> svc.create(admin, new PolicyService.CreateInput("x", "y", "o", 5), "k-pol"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> svc.create(admin, new PolicyService.CreateInput("x", "y", "o", null), "k2"))).isEqualTo(Kind.INVALID);   // no default interval
        assertThat(fail(() -> svc.create(ctx("ten_p1", "clinician", "c1"), in, "k3"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.acknowledge(ctx("ten_p1", "clinician", "c1"), d.id(), "a0"))).isEqualTo(Kind.STATE_CONFLICT);   // not published
        Document pub = svc.publishDocument(admin, d.id(), d.version());
        assertThat(pub.nextReviewDate()).isEqualTo(LocalDate.now(java.time.ZoneOffset.UTC).plusDays(90));
        assertThat(fail(() -> svc.publishDocument(admin, d.id(), d.version()))).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(svc.reviewDue(admin, LocalDate.now().plusDays(89))).isEmpty();
        assertThat(svc.reviewDue(admin, LocalDate.now().plusDays(91))).extracting(Document::id).contains(d.id());
        var clin = ctx("ten_p1", "clinician", "c1");
        svc.acknowledge(clin, d.id(), "a1");
        svc.acknowledge(clin, d.id(), "a2");   // repeat is harmless
        svc.acknowledge(ctx("ten_p1", "pharmacist", "ph1"), d.id(), "a3");
        assertThat(svc.acknowledgements(admin, d.id(), null).count()).isEqualTo(2);
        assertThat(fail(() -> svc.acknowledgements(clin, d.id(), null))).isEqualTo(Kind.FORBIDDEN);
        Document rev = svc.revise(admin, d.id(), pub.version(), new PolicyService.ReviseInput("Hand hygiene", "v2", "owner1", 30));
        assertThat(rev.docVersion()).isEqualTo(2);
        assertThat(rev.status()).isEqualTo(Status.DRAFT);
        Document pub2 = svc.publishDocument(admin, d.id(), rev.version());
        svc.acknowledge(clin, d.id(), "a4");
        assertThat(svc.acknowledgements(admin, d.id(), null).count()).isEqualTo(1);       // fresh receipts for version 2
        assertThat(svc.acknowledgements(admin, d.id(), 1).count()).isEqualTo(2);          // version 1 kept
        assertThat(svc.retire(admin, d.id(), pub2.version()).status()).isEqualTo(Status.RETIRED);
        assertThat(svc.reviewDue(admin, LocalDate.now().plusDays(3000))).extracting(Document::id).doesNotContain(d.id());
    }

    @Test
    void rowLevelSecurityIsolatesTenants() {
        Document d = svc.create(ctx("ten_p1", "admin", "adm"), new PolicyService.CreateInput("Iso", "t", "o", 10), "k-iso");
        var other = ctx("ten_p2", "admin", "adm2");
        assertThat(fail(() -> svc.get(other, d.id()))).isEqualTo(Kind.NOT_FOUND);
        assertThat(svc.list(other, null, null, 50).items()).isEmpty();
        assertThat(fail(() -> svc.publishDocument(other, d.id(), 1))).isEqualTo(Kind.NOT_FOUND);
    }
}
