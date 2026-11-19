package com.opeshealth.revenue_cycle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.revenue_cycle.application.ClaimService;
import com.opeshealth.revenue_cycle.application.ClaimService.*;
import com.opeshealth.revenue_cycle.application.MockPayerConnector;
import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Claims register (module 52): FHIR R4 Claim/ClaimResponse fields, frozen after submission, mock payer only. Synthetic data. */
class ClaimsRegisterTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static ClaimService svc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ClaimsRegisterTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE cl_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_l' || g, 'L' || g FROM generate_series(1, 6) g");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("cl_login", "postgres"), "cl_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new ClaimService(tx, app, new MockPayerConnector(), (ctx, id) -> Optional.of(new PatientSummary(id, "f1", "N1", "Test Patient", 30, "female", null, "en")),
                new JdbcIdempotencyKeys(app), tools.jackson.databind.json.JsonMapper.builder().build(), Clock.systemUTC());
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String t, String role) { return new TenantContext(t, Set.of("*"), "u-" + role, Set.of(role), false); }
    private static RevenueException fail(Runnable r) { try { r.run(); } catch (RevenueException e) { return e; } throw new AssertionError("expected RevenueException"); }
    private static ClaimIn claim(String insurer) { return new ClaimIn("p1", null, "professional", null, null, insurer, "POL-1", List.of(new DiagnosisIn("A09", null)), List.of(new ItemIn("CONS-1", null, "Consultation", 2, 5000), new ItemIn("LAB-1", "urn:synthetic", null, 1, 3000))); }

    @Test
    void draftSubmitFreezeAndFhirExport() throws Exception {
        var c = ctx("ten_l1", "admin");
        var cl = svc.create(c, claim("Synthetic Insurer"), "k1");
        assertThat(cl.status()).isEqualTo("draft");
        assertThat(cl.totalXaf()).isEqualTo(13000);
        assertThat(cl.claimNumber()).isEqualTo("CLM-000001");
        assertThat(svc.create(c, claim("Synthetic Insurer"), "k1").id()).isEqualTo(cl.id());
        var fhir = svc.fhirClaim(c, cl.id());
        assertThat(fhir).containsEntry("resourceType", "Claim").containsEntry("status", "draft").containsEntry("use", "claim");
        assertThat((List<?>) fhir.get("item")).hasSize(2);
        assertThat(fail(() -> svc.fhirClaimResponse(c, cl.id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.submit(c, cl.id(), 5)).kind()).isEqualTo(Kind.VERSION_CONFLICT);
        var resp = svc.submit(c, cl.id(), 1);
        assertThat(resp.outcome()).isEqualTo("complete");
        assertThat(resp.paymentXaf()).isEqualTo(13000);
        assertThat(resp.source()).isEqualTo("connector:mock");
        assertThat(svc.get(c, cl.id()).status()).isEqualTo("active");
        assertThat(fail(() -> svc.submit(c, cl.id(), 2)).kind()).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(svc.fhirClaimResponse(c, cl.id())).containsEntry("resourceType", "ClaimResponse").containsEntry("outcome", "complete");
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("update revenue_cycle.claim set total_xaf = 1 where id = ?", cl.id()))).isInstanceOf(Exception.class);   // frozen
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("delete from revenue_cycle.claim"))).isInstanceOf(Exception.class);
        assertThat(svc.close(c, cl.id(), 2, "cancelled").status()).isEqualTo("cancelled");
        assertThat(fail(() -> svc.close(c, cl.id(), 3, "cancelled")).kind()).isEqualTo(Kind.VERSION_CONFLICT);
    }

    @Test
    void mockPayerIsDeterministicAndRulesHold() {
        var c = ctx("ten_l2", "admin");
        var denied = svc.create(c, claim("MOCK-DENY Co"), "d");
        assertThat(svc.submit(c, denied.id(), 1).outcome()).isEqualTo("error");
        var partial = svc.create(c, claim("MOCK-PARTIAL Co"), "p");
        var r = svc.submit(c, partial.id(), 1);
        assertThat(r.outcome()).isEqualTo("partial");
        assertThat(r.paymentXaf()).isEqualTo(6500);
        assertThat(fail(() -> svc.create(ctx("ten_l2", "patient"), null, "x")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.create(c, new ClaimIn("p1", null, "bogus", null, null, "I", null, List.of(new DiagnosisIn("A09", null)), List.of(new ItemIn("c", null, null, 1, 1))), "z")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.get(ctx("ten_l3", "admin"), denied.id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(svc.list(ctx("ten_l3", "admin"), null, 10)).isEmpty();
    }

    private static List<Object> runConcurrently(List<java.util.concurrent.Callable<Object>> jobs) throws Exception {
        var pool = java.util.concurrent.Executors.newFixedThreadPool(jobs.size());
        var gate = new java.util.concurrent.CountDownLatch(1);
        try {
            List<java.util.concurrent.Future<Object>> fs = new ArrayList<>();
            for (var j : jobs) fs.add(pool.submit(() -> { gate.await(); try { return j.call(); } catch (RevenueException e) { return e; } }));
            gate.countDown();
            List<Object> out = new ArrayList<>();
            for (var f : fs) out.add(f.get());
            return out;
        } finally { pool.shutdownNow(); }
    }

    @Test
    void concurrentSubmissionsRecordExactlyOneResponse() throws Exception {
        var c = ctx("ten_l4", "admin");
        for (int round = 0; round < 3; round++) {
            var cl = svc.create(c, claim("Synthetic Insurer"), null);
            var res = runConcurrently(List.of(() -> svc.submit(c, cl.id(), 1), () -> svc.submit(c, cl.id(), 1), () -> svc.submit(c, cl.id(), 1)));
            assertThat(res.stream().filter(r -> r instanceof ClaimResponse)).hasSize(1);
            assertThat(res.stream().filter(r -> r instanceof RevenueException e && e.kind() == Kind.VERSION_CONFLICT)).hasSize(2);
            assertThat(svc.responses(c, cl.id())).hasSize(1);
            assertThat(svc.get(c, cl.id()).version()).isEqualTo(2);
        }
    }

    @Test
    void submitRacingCloseNeverRecordsAResponseAgainstAClosedClaim() throws Exception {
        var c = ctx("ten_l4", "admin");
        for (int round = 0; round < 5; round++) {
            var cl = svc.create(c, claim("Synthetic Insurer"), null);
            var res = runConcurrently(List.of(() -> svc.submit(c, cl.id(), 1), () -> svc.close(c, cl.id(), 1, "cancelled")));
            assertThat(res.stream().filter(r -> r instanceof RevenueException)).hasSize(1);   // exactly one winner
            var after = svc.get(c, cl.id());
            assertThat(svc.responses(c, cl.id())).hasSize("cancelled".equals(after.status()) ? 0 : 1);
        }
    }

    @Test
    void concurrentCreationsGetDistinctClaimNumbers() throws Exception {
        var c = ctx("ten_l5", "admin");
        List<java.util.concurrent.Callable<Object>> jobs = new ArrayList<>();
        for (int i = 0; i < 8; i++) jobs.add(() -> svc.create(c, claim("Synthetic Insurer"), null));
        var res = runConcurrently(jobs);
        assertThat(res).allMatch(r -> r instanceof Claim);
        assertThat(res.stream().map(r -> ((Claim) r).claimNumber()).distinct()).hasSize(8);
    }

    @Test
    void accountantSeesClaimAmountsAndTariffCodesButNoDiagnoses() {
        var c = ctx("ten_l6", "admin");
        var acc = ctx("ten_l6", "accountant");
        var cl = svc.create(c, claim("Synthetic Insurer"), "acc-1");
        assertThat(svc.get(c, cl.id()).diagnosesJson()).contains("A09");
        var fin = svc.get(acc, cl.id());
        assertThat(fin.diagnosesJson()).isEqualTo("null");
        assertThat(fin.totalXaf()).isEqualTo(13000);
        assertThat(fin.itemsJson()).contains("CONS-1");
        assertThat(svc.list(acc, null, 10)).allSatisfy(x -> assertThat(x.diagnosesJson()).doesNotContain("A09"));
        assertThat(svc.fhirClaim(acc, cl.id())).doesNotContainKey("diagnosis").containsKey("item").containsKey("total");
        assertThat(svc.fhirClaim(c, cl.id())).containsKey("diagnosis");
    }
}
