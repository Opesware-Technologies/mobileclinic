package com.opeshealth.workforce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcMigrationRuns;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.workforce.api.ShiftMigrationController;
import com.opeshealth.workforce.api.WorkforceProblemAdvice;
import com.opeshealth.workforce.application.ShiftMigrationService;
import com.opeshealth.workforce.application.ShiftMigrationService.LegacyExport;
import com.opeshealth.workforce.application.ShiftMigrationService.LegacyShift;
import com.opeshealth.workforce.application.WorkforceException;
import com.opeshealth.workforce.infrastructure.JdbcWorkforceRepository;
import com.opeshealth.workforce.infrastructure.OutboxWorkforceEvents;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Legacy staff shifts -> workforce.shift on real PostgreSQL as the NOBYPASSRLS app role: end <= start and overlaps (database and same file) rejected, absent frees
 * the slot, counts, dry run == real run, idempotent re-run, checksum, RLS read/write isolation, roles, audit row, HTTP. Fixtures are synthetic.
 */
class ShiftMigrationTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static ShiftMigrationService service;
    private static MockMvc mvc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ShiftMigrationTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE sm_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_s' || g, 'S' || g FROM generate_series(1, 5) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_s4', 'api.workforce', true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("sm_login", "postgres"), "sm_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        service = new ShiftMigrationService(tx, new JdbcWorkforceRepository(app), new OutboxWorkforceEvents(app), new JdbcMigrationRuns(app), Clock.systemUTC());
        mvc = MockMvcBuilders.standaloneSetup(new ShiftMigrationController(service, new JdbcTenantFeatureFlags(tx, app))).setControllerAdvice(new WorkforceProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext admin(String tenant, String... fac) { return new TenantContext(tenant, Set.of(fac), "mig-admin", Set.of("admin"), false); }

    private static int count(String tenant, String sql, Object... args) { return tx.execute(admin(tenant, "*"), () -> app.queryForObject(sql, Integer.class, args)); }

    private static List<String> counts(Reconciliation.Report r) { return r.entities().stream().map(e -> e.entity() + ":" + e.source() + "/" + e.imported() + "/" + e.skippedExisting() + "/" + e.rejected()).toList(); }

    private static String reasons(Reconciliation.Report r) { return r.entities().stream().flatMap(e -> e.rejections().stream()).map(x -> x.id() + ": " + x.reason()).reduce("", (a, b) -> a + "\n" + b); }

    private static void sane(Reconciliation.Report r) {
        assertThat(r.reconciled()).isTrue();
        for (var e : r.entities()) {
            assertThat(e.checksumMatch()).isTrue();
            assertThat(e.source()).isEqualTo(e.imported() + e.skippedExisting() + e.rejected());
            assertThat(e.rejections()).hasSize(e.rejected());
        }
    }

    private static LegacyShift shift(String id, String user, String start, String end, String status) {
        return new LegacyShift(id, user, "Staff " + user, "2026-05-01T" + start + ":00.000Z", "2026-05-01T" + end + ":00.000Z", "Nurse", "Ward A", status);
    }

    private static LegacyExport export() {
        return new LegacyExport(List.of(
                shift("sh-1", "u1", "08:00", "16:00", "completed"),
                shift("sh-2", "u1", "16:00", "23:00", "scheduled"),             // touches sh-1 at 16:00: not an overlap (half-open)
                shift("sh-abs", "u1", "10:00", "12:00", "absent"),              // absent frees the slot, so it may overlap
                shift("sh-3", "u2", "08:00", "16:00", "active"),
                shift("sh-1", "u1", "08:00", "16:00", "completed"),             // repeated in the file
                shift("sh-over", "u1", "15:00", "17:00", "scheduled"),          // overlaps sh-1 and sh-2 inside the file
                shift("sh-rev", "u3", "16:00", "08:00", "scheduled"),
                shift("sh-zero", "u3", "08:00", "08:00", "scheduled"),
                shift("sh-enum", "u3", "08:00", "09:00", "on_leave"),
                shift("sh-nostat", "u3", "08:00", "09:00", null),
                new LegacyShift("sh-time", "u3", "S", "tomorrow", "2026-05-01T09:00:00Z", "Nurse", "Ward A", "scheduled"),
                new LegacyShift("sh-nouser", " ", "S", "2026-05-01T08:00:00Z", "2026-05-01T09:00:00Z", "Nurse", "Ward A", "scheduled")));
    }

    @Test
    void importsShiftsRejectingOverlapsAndBadRangesAndIsIdempotent() {
        String t = "ten_s1";
        var c = admin(t, "*");
        var dry = service.run(c, "fac_s", export(), true);
        assertThat(count(t, "select count(*) from workforce.shift")).isZero();
        assertThat(count(t, "select count(*) from platform.migration_run where module = 'workforce' and dry_run")).isEqualTo(1);
        var real = service.run(c, "fac_s", export(), false);
        assertThat(counts(dry)).isEqualTo(counts(real)).containsExactly("staffShifts:12/4/1/7");
        sane(dry);
        sane(real);
        assertThat(reasons(real)).contains("sh-over: the person already has a shift overlapping this period", "sh-rev: endTime must be after startTime", "sh-zero: endTime must be after startTime",
                "sh-enum: invalid status 'on_leave'", "sh-nostat: status is required", "sh-time: invalid startTime", "sh-nouser: userId is required");
        assertThat(count(t, "select count(*) from workforce.shift where id = 'sh-1' and status = 'completed' and created_by_actor = 'legacy-import' and facility_id = 'fac_s' "
                + "and start_time = '2026-05-01T08:00:00Z' and end_time = '2026-05-01T16:00:00Z' and user_name = 'Staff u1'")).isEqualTo(1);

        // overlap against the DATABASE: a later export with a new id over an imported shift is rejected; an absent one is accepted
        var later = service.run(c, "fac_s", new LegacyExport(List.of(shift("sh-late", "u2", "12:00", "13:00", "scheduled"), shift("sh-late-abs", "u2", "12:00", "13:00", "absent"))), false);
        assertThat(counts(later)).containsExactly("staffShifts:2/1/0/1");
        assertThat(reasons(later)).contains("sh-late: the person already has a shift overlapping this period");

        // re-run: skipped, never overwritten (a status moved after the import does not unreconcile)
        tx.execute(c, () -> app.update("update workforce.shift set status = 'active' where id = 'sh-2'"));
        var again = service.run(c, "fac_s", export(), false);
        sane(again);
        assertThat(counts(again)).containsExactly("staffShifts:12/0/5/7");
        assertThat(count(t, "select count(*) from workforce.shift")).isEqualTo(5);
        assertThat(count(t, "select count(*) from workforce.shift where id = 'sh-2' and status = 'active'")).isEqualTo(1);
        assertThat(count(t, "select count(*) from platform.migration_run where module = 'workforce' and not dry_run")).isEqualTo(3);
        assertThat(count(t, "select count(*) from platform.outbox_events where event_type = 'workforce.migration.completed'")).isEqualTo(3);

        // RLS read and write isolation
        assertThat(count("ten_s2", "select count(*) from workforce.shift")).isZero();
        assertThatThrownBy(() -> tx.execute(admin("ten_s2", "*"), () -> app.update("insert into workforce.shift (tenant_id, id, user_id, user_name, start_time, end_time, role, assigned_area, status, created_by_actor, created_at) "
                + "values ('ten_s1','x','u9','n','2026-06-01T08:00:00Z','2026-06-01T09:00:00Z','r','a','scheduled','a',now())"))).isInstanceOf(Exception.class);
        assertThat(counts(service.run(admin("ten_s2", "*"), "fac_s", export(), false))).containsExactly("staffShifts:12/4/1/7");   // ids and overlaps are per tenant
        assertThat(count(t, "select count(*) from workforce.shift")).isEqualTo(5);

        assertThatThrownBy(() -> service.run(new TenantContext(t, Set.of("*"), "u", Set.of("clinician"), false), "fac_s", export(), true)).isInstanceOf(WorkforceException.class).hasMessageContaining("role");
        assertThatThrownBy(() -> service.run(admin(t, "fac_x"), "fac_s", export(), true)).isInstanceOf(WorkforceException.class).hasMessageContaining("facility");
    }

    @Test
    void migrationEndpointIsAdminOnlyAndFlagGated() throws Exception {
        String path = "/api/v1/workforce/migrations/staff-shifts";
        String body = "{\"facilityId\":\"fac_h\",\"dryRun\":true,\"data\":{\"staffShifts\":[{\"id\":\"h-1\",\"userId\":\"u\",\"userName\":\"N\",\"startTime\":\"2026-05-01T08:00:00Z\","
                + "\"endTime\":\"2026-05-01T09:00:00Z\",\"role\":\"Nurse\",\"assignedArea\":\"A\",\"status\":\"scheduled\"}],\"staffEmployees\":[]}}";
        TenantContextHolder.set(admin("ten_s3", "*"));
        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isNotFound());
        TenantContextHolder.set(new TenantContext("ten_s4", Set.of("*"), "u", Set.of("clinician"), false));
        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        TenantContextHolder.set(admin("ten_s4", "*"));
        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk())
                .andExpect(jsonPath("$.module").value("workforce")).andExpect(jsonPath("$.reconciled").value(true)).andExpect(jsonPath("$.entities[0].imported").value(1));
        assertThat(count("ten_s4", "select count(*) from workforce.shift")).isZero();
        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{\"dryRun\":true,\"data\":{}}")).andExpect(status().isBadRequest());
    }
}
