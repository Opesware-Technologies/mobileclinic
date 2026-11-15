package com.opeshealth.hospital_operations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.hospital_operations.api.FacilityAccountController;
import com.opeshealth.hospital_operations.api.OperationsProblemAdvice;
import com.opeshealth.hospital_operations.application.FacilityAccountService;
import com.opeshealth.hospital_operations.application.OperationsException;
import com.opeshealth.hospital_operations.application.OperationsException.Kind;
import com.opeshealth.hospital_operations.domain.FacilityAccount;
import com.opeshealth.hospital_operations.domain.FacilityAccount.Patch;
import com.opeshealth.hospital_operations.infrastructure.JdbcFacilityAccountRepository;
import com.opeshealth.hospital_operations.infrastructure.OutboxOperationsEvents;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
 * Facility account profile (D591) on real PostgreSQL as the NOBYPASSRLS app role: (1) vocabulary parity with the TypeScript union types; (2) service: merge,
 * versioning, validation, roles, RLS, audit; (3) HTTP: flag-off 404, role before body. Synthetic data only.
 */
class FacilityAccountTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static FacilityAccountService service;
    private static MockMvc mvc;
    private static final List<String> AUDITED = new ArrayList<>();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(FacilityAccountTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE fa_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_fa' || g, 'F' || g FROM generate_series(1, 5) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_fa5','api.hospital_operations',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("fa_login", "postgres"), "fa_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        AuditRecorder rec = (ctx, facilityId, action, entityId, details) -> AUDITED.add(action + "|" + entityId + "|" + details);
        service = new FacilityAccountService(tx, new JdbcFacilityAccountRepository(app), new OutboxOperationsEvents(app), Clock.systemUTC()).withAudit(rec);
        mvc = MockMvcBuilders.standaloneSetup(new FacilityAccountController(service, new JdbcTenantFeatureFlags(tx, app))).setControllerAdvice(new OperationsProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role) { return new TenantContext(tenant, Set.of("*"), "u-" + role, Set.of(role), false); }

    private static Patch name(String n) { return new Patch(n, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null); }

    private static Kind kind(Runnable r) {
        try { r.run(); } catch (OperationsException e) { return e.kind(); }
        throw new AssertionError("no OperationsException");
    }

    @Test
    void vocabulariesAreTheTypeScriptUnions() throws Exception {
        String types = Files.readString(Path.of("src/types/index.ts"));
        Matcher m = Pattern.compile("export interface FacilityAccountProfile \\{(.*?)\\n\\}", Pattern.DOTALL).matcher(types);
        assertThat(m.find()).isTrue();
        String body = m.group(1);
        Matcher cat = Pattern.compile("facilityCategory: ([^;]+);").matcher(body);
        Matcher onb = Pattern.compile("onboardingStatus: ([^;]+);").matcher(body);
        assertThat(cat.find() && onb.find()).isTrue();
        assertThat(FacilityAccount.CATEGORIES).containsExactlyInAnyOrderElementsOf(Pattern.compile("'([^']+)'").matcher(cat.group(1)).results().map(x -> x.group(1)).toList());
        assertThat(FacilityAccount.ONBOARDING).containsExactlyInAnyOrderElementsOf(Pattern.compile("'([^']+)'").matcher(onb.group(1)).results().map(x -> x.group(1)).toList());
    }

    @Test
    void updateMergesLikeTheTypeScriptIsVersionedAuditedAndTenantIsolated() {
        TenantContext admin = ctx("ten_fa1", "admin");
        assertThat(kind(() -> service.get(admin))).isEqualTo(Kind.NOT_FOUND);   // no demo default is seeded
        var first = service.update(admin, new Patch("Synthetic District Hospital", "Synthetic SARL", "MIN-SYN-1", "District Hospital", "Centre", "Synthetic HD", null,
                3.86, 11.52, null, null, null, null, 120, 2, null, null, null, 15, null, "in_progress"), 0L);
        assertThat(first.version()).isEqualTo(1);
        assertThat(first.currency()).isEqualTo("XAF");
        var second = service.update(admin, new Patch(null, null, null, null, null, null, null, null, null, null, null, null, null, 130, null, null, null, null, null, null, "completed"), 1L);
        assertThat(second.facilityName()).isEqualTo("Synthetic District Hospital");   // absent fields keep their value
        assertThat(second.totalBedCapacity()).isEqualTo(130);
        assertThat(second.gpsLat()).isEqualTo(3.86);
        assertThat(second.onboardingStatus()).isEqualTo("completed");
        assertThat(kind(() -> service.update(admin, name("Stale"), 1L))).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(service.get(ctx("ten_fa1", "clinician")).version()).isEqualTo(2);
        assertThat(AUDITED).filteredOn(a -> a.startsWith("UPDATE_FACILITY|ten_fa1|")).hasSize(2).last().asString().endsWith("Synthetic District Hospital");
        // RLS: another tenant has no profile and cannot see this one
        assertThat(kind(() -> service.get(ctx("ten_fa2", "admin")))).isEqualTo(Kind.NOT_FOUND);
        assertThat(tx.execute(ctx("ten_fa2", "admin"), () -> app.queryForObject("select count(*) from hospital_operations.facility_account", Integer.class))).isZero();
        assertThat(tx.execute(admin, () -> app.queryForObject("select count(*) from platform.outbox_events where event_type = 'hospital_operations.facility_account.updated'", Integer.class))).isEqualTo(2);
    }

    @Test
    void validationAndRoles() {
        TenantContext admin = ctx("ten_fa3", "admin");
        assertThat(kind(() -> service.update(admin, name(null), 0L))).isEqualTo(Kind.INVALID);   // facilityName required on first save
        assertThat(kind(() -> service.update(admin, name("X"), null))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> service.update(admin, new Patch("X", null, null, "Teaching Hospital", null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null), 0L))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> service.update(admin, new Patch("X", null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, "EUR", null), 0L))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> service.update(admin, new Patch("X", null, null, null, null, null, null, 3.0, null, null, null, null, null, null, null, null, null, null, null, null, null), 0L))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> service.update(admin, new Patch("X", null, null, null, null, null, null, null, null, null, null, null, null, -1, null, null, null, null, null, null, null), 0L))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> service.update(ctx("ten_fa3", "clinician"), name("X"), 0L))).isEqualTo(Kind.FORBIDDEN);
        assertThat(kind(() -> service.update(ctx("ten_fa3", "saas_admin"), name("X"), 0L))).isEqualTo(Kind.FORBIDDEN);
        assertThat(kind(() -> service.get(ctx("ten_fa3", "patient")))).isEqualTo(Kind.FORBIDDEN);
        assertThatThrownBy(() -> tx.execute(admin, () -> app.update("delete from hospital_operations.facility_account"))).isInstanceOf(Exception.class);   // no DELETE grant
    }

    @Test
    void httpFlagOffIs404AndTheRoleIsCheckedBeforeTheBody() throws Exception {
        TenantContextHolder.set(ctx("ten_fa4", "admin"));
        mvc.perform(get("/api/v1/hospital-operations/facility-account")).andExpect(status().isNotFound());
        TenantContextHolder.set(ctx("ten_fa5", "clinician"));
        mvc.perform(put("/api/v1/hospital-operations/facility-account").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        TenantContextHolder.set(ctx("ten_fa5", "admin"));
        mvc.perform(put("/api/v1/hospital-operations/facility-account").contentType(MediaType.APPLICATION_JSON)
                .content("{\"facilityName\":\"Synthetic CSI\",\"gpsCoordinates\":{\"lat\":4.05,\"lng\":9.7},\"expectedVersion\":0}")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/hospital-operations/facility-account")).andExpect(status().isOk());
        mvc.perform(put("/api/v1/hospital-operations/facility-account").contentType(MediaType.APPLICATION_JSON).content("{\"facilityName\":\"Y\",\"expectedVersion\":0}")).andExpect(status().isConflict());
    }
}
