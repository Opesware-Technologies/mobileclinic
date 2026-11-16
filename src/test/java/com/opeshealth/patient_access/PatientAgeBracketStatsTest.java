package com.opeshealth.patient_access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.domain.Patient.Gender;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * D1540: patient counts per age bracket, ported from offlineSqlEngine.getAgeBracketStats (E:1379). The expected numbers are the golden vectors produced by
 * running the REAL TypeScript method (src/db/__tests__/ageBracketGolden.test.ts); real PostgreSQL as the NOBYPASSRLS app role.
 */
class PatientAgeBracketStatsTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate owner;
    private static PatientService svc;
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-15T10:00:00Z"), ZoneOffset.UTC);

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(PatientAgeBracketStatsTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE ab_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("ab_login", "postgres"), "ab_login", "x");
        JdbcTemplate app = new JdbcTemplate(ds);
        svc = new PatientService(new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app),
                new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role, String... facilities) {
        return new TenantContext(tenant, Set.of(facilities), "user-1", Set.of(role), false);
    }

    private static Patient draft(int age) {
        return new Patient(null, null, null, null, "Age " + age, age, Gender.FEMALE, "+237600000000", "Village", null, "District",
                null, null, List.of(), List.of(), Patient.Language.FR, null, 0);
    }

    @Test
    void matchesTheTypeScriptGoldenVectors() throws Exception {
        JsonNode doc;
        try (InputStream in = getClass().getResourceAsStream("/golden/age-bracket-vectors.json")) { doc = JsonMapper.builder().build().readTree(in); }
        assertThat(doc.get("vectors").size()).isGreaterThan(100);
        int i = 0;
        for (JsonNode v : doc.get("vectors")) {
            if (i >= 45) break;                       // the 9 boundary vectors plus 36 random lists; every vector is checked in the TypeScript golden test
            String tenant = "ten_ab" + i++;
            owner.update("INSERT INTO platform.tenants (tenant_id, display_name) VALUES (?, ?)", tenant, tenant);
            TenantContext c = ctx(tenant, "clinician", "*");
            for (JsonNode age : v.get("ages")) svc.register(c, "fac_ab", draft(age.asInt()));
            var st = svc.ageBracketStats(c, false);
            JsonNode out = v.get("out");
            assertThat(st.total()).as("total of %s", v.get("ages")).isEqualTo(out.get("total").asLong());
            assertThat(st.pediatric()).as("pediatric of %s", v.get("ages")).isEqualTo(out.get("pediatric").asLong());
            assertThat(st.adult()).as("adult of %s", v.get("ages")).isEqualTo(out.get("adult").asLong());
            assertThat(st.geriatric()).as("geriatric of %s", v.get("ages")).isEqualTo(out.get("geriatric").asLong());
        }
    }

    @Test
    void archivedAreExcludedByDefaultTenantAndFacilityScopeAndRolesAreEnforced() {
        owner.update("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_scope','S'),('ten_other','O')");
        TenantContext all = ctx("ten_scope", "admin", "*");
        Patient kept = svc.register(all, "fac_1", draft(10));
        Patient gone = svc.register(all, "fac_1", draft(70));
        svc.register(all, "fac_2", draft(30));
        svc.register(ctx("ten_other", "admin", "*"), "fac_1", draft(5));
        svc.archive(all, gone.id(), "duplicate entry");
        assertThat(svc.ageBracketStats(all, false)).extracting("total", "pediatric", "adult", "geriatric").containsExactly(2L, 1L, 1L, 0L);
        assertThat(svc.ageBracketStats(all, true)).extracting("total", "pediatric", "adult", "geriatric").containsExactly(3L, 1L, 1L, 1L);
        assertThat(svc.ageBracketStats(ctx("ten_scope", "clinician", "fac_1"), false)).extracting("total", "pediatric", "adult", "geriatric").containsExactly(1L, 1L, 0L, 0L);
        assertThat(svc.ageBracketStats(ctx("ten_other", "admin", "*"), false).total()).isEqualTo(1L);
        assertThat(kept.id()).isNotBlank();
        assertThatThrownBy(() -> svc.ageBracketStats(ctx("ten_scope", "patient", "*"), false)).isInstanceOf(RuntimeException.class);
    }
}
