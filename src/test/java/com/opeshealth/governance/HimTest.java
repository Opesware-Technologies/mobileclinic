package com.opeshealth.governance;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.governance.application.him.HimService;
import com.opeshealth.governance.domain.him.Him.*;
import com.opeshealth.governance.infrastructure.JdbcHimRepository;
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

/** Module 79 on real PostgreSQL as the NOBYPASSRLS role: configured retention, chart movements, destruction rules, roles, idempotency, facility scope, RLS. */
class HimTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static HimService svc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(HimTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE p_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_p1','P1'),('ten_p2','P2')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("p_login", "postgres"), "p_login", "x");
        app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new HimService(tx, new JdbcHimRepository(app), (c, id) -> java.util.Optional.of(new com.opeshealth.patient_access.application.PatientSummary(id, "f1", "c", "n", 30, "f", "p", "en")), new OutboxGovernanceEvents(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    private static TenantContext ctx(String tenant, String role, String actor) { return new TenantContext(tenant, Set.of("f1"), actor, Set.of(role), false); }


    @Test
    void retentionIsConfiguredNotAssumedAndDestructionWaitsForTheDueDate() {
        var admin = ctx("ten_p1", "admin", "adm");
        var nurse = ctx("ten_p1", "triage_nurse", "n1");
        var in = new HimService.RegisterInput("f1", "pat-1", "outpatient", LocalDate.now().minusYears(3), "Shelf A1");
        assertThat(fail(() -> svc.register(nurse, in, "k-none"))).isEqualTo(Kind.INVALID);                          // nothing configured: no period assumed
        assertThat(fail(() -> svc.putRule(nurse, "outpatient", null, new HimService.RuleInput("Outpatient", "Ambulatoire", 2, "local statute", true)))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.putRule(admin, "outpatient", null, new HimService.RuleInput("Outpatient", "Ambulatoire", null, "local statute", true)))).isEqualTo(Kind.INVALID);
        Rule rule = svc.putRule(admin, "outpatient", null, new HimService.RuleInput("Outpatient", "Ambulatoire", 2, "local statute", true));
        assertThat(fail(() -> svc.putRule(admin, "outpatient", 9L, new HimService.RuleInput("O", "O", 3, "x", true)))).isEqualTo(Kind.VERSION_CONFLICT);
        Chart c = svc.register(nurse, in, "k-chart");
        assertThat(c.retentionDue()).isEqualTo(in.closedOn().plusYears(2));
        assertThat(c.ruleVersion()).isEqualTo(rule.version());
        assertThat(svc.register(nurse, in, "k-chart").id()).isEqualTo(c.id());
        assertThat(fail(() -> svc.register(nurse, new HimService.RegisterInput("f2", "pat-1", "outpatient", in.closedOn(), "x"), "k-fac"))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        Chart out = svc.checkOut(nurse, c.id(), c.version(), "Dr Synthetic", "review");
        assertThat(fail(() -> svc.destroy(admin, c.id(), out.version(), new HimService.DestroyInput("DG", "CERT-1")))).isEqualTo(Kind.STATE_CONFLICT);   // not filed
        Chart back = svc.checkIn(nurse, c.id(), out.version(), "Shelf B2");
        assertThat(svc.movements(nurse, c.id())).hasSize(2);
        assertThat(svc.destructionDue(admin, null)).extracting(Chart::id).contains(c.id());
        assertThat(fail(() -> svc.destroy(admin, c.id(), back.version(), new HimService.DestroyInput("DG", null)))).isEqualTo(Kind.INVALID);
        assertThat(svc.destroy(admin, c.id(), back.version(), new HimService.DestroyInput("DG", "CERT-1")).status()).isEqualTo(Status.DESTROYED);
        // a chart still inside its period cannot be destroyed
        Chart young = svc.register(nurse, new HimService.RegisterInput("f1", "pat-1", "outpatient", LocalDate.now(), "Shelf C"), "k-young");
        assertThat(fail(() -> svc.destroy(admin, young.id(), young.version(), new HimService.DestroyInput("DG", "CERT-2")))).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(svc.destructionDue(admin, null)).extracting(Chart::id).doesNotContain(young.id());
    }

    @Test
    void rowLevelSecurityIsolatesTenants() {
        var other = ctx("ten_p2", "admin", "adm2");
        assertThat(svc.rules(other)).isEmpty();
        assertThat(svc.list(other, null, null, 50).items()).isEmpty();
        assertThat(fail(() -> svc.get(other, "nope"))).isEqualTo(Kind.NOT_FOUND);
    }
}
