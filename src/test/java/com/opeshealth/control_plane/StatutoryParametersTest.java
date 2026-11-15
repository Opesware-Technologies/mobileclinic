package com.opeshealth.control_plane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.control_plane.application.ControlPlaneException;
import com.opeshealth.control_plane.application.ControlPlaneException.Kind;
import com.opeshealth.control_plane.application.ControlPlaneService;
import com.opeshealth.control_plane.application.ControlPlaneService.StatutoryInput;
import com.opeshealth.control_plane.domain.ControlPlane.ImpersonationPolicy;
import com.opeshealth.control_plane.infrastructure.JdbcControlPlaneRepository;
import com.opeshealth.governance.application.AuditService;
import com.opeshealth.governance.infrastructure.JdbcAuditRepository;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.workforce.PayrollFixtures;
import com.opeshealth.workforce.application.WorkforceException;
import com.opeshealth.workforce.domain.CameroonPayroll;
import com.opeshealth.workforce.infrastructure.JdbcPayrollParameters;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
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

/**
 * D800: the statutory payroll parameters are DATA. The seed equals the values the golden vectors were generated with; only a verified platform admin can add a set (insert-only, effective-dated,
 * audited); payroll picks the set in force for the period and fails closed when none is. Synthetic values only.
 */
class StatutoryParametersTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app, owner;
    private static ControlPlaneService svc;
    private static JdbcPayrollParameters payroll;
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2030-06-01T08:00:00Z"), ZoneOffset.UTC);

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(StatutoryParametersTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE sp_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_cp', 'Control plane home')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_cp', 'api.platform_admin', true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("sp_login", "postgres"), "sp_login", "x");
        app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new ControlPlaneService(tx, new JdbcControlPlaneRepository(app), new AuditService(tx, new JdbcAuditRepository(app), CLOCK), CLOCK, ImpersonationPolicy.PLACEHOLDER);
        payroll = new JdbcPayrollParameters(app);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext platform() { return new TenantContext("ten_cp", Set.of("*"), "u-platform", Set.of("platform_admin"), true); }
    private static TenantContext other(String role) { return new TenantContext("ten_cp", Set.of("*"), "u-" + role, Set.of(role), true); }

    private static String seedJson() {
        return owner.queryForObject("select params::text from platform.statutory_parameter_set where code = 'cm_payroll' and effective_from = date '2000-01-01'", String.class);
    }

    @Test
    void theSeededSetEqualsTheValuesTheGoldenVectorsWereGeneratedWith() {
        var p = payroll.effectiveFor(YearMonth.of(2026, 11));
        assertThat(p).usingRecursiveComparison().ignoringFields("setId").isEqualTo(PayrollFixtures.ported());
        assertThat(owner.queryForObject("select status from platform.statutory_parameter_set where effective_from = date '2000-01-01'", String.class)).isEqualTo("unconfirmed");   // an expert must confirm
    }

    @Test
    void theApplicationRoleCannotWriteOrListTheTableDirectly() {
        assertThatThrownBy(() -> app.update("insert into platform.statutory_parameter_set (code, effective_from, params, status, source_note, created_by) values ('x1', date '2031-01-01', '{}'::jsonb, 'unconfirmed', 'n', 'a')"))
                .rootCause().hasMessageContaining("permission denied");
        assertThatThrownBy(() -> app.queryForList("select * from platform.statutory_parameter_set")).rootCause().hasMessageContaining("permission denied");
        assertThatThrownBy(() -> app.queryForObject("select platform.cp_add_statutory_set('cm_payroll', date '2031-02-01', '{}', 'unconfirmed', 'n')", Long.class)).isNotNull();   // fails closed without a verified actor
        assertThat(owner.queryForObject("select count(*) from platform.statutory_parameter_set where effective_from = date '2031-02-01'", Integer.class)).isZero();
    }

    @Test
    void roleIsCheckedBeforeTheBodyAndOnlyAPlatformAdminCanAddASet() {
        for (String role : List.of("admin", "clinician", "saas_admin"))
            assertThatThrownBy(() -> svc.addStatutorySet(other(role), null)).isInstanceOfSatisfying(ControlPlaneException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        assertThatThrownBy(() -> svc.statutorySets(other("admin"), null)).isInstanceOfSatisfying(ControlPlaneException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        assertThatThrownBy(() -> svc.addStatutorySet(platform(), null)).isInstanceOfSatisfying(ControlPlaneException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
    }

    @Test
    void anEffectiveDatedSetIsPickedByPeriodIsAuditedAndNeverEdited() {
        String changed = seedJson().replace("\"pensionCeilingXaf\": 750000", "\"pensionCeilingXaf\": 123456");
        assertThat(changed).contains("123456");
        var added = svc.addStatutorySet(platform(), new StatutoryInput("cm_payroll", "2040-01-01", changed, "unconfirmed", "synthetic test set, not law"));
        assertThat(added.effectiveFrom()).isEqualTo("2040-01-01");
        assertThat(payroll.effectiveFor(YearMonth.of(2039, 12)).pensionCeilingXaf()).isEqualTo(750000);   // the earlier set still governs earlier periods
        assertThat(payroll.effectiveFor(YearMonth.of(2040, 1)).pensionCeilingXaf()).isEqualTo(123456);
        assertThat(payroll.effectiveFor(YearMonth.of(2040, 1)).setId()).isEqualTo(added.id());
        // the same arithmetic reads the data: a lower ceiling lowers the pension deduction (no literal in code)
        var low = CameroonPayroll.calculate(payroll.effectiveFor(YearMonth.of(2040, 1)), 800000, 0, 0, 0);
        var old = CameroonPayroll.calculate(payroll.effectiveFor(YearMonth.of(2039, 12)), 800000, 0, 0, 0);
        assertThat(low.cnpsPvidEmployeeXaf()).isLessThan(old.cnpsPvidEmployeeXaf());
        assertThat(owner.queryForObject("select count(*) from governance.audit_entry where action = 'CONFIG_UPDATED' and details like 'Statutory parameter set cm_payroll effective 2040-01-01%'", Integer.class)).isEqualTo(1);
        // a duplicate effective date is a conflict, a malformed set is refused, nothing is overwritten
        assertThatThrownBy(() -> svc.addStatutorySet(platform(), new StatutoryInput("cm_payroll", "2040-01-01", changed, "unconfirmed", "again")))
                .isInstanceOfSatisfying(ControlPlaneException.class, e -> assertThat(e.kind()).isEqualTo(Kind.CONFLICT));
        assertThatThrownBy(() -> svc.addStatutorySet(platform(), new StatutoryInput("cm_payroll", "2041-01-01", "{\"pensionCeilingXaf\":1}", "unconfirmed", "bad")))
                .isInstanceOfSatisfying(ControlPlaneException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        assertThatThrownBy(() -> svc.addStatutorySet(platform(), new StatutoryInput("cm_payroll", "2041-01-01", changed, "draft", "bad status")))
                .isInstanceOfSatisfying(ControlPlaneException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        assertThat(svc.statutorySets(platform(), "cm_payroll")).hasSizeGreaterThanOrEqualTo(2);
    }

    @Test
    void payrollFailsClosedWhenNoSetIsInForceForThePeriod() {
        assertThatThrownBy(() -> payroll.effectiveFor(YearMonth.of(1999, 12))).isInstanceOfSatisfying(WorkforceException.class, e -> assertThat(e.kind()).isEqualTo(WorkforceException.Kind.INVALID));
    }
}
