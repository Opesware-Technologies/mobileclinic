package com.opeshealth.sandbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.hospital_operations.application.OperationsService;
import com.opeshealth.hospital_operations.infrastructure.JdbcOperationsRepository;
import com.opeshealth.hospital_operations.infrastructure.OutboxOperationsEvents;
import com.opeshealth.hospital_operations.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.infrastructure.JdbcIdempotencyStore;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.sandbox.application.SandboxSeedGuard;
import com.opeshealth.sandbox.application.SandboxSeeder;
import com.opeshealth.sandbox.infrastructure.SandboxSeedConfig;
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
import org.mockito.Mockito;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** The sandbox seeder refuses unless explicitly enabled, outside production and for a demo tenant; when it runs it uses only the public services. */
class SandboxSeederTest {
    private static final String SANDBOX = "ten_opes_demo_sandbox";
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static SandboxSeeder.TenantInfo info;
    private static PatientService patients;
    private static OperationsService operations;
    private static JdbcIdempotencyKeys idem;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(SandboxSeederTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        locations.add("classpath:db/demo/platform"); // the demo location creates the sandbox tenant and facilities
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE sb_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_real_clinic', 'Real clinic')");
            s.execute("SELECT set_config('app.tenant_id', 'ten_real_clinic', false)");
            s.execute("INSERT INTO platform.facilities (tenant_id, facility_id, display_name) VALUES ('ten_real_clinic', 'fac_demo_site_01', 'Real site')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("sb_login", "postgres"), "sb_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        Clock clock = Clock.systemUTC();
        idem = new JdbcIdempotencyKeys(app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(clock), clock, new JdbcIdempotencyStore(app));
        operations = new OperationsService(tx, new JdbcOperationsRepository(app), new PatientAccessPatientDirectory(patients), new OutboxOperationsEvents(app), idem, clock);
        info = new SandboxSeedConfigAccess().info(tx, app);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    /** Reaches the package-private bean factory without making it public. */
    static final class SandboxSeedConfigAccess {
        SandboxSeeder.TenantInfo info(RlsTenantScopedTransactions tx, JdbcTemplate jdbc) {
            return new SandboxSeeder.TenantInfo() {
                @Override public boolean isDemoTenant(TenantContext ctx) {
                    return Boolean.TRUE.equals(tx.execute(ctx, () -> jdbc.query("select is_demo from platform.tenants where tenant_id = ?", rs -> rs.next() && rs.getBoolean(1), ctx.tenantId())));
                }
                @Override public boolean facilityExists(TenantContext ctx, String facilityId) {
                    Integer n = tx.execute(ctx, () -> jdbc.queryForObject("select count(*) from platform.facilities where tenant_id = ? and facility_id = ?", Integer.class, ctx.tenantId(), facilityId));
                    return n != null && n > 0;
                }
            };
        }
    }

    private static SandboxSeeder seeder(boolean enabled, String env, List<String> profiles, String tenant) {
        return new SandboxSeeder(enabled, env, profiles, tenant, tx, info, idem, patients, operations);
    }

    private static int count(String tenant, String sql) {
        return tx.execute(new TenantContext(tenant, Set.of("*"), "u", Set.of("admin"), false), () -> app.queryForObject(sql, Integer.class));
    }

    @Test
    void refusesUnlessExplicitlyEnabledAndOutsideProductionAndWritesNothing() {
        int before = count(SANDBOX, "select count(*) from patient_access.patient") + count(SANDBOX, "select count(*) from hospital_operations.resource");
        assertThatThrownBy(() -> seeder(false, "demo", List.of(), SANDBOX).seed()).isInstanceOf(SandboxSeedGuard.Refused.class).hasMessageContaining("disabled");
        assertThatThrownBy(() -> seeder(true, "production", List.of(), SANDBOX).seed()).isInstanceOf(SandboxSeedGuard.Refused.class).hasMessageContaining("environment");
        assertThatThrownBy(() -> seeder(true, null, List.of(), SANDBOX).seed()).isInstanceOf(SandboxSeedGuard.Refused.class);
        assertThatThrownBy(() -> seeder(true, "demo", List.of("prod"), SANDBOX).seed()).isInstanceOf(SandboxSeedGuard.Refused.class).hasMessageContaining("prod");
        assertThatThrownBy(() -> seeder(true, "local", List.of("cloud", "Production"), SANDBOX).seed()).isInstanceOf(SandboxSeedGuard.Refused.class);
        assertThatThrownBy(() -> seeder(true, "demo", List.of(), " ").seed()).isInstanceOf(SandboxSeedGuard.Refused.class);
        assertThat(count(SANDBOX, "select count(*) from patient_access.patient") + count(SANDBOX, "select count(*) from hospital_operations.resource")).isEqualTo(before);
    }

    @Test
    void refusesATenantThatIsNotADemoTenantEvenWhenEnabled() {
        assertThatThrownBy(() -> seeder(true, "demo", List.of(), "ten_real_clinic").seed()).isInstanceOf(SandboxSeedGuard.Refused.class).hasMessageContaining("not a demo tenant");
        assertThat(count("ten_real_clinic", "select count(*) from patient_access.patient")).isZero();
    }

    @Test
    void seedsSyntheticDataThroughTheApplicationServicesAndIsIdempotent() {
        var first = seeder(true, "demo", List.of("demo"), SANDBOX).seed();
        assertThat(first).isEqualTo(new SandboxSeeder.Summary(false, 12, 4, 3));
        assertThat(count(SANDBOX, "select count(*) from patient_access.patient")).isEqualTo(12);
        assertThat(count(SANDBOX, "select count(*) from patient_access.patient where full_name not like 'Synthetic Patient %'")).isZero();
        assertThat(count(SANDBOX, "select count(*) from hospital_operations.resource")).isEqualTo(4);
        assertThat(count(SANDBOX, "select count(*) from hospital_operations.booking")).isEqualTo(3);
        // it went through the real services: their outbox events exist
        assertThat(count(SANDBOX, "select count(*) from platform.outbox_events where event_type = 'patient_access.patient.registered'")).isEqualTo(12);
        assertThat(count(SANDBOX, "select count(*) from platform.outbox_events where event_type = 'hospital_operations.booking.confirmed'")).isEqualTo(3);
        // the other tenants are untouched
        assertThat(count("ten_real_clinic", "select count(*) from patient_access.patient")).isZero();
        // second run: nothing more
        var second = seeder(true, "demo", List.of("demo"), SANDBOX).seed();
        assertThat(second.alreadySeeded()).isTrue();
        assertThat(count(SANDBOX, "select count(*) from patient_access.patient")).isEqualTo(12);
        // the demo location switched on exactly the flags the sandbox needs
        assertThat(new JdbcTenantFeatureFlags(tx, app).isEnabled(new TenantContext(SANDBOX, Set.of("*"), "u", Set.of("admin"), false), "api.webhooks")).isTrue();
        assertThat(new JdbcTenantFeatureFlags(tx, app).isEnabled(new TenantContext("ten_real_clinic", Set.of("*"), "u", Set.of("admin"), false), "api.webhooks")).isFalse();
    }

    @Test
    void theSeederBeanExistsOnlyWhenExplicitlyEnabled() {
        var base = new ApplicationContextRunner().withUserConfiguration(SandboxSeedConfig.class)
                .withBean(JdbcTemplate.class, () -> Mockito.mock(JdbcTemplate.class))
                .withBean(com.opeshealth.platform.application.TenantScopedTransactions.class, () -> Mockito.mock(com.opeshealth.platform.application.TenantScopedTransactions.class))
                .withBean(com.opeshealth.platform.application.IdempotencyKeys.class, () -> Mockito.mock(com.opeshealth.platform.application.IdempotencyKeys.class))
                .withBean(PatientService.class, () -> Mockito.mock(PatientService.class))
                .withBean(OperationsService.class, () -> Mockito.mock(OperationsService.class));
        base.run(ctx -> assertThat(ctx).doesNotHaveBean(SandboxSeeder.class));
        base.withPropertyValues("opes.api.v1.enabled=true").run(ctx -> assertThat(ctx).doesNotHaveBean(SandboxSeeder.class));
        base.withPropertyValues("opes.sandbox.seed.enabled=true").run(ctx -> assertThat(ctx).doesNotHaveBean(SandboxSeeder.class));
        base.withPropertyValues("opes.sandbox.seed.enabled=false", "opes.api.v1.enabled=true").run(ctx -> assertThat(ctx).doesNotHaveBean(SandboxSeeder.class));
    }

    @Test
    void theGuardIsAStandaloneRule() {
        SandboxSeedGuard.check(true, "demo", List.of());
        SandboxSeedGuard.check(true, "TEST", List.of("test"));
        assertThatThrownBy(() -> SandboxSeedGuard.check(false, "demo", List.of())).isInstanceOf(SandboxSeedGuard.Refused.class);
        assertThatThrownBy(() -> SandboxSeedGuard.check(true, "staging", List.of())).isInstanceOf(SandboxSeedGuard.Refused.class);
        assertThatThrownBy(() -> SandboxSeedGuard.check(true, "demo", List.of("live"))).isInstanceOf(SandboxSeedGuard.Refused.class);
    }
}
