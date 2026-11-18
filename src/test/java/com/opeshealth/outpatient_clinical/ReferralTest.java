package com.opeshealth.outpatient_clinical;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.outpatient_clinical.application.OutpatientException;
import com.opeshealth.outpatient_clinical.application.OutpatientException.Kind;
import com.opeshealth.outpatient_clinical.application.PatientDirectory;
import com.opeshealth.outpatient_clinical.application.ReferralService;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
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

/** Referrals (module 7) on real PostgreSQL as the NOBYPASSRLS app role. Synthetic data. */
class ReferralTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static ReferralService svc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ReferralTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE rf_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_r' || g, 'R' || g FROM generate_series(1, 3) g");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("rf_login", "postgres"), "rf_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        PatientDirectory dir = new PatientDirectory() {
            public Optional<PatientSummary> find(TenantContext ctx, String id) { return Optional.of(new PatientSummary(id, "f1", "N1", "Test Patient", 30, "female", null, "en")); }
        };
        svc = new ReferralService(tx, app, dir, new JdbcIdempotencyKeys(app), Clock.systemUTC());
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String t, String role, String... fac) { return new TenantContext(t, Set.of(fac), "u-" + role, Set.of(role), false); }
    private static OutpatientException fail(Runnable r) { try { r.run(); } catch (OutpatientException e) { return e; } throw new AssertionError("expected OutpatientException"); }

    @Test
    void lifecycleMapsToFhirStatusAndEnforcesRules() {
        var doc = ctx("ten_r1", "clinician", "f1");
        var admin = ctx("ten_r1", "admin", "f1");
        var d = svc.addDirectoryEntry(admin, "Synthetic Cardiology Clinic", "cardiology", null, null, null);
        assertThat(fail(() -> svc.addDirectoryEntry(doc, "x", null, null, null, null)).kind()).isEqualTo(Kind.FORBIDDEN);
        var r = svc.create(doc, "p1", null, "urgent", "chest pain work-up", d.id(), null, "k1");
        assertThat(r.fhirStatus()).isEqualTo("active");
        assertThat(r.intent()).isEqualTo("order");
        assertThat(r.workflowStatus()).isEqualTo("requested");
        assertThat(svc.create(doc, "p1", null, "urgent", "chest pain work-up", d.id(), null, "k1").id()).isEqualTo(r.id());
        assertThat(fail(() -> svc.create(doc, "p1", "bogus", null, "x", d.id(), null, "k9")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.create(doc, "p1", null, null, "x", null, null, "k8")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.transition(doc, r.id(), 99, "accept", null)).kind()).isEqualTo(Kind.PRECONDITION_FAILED);
        assertThat(fail(() -> svc.transition(doc, r.id(), 1, "complete", null)).kind()).isEqualTo(Kind.CONFLICT);   // must be accepted first
        var a = svc.transition(doc, r.id(), 1, "accept", null);
        assertThat(a.version()).isEqualTo(2);
        var c = svc.transition(doc, r.id(), 2, "complete", "seen");
        assertThat(c.fhirStatus()).isEqualTo("completed");
        assertThat(fail(() -> svc.transition(doc, r.id(), 3, "cancel", "late")).kind()).isEqualTo(Kind.CONFLICT);
        var r2 = svc.create(doc, "p1", "plan", "routine", "second opinion", null, "Dr Synthetic", "k2");
        assertThat(fail(() -> svc.transition(doc, r2.id(), 1, "decline", " ")).kind()).isEqualTo(Kind.INVALID);
        var dec = svc.transition(doc, r2.id(), 1, "decline", "outside scope");
        assertThat(dec.fhirStatus()).isEqualTo("revoked");
        assertThat(dec.decisionReason()).isEqualTo("outside scope");
        assertThat(svc.list(doc, "p1", null, 10)).hasSize(2);
        assertThatThrownBy(() -> tx.execute(doc, () -> app.update("update outpatient_clinical.referral set reason = 'x' where id = ?", r.id()))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(doc, () -> app.update("delete from outpatient_clinical.referral"))).isInstanceOf(Exception.class);
    }

    @Test
    void rolesFacilityAndTenantIsolation() {
        assertThat(fail(() -> svc.create(ctx("ten_r2", "patient", "f1"), null, null, null, null, null, null, "x")).kind()).isEqualTo(Kind.FORBIDDEN);
        var r = svc.create(ctx("ten_r2", "clinician", "f1"), "p9", null, null, "reason", null, "Dr X", "k");
        assertThat(fail(() -> svc.get(ctx("ten_r3", "admin", "f1"), r.id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.get(ctx("ten_r2", "admin", "f2"), r.id())).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(svc.list(ctx("ten_r3", "admin", "f1"), null, null, 10)).isEmpty();
    }
}
