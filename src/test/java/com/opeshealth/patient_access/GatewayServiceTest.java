package com.opeshealth.patient_access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.patient_access.application.GatewayService;
import com.opeshealth.patient_access.application.IdempotencyStore;
import com.opeshealth.patient_access.application.PatientAccessException;
import com.opeshealth.patient_access.application.PatientAccessException.Kind;
import com.opeshealth.patient_access.infrastructure.JdbcGatewayRepository;
import com.opeshealth.patient_access.infrastructure.JdbcIdempotencyStore;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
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

/** D1590: RLS isolation, idempotency, If-Match, role before body, https-only/no secrets, insert-only runs, audit rows really recorded. */
class GatewayServiceTest {
    static EmbeddedPostgres pg;
    static JdbcTemplate app, owner;
    static GatewayService svc;
    static final List<String> audits = new ArrayList<>();

    @BeforeAll
    static void up() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(GatewayServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement st = c.createStatement()) {
            st.execute("CREATE ROLE gw_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            st.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_a','A'),('ten_b','B')");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        var ds = new DriverManagerDataSource(pg.getJdbcUrl("gw_login", "postgres"), "gw_login", "x");
        app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        AuditRecorder rec = (ctx, fac, action, id, details) -> audits.add(action + "|" + fac + "|" + id);
        svc = new GatewayService(tx, new JdbcGatewayRepository(app), new JdbcIdempotencyStore(app), Clock.systemUTC()).withAudit(rec);
    }

    @AfterAll
    static void down() throws Exception { pg.close(); }

    static TenantContext ctx(String t, String role) { return new TenantContext(t, Set.of("*"), "u1", Set.of(role), true); }

    static Kind kind(Runnable r) {
        try { r.run(); } catch (PatientAccessException e) { return e.kind(); }
        return null;
    }

    @Test
    void roleIsCheckedBeforeAnythingElse() {
        assertThat(kind(() -> svc.create(ctx("ten_a", "clinician"), null, null, null, null, false, null))).isEqualTo(Kind.FORBIDDEN);
        assertThat(kind(() -> svc.list(ctx("ten_a", "clinician")))).isEqualTo(Kind.FORBIDDEN);
        assertThat(kind(() -> svc.search(ctx("ten_a", "clinician"), null, null))).isEqualTo(Kind.FORBIDDEN);
    }

    @Test
    void httpsOnlyAndNoSecrets() {
        var a = ctx("ten_a", "admin");
        assertThat(kind(() -> svc.create(a, "n1", "mpi", "http://x.example/a", null, false, "k-http"))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> svc.create(a, "n1", "mpi", "https://user:pw@x.example/a", null, false, "k-cred"))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> svc.create(a, "n1", "mpi", "https://x.example/a?token=abc", null, false, "k-tok"))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> svc.create(a, "n1", "mpi", "https://x.example/a", "has spaces and = secret", false, "k-ref"))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> svc.create(a, "n1", "mpi", "https://x.example/a", null, false, null))).isEqualTo(Kind.INVALID);
    }

    @Test
    void idempotencyIfMatchAuditAndTenantIsolation() {
        var a = ctx("ten_a", "admin");
        var n = svc.create(a, "node-iso", "fhir", "https://fhir.example/base", "vault/fhir-a", false, "k1");
        assertThat(svc.create(a, "node-iso", "fhir", "https://fhir.example/base", "vault/fhir-a", false, "k1").id()).isEqualTo(n.id());
        assertThat(kind(() -> svc.create(a, "other", "fhir", "https://fhir.example/base", null, false, "k1"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(audits).anyMatch(s -> s.startsWith("UPDATE_SYSTEM_CONFIG|null|" + n.id()));
        // If-Match
        assertThat(kind(() -> svc.update(a, n.id(), "node-iso", "fhir", "https://fhir.example/v2", null, true, 99L))).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(kind(() -> svc.update(a, n.id(), "node-iso", "fhir", "https://fhir.example/v2", null, true, null))).isEqualTo(Kind.INVALID);
        var u = svc.update(a, n.id(), "node-iso", "fhir", "https://fhir.example/v2", null, true, n.version());
        assertThat(u.version()).isEqualTo(n.version() + 1);
        // tenant isolation (RLS): tenant B sees nothing and cannot touch A's node
        var b = ctx("ten_b", "admin");
        assertThat(svc.list(b)).isEmpty();
        assertThat(kind(() -> svc.update(b, n.id(), "x", "fhir", "https://x.example", null, false, u.version()))).isEqualTo(Kind.NOT_FOUND);
        assertThat(kind(() -> svc.recordRun(b, n.id(), "passed", null, "kb"))).isEqualTo(Kind.NOT_FOUND);
    }

    @Test
    void testRunsAreInsertOnly() {
        var a = ctx("ten_a", "admin");
        var n = svc.create(a, "node-runs", "mpi", "https://mpi.example/", null, false, "k-runs");
        var r = svc.recordRun(a, n.id(), "passed", "ok", "kr1");
        assertThat(svc.recordRun(a, n.id(), "passed", "ok", "kr1").id()).isEqualTo(r.id());
        assertThat(kind(() -> svc.recordRun(a, n.id(), "bogus", null, "kr2"))).isEqualTo(Kind.INVALID);
        assertThat(svc.runs(a, n.id())).hasSize(1);
        assertThatThrownBy(() -> app.update("update patient_access.interop_test_run set outcome='failed'")).hasStackTraceContaining("permission denied");
        assertThatThrownBy(() -> app.update("delete from patient_access.interop_test_run")).hasStackTraceContaining("permission denied");
        // a node with runs cannot be deleted (disable instead)
        assertThat(kind(() -> svc.delete(a, n.id(), n.version()))).isEqualTo(Kind.VERSION_CONFLICT);
    }

    @Test
    void mpiUsesDuplicateRuleAndIsTenantScoped() {
        assertThat(kind(() -> svc.search(ctx("ten_a", "admin"), "", " "))).isEqualTo(Kind.INVALID);
        assertThat(svc.importCheck(ctx("ten_a", "admin"), "NO-SUCH", null).status()).isEqualTo("new");
        assertThat(svc.importCheck(ctx("ten_b", "admin"), "NO-SUCH", null).matches()).isEmpty();
    }

    @Test
    void mpiFacilityScopeIsAppliedBeforeTheLimit() {
        owner.update("insert into patient_access.patient (tenant_id, id, facility_id, clinic_number, full_name, age_years, gender, phone, village, registered_at) "
                + "select 'ten_a', 'a-' || lpad(g::text, 3, '0'), 'f-other', 'OTH-' || g, 'Synthetic Other ' || g, 30, 'other', '+237600000999', 'v', now() from generate_series(1, 60) g");
        owner.update("insert into patient_access.patient (tenant_id, id, facility_id, clinic_number, full_name, age_years, gender, phone, village, registered_at) "
                + "values ('ten_a', 'z-mine', 'f-mine', 'MINE-1', 'Synthetic Mine', 30, 'other', '+237600000999', 'v', now())");
        var scoped = new TenantContext("ten_a", Set.of("f-mine"), "u1", Set.of("admin"), false);
        assertThat(svc.search(scoped, null, "+237600000999")).extracting(m -> m.patientId()).containsExactly("z-mine");
        assertThat(svc.importCheck(scoped, null, "+237600000999").status()).isEqualTo("duplicate");
    }
}
