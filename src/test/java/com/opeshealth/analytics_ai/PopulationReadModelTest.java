package com.opeshealth.analytics_ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.analytics_ai.application.PopulationReadModelService;
import com.opeshealth.analytics_ai.domain.Population;
import com.opeshealth.analytics_ai.domain.Population.RawCell;
import com.opeshealth.analytics_ai.infrastructure.JdbcPopulationReadModel;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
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

/** Module 82 on real PostgreSQL as the NOBYPASSRLS role: small-cell suppression, required parameters, role, facility scope and RLS. */
class PopulationReadModelTest {
    private static EmbeddedPostgres pg;
    private static PopulationReadModelService svc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(PopulationReadModelTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE p_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_p1','P1'),('ten_p2','P2')");
            // three 30-34 year old women and one 70 year old man at f1; one woman at f2; one at the other tenant
            for (int i = 0; i < 3; i++) s.execute("INSERT INTO patient_access.patient (tenant_id, id, facility_id, clinic_number, full_name, age_years, gender, phone, village) VALUES ('ten_p1','a" + i + "','f1','C" + i + "','n',3" + i + ",'female','p','v')");
            s.execute("INSERT INTO patient_access.patient (tenant_id, id, facility_id, clinic_number, full_name, age_years, gender, phone, village) VALUES ('ten_p1','b','f1','CB','n',70,'male','p','v')");
            s.execute("INSERT INTO patient_access.patient (tenant_id, id, facility_id, clinic_number, full_name, age_years, gender, phone, village) VALUES ('ten_p1','c','f2','CC','n',31,'female','p','v')");
            s.execute("INSERT INTO patient_access.patient (tenant_id, id, facility_id, clinic_number, full_name, age_years, gender, phone, village) VALUES ('ten_p2','d','f1','CD','n',31,'female','p','v')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("p_login", "postgres"), "p_login", "x");
        JdbcTemplate app = new JdbcTemplate(ds);
        svc = new PopulationReadModelService(new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app), new JdbcPopulationReadModel(app));
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role, Set<String> facilities) { return new TenantContext(tenant, facilities, "u1", Set.of(role), false); }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    @Test
    void smallCellsAreSuppressedAndParametersAreRequired() {
        var admin = ctx("ten_p1", "admin", Set.of("f1", "f2"));
        var r = svc.registrations(admin, null, null, 5, 3);
        var womenF1 = r.cells().stream().filter(c -> c.facilityId().equals("f1") && c.gender().equals("female") && c.bandStartYears() == 30).findFirst().orElseThrow();
        assertThat(womenF1.suppressed()).isFalse();
        assertThat(womenF1.count()).isEqualTo(3);
        var manF1 = r.cells().stream().filter(c -> c.gender().equals("male")).findFirst().orElseThrow();
        assertThat(manF1.suppressed()).isTrue();
        assertThat(manF1.count()).isNull();
        assertThat(manF1.bandStartYears()).isEqualTo(70);
        assertThat(fail(() -> svc.registrations(admin, null, null, null, 3))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.registrations(admin, null, null, 5, null))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.registrations(ctx("ten_p1", "clinician", Set.of("f1")), null, null, 5, 3))).isEqualTo(Kind.FORBIDDEN);
    }

    @Test
    void facilityScopeAndTenantIsolationApply() {
        var f1only = svc.registrations(ctx("ten_p1", "admin", Set.of("f1")), null, null, 5, 1);
        assertThat(f1only.cells()).allMatch(c -> c.facilityId().equals("f1"));
        var other = svc.registrations(ctx("ten_p2", "admin", Set.of("f1")), null, null, 5, 1);
        assertThat(other.cells()).hasSize(1);
        assertThat(other.cells().get(0).count()).isEqualTo(1);
        assertThat(Population.apply(new RawCell("f", "male", 0, 2), 5, 3).suppressed()).isTrue();
    }

    @Test
    void coverageClustersDefaultToFiveWithoutConfigThenSuppressSmallCells() {
        var admin = ctx("ten_p2", "admin", Set.of(TenantContext.ALL_FACILITIES));
        var unset = svc.coverage(admin, null, null);   // owner decision 2026-11-18: no config => minimum cell size 5
        assertThat(unset.minCellSize()).isEqualTo(5);
        assertThat(unset.clusters()).hasSize(1);
        assertThat(unset.clusters().get(0).suppressed()).isTrue();
        assertThat(unset.clusters().get(0).patientCount()).isNull();
        assertThat(svc.config(admin).version()).isZero();
        assertThat(svc.config(admin).minCellSize()).isNull();
        assertThat(fail(() -> svc.setConfig(admin, 0L, 2, " "))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.setConfig(admin, null, 2, "policy"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.setConfig(ctx("ten_p2", "clinician", Set.of("f1")), 0L, 2, "policy"))).isEqualTo(Kind.FORBIDDEN);
        var c = svc.setConfig(admin, 0L, 2, "disclosure policy");
        assertThat(c.minCellSize()).isEqualTo(2);
        assertThat(c.version()).isEqualTo(1);
        assertThat(fail(() -> svc.setConfig(admin, 0L, 3, "again"))).isEqualTo(Kind.VERSION_CONFLICT);
        var cov = svc.coverage(admin, null, null);
        assertThat(cov.minCellSize()).isEqualTo(2);
        assertThat(cov.clusters()).hasSize(1);
        assertThat(cov.clusters().get(0).suppressed()).isTrue();
        assertThat(cov.clusters().get(0).patientCount()).isNull();
        svc.setConfig(admin, 1L, 1, "lower");
        assertThat(svc.coverage(admin, null, null).clusters().get(0).patientCount()).isEqualTo(1);
        // tenant p1 is not configured even though p2 is (RLS + tenant predicate): it gets the default 5, not p2's 1
        assertThat(svc.coverage(ctx("ten_p1", "admin", Set.of("f1", "f2")), null, null).minCellSize()).isEqualTo(5);
    }
}
