package com.opeshealth.workforce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.workforce.api.PayConfigController;
import com.opeshealth.workforce.api.PayslipsController;
import com.opeshealth.workforce.api.WorkforceProblemAdvice;
import com.opeshealth.workforce.application.PayConfigService;
import com.opeshealth.workforce.application.PayConfigService.ConfigInput;
import com.opeshealth.workforce.application.PayConfigService.ScaleInput;
import com.opeshealth.workforce.application.StaffService;
import com.opeshealth.workforce.application.StaffService.EmployeeInput;
import com.opeshealth.workforce.application.StaffService.PayslipRequestInput;
import com.opeshealth.workforce.application.WorkforceException;
import com.opeshealth.workforce.application.WorkforceException.Kind;
import com.opeshealth.workforce.domain.PayConfig;
import com.opeshealth.workforce.domain.PayConfig.Components;
import com.opeshealth.workforce.domain.PayConfig.Config;
import com.opeshealth.workforce.domain.PayConfig.Scale;
import com.opeshealth.workforce.domain.Staff.*;
import com.opeshealth.workforce.infrastructure.JdbcPayConfigRepository;
import com.opeshealth.workforce.infrastructure.JdbcWorkforceRepository;
import com.opeshealth.workforce.infrastructure.OutboxWorkforceEvents;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Clinic salary configuration (D830-D839) on real PostgreSQL as the NOBYPASSRLS application role, with SYNTHETIC figures chosen by the tests (the product has none): versioned insert-only pay history,
 * effective-date selection, grades, CSV dry run / apply, readiness, own-record read, role before body, tenant isolation, and payslips that read the configuration, fail closed without one, and
 * keep their values when the configuration is edited later.
 */
class SalaryConfigTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static StaffService staff;
    private static PayConfigService pay;
    private static JdbcPayConfigRepository pcRepo;
    private static MockMvc mvc;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Clock CLOCK = Clock.systemUTC();
    private static final List<String> AUDIT = new ArrayList<>();
    private static int seq;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(SalaryConfigTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE sc_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_s' || g, 'S' || g FROM generate_series(1, 15) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_s1','api.workforce',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("sc_login", "postgres"), "sc_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        pcRepo = new JdbcPayConfigRepository(app);
        AuditRecorder rec = (ctx, facility, action, entity, details) -> AUDIT.add(ctx.tenantId() + "|" + action + "|" + entity + "|" + details);
        staff = new StaffService(tx, new JdbcWorkforceRepository(app), new OutboxWorkforceEvents(app), new JdbcIdempotencyKeys(app), CLOCK).withAudit(rec).withPayrollParameters(PayrollFixtures.port()).withPayConfig(pcRepo);
        pay = new PayConfigService(tx, pcRepo, CLOCK).withAudit(rec);
        mvc = MockMvcBuilders.standaloneSetup(new PayConfigController(pay, flags), new PayslipsController(staff, flags)).setControllerAdvice(new WorkforceProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String actor) { return new TenantContext(tenant, Set.of("*"), actor, Set.of(role), false); }
    private static TenantContext admin(String tenant) { return ctx(tenant, "admin", "u-admin"); }
    private static void as(String tenant, String role, String actor) { TenantContextHolder.set(ctx(tenant, role, actor)); }

    private static Employee employee(String tenant, String name) {
        return staff.onboard(admin(tenant), new EmployeeInput(null, name, Role.SENIOR_CLINICIAN, SystemRole.CLINICIAN, Department.CLINICAL_OPD, Contract.PERMANENT_CDI, "ONMC-1", LocalDate.of(2030, 1, 1), LocalDate.of(2024, 3, 1),
                "+237600000130", "staff@example.org", Lifecycle.ACTIVE, null, null, 21, null, null), "emp-" + tenant + "-" + (++seq));
    }

    private static TenantContext checkerOf(TenantContext maker) { return ctx(maker.tenantId(), "admin", "u-checker"); }

    /** D1090: a proposal is approved by a DIFFERENT person before it counts. Returns what an old direct write returned. */
    private static PayConfigService.Upserted<Config> putApproved(TenantContext a, String employeeId, ConfigInput in) {
        var r = pay.upsert(a, employeeId, in);
        if (!r.created()) return new PayConfigService.Upserted<>(tx.execute(a, () -> pcRepo.latestAtDate(a.tenantId(), employeeId, in.effectiveFrom())).orElse(null), false);
        var done = pay.approve(checkerOf(a), r.value().id(), null);
        return new PayConfigService.Upserted<>(tx.execute(a, () -> pcRepo.history(a.tenantId(), employeeId)).stream().filter(c -> c.id().equals(done.appliedRef())).findFirst().orElseThrow(), true);
    }

    private static PayConfigService.Upserted<Scale> putScaleApproved(TenantContext a, String grade, ScaleInput in) {
        var r = pay.upsertScale(a, grade, in);
        if (!r.created()) return new PayConfigService.Upserted<>(null, false);
        var done = pay.approve(checkerOf(a), r.value().id(), null);
        return new PayConfigService.Upserted<>(tx.execute(a, () -> pcRepo.scales(a.tenantId(), null, true)).stream().filter(x -> x.id().equals(done.appliedRef())).findFirst().orElseThrow(), true);
    }

    private static void approveAll(TenantContext a) {
        for (var c : pay.changes(a, "draft", 200)) pay.approve(checkerOf(a), c.id(), null);
    }

    private static Components base(long base) { return new Components(null, base, 0, 0, 0, 0, 0, 0, 0); }
    private static Components full(long base) { return new Components(null, base, 20_000, 15_000, 30_000, 1_000, 2_000, 3_000, 500); }
    private static ConfigInput cfg(String from, Components c) { return new ConfigInput(LocalDate.parse(from), c, null, null); }
    private static LocalDate d(String s) { return LocalDate.parse(s); }

    private static WorkforceException fail(Runnable r) {
        try { r.run(); } catch (WorkforceException e) { return e; }
        throw new AssertionError("expected WorkforceException");
    }

    private static int count(TenantContext c, String sql) { return tx.execute(c, () -> app.queryForObject(sql, Integer.class)); }

    private static ResultActions call(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder r, String body) throws Exception {
        return mvc.perform(r.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    // ------------------------------------------------------------------------------------------------------------------------ domain
    @Test
    void componentValidationRefusesNegativeHugeAndEmptyConfigurationsAndNormalisesGrades() {
        assertThatThrownBy(() -> new Components(null, null, 0, 0, 0, 0, 0, 0, 0)).isInstanceOf(PayConfig.PayValidationException.class).hasMessageContaining("grade or a base salary");
        assertThatThrownBy(() -> base(-1)).isInstanceOf(PayConfig.PayValidationException.class);
        assertThatThrownBy(() -> new Components(null, 1L, -5, 0, 0, 0, 0, 0, 0)).isInstanceOf(PayConfig.PayValidationException.class);
        assertThatThrownBy(() -> base(PayConfig.MAX_XAF + 1)).isInstanceOf(PayConfig.PayValidationException.class);
        assertThatThrownBy(() -> new Components("bad grade!", null, 0, 0, 0, 0, 0, 0, 0)).isInstanceOf(PayConfig.PayValidationException.class);
        assertThat(new Components(" g-1 ", null, 0, 0, 0, 0, 0, 0, 0).gradeCode()).isEqualTo("G-1");
        assertThat(new Components("  ", 10L, 0, 0, 0, 0, 0, 0, 0).gradeCode()).isNull();
    }

    // ------------------------------------------------------------------------------------------------------------------------ versions and effective dates
    @Test
    void historyIsInsertOnlyVersionedAndTheVersionInForceIsTheLatestEffectiveOnTheDate() {
        var a = admin("ten_s2");
        var e = employee("ten_s2", "Versioned Person");
        assertThat(pay.get(a, e.id(), d("2026-03-01")).current().config()).isNull();                       // nothing is defaulted
        var v1 = putApproved(a, e.id(), cfg("2026-01-01", full(300_000)));
        assertThat(v1.created()).isTrue();
        assertThat(v1.value().versionNo()).isEqualTo(1);
        var v2 = putApproved(a, e.id(), cfg("2026-07-01", full(350_000)));
        assertThat(v2.value().versionNo()).isEqualTo(2);
        assertThat(pay.get(a, e.id(), d("2025-12-31")).current().config()).isNull();                       // before the first effective date
        assertThat(pay.get(a, e.id(), d("2026-06-30")).current().baseXaf()).isEqualTo(300_000L);
        assertThat(pay.get(a, e.id(), d("2026-07-01")).current().baseXaf()).isEqualTo(350_000L);          // the day it takes effect
        assertThat(pay.get(a, e.id(), d("2030-01-01")).current().baseXaf()).isEqualTo(350_000L);
        // a correction for the SAME date is a new version that supersedes, never an edit
        var v3 = putApproved(a, e.id(), cfg("2026-07-01", full(360_000)));
        assertThat(v3.value().versionNo()).isEqualTo(3);
        assertThat(pay.get(a, e.id(), d("2026-07-15")).current().baseXaf()).isEqualTo(360_000L);
        assertThat(pay.get(a, e.id(), d("2026-07-15")).history()).extracting(c -> c.versionNo()).containsExactly(3, 2, 1);
        assertThat(pay.get(a, e.id(), d("2026-07-15")).history().get(2).c().baseSalaryXaf()).isEqualTo(300_000L);   // the first version is untouched
        // the same values again are a no-op (idempotent), not a new version
        var again = putApproved(a, e.id(), cfg("2026-07-01", full(360_000)));
        assertThat(again.created()).isFalse();
        assertThat(again.value().id()).isEqualTo(v3.value().id());
        assertThat(count(a, "select count(*) from workforce.employee_pay_config where employee_id = '" + e.id() + "'")).isEqualTo(3);
        // optimistic concurrency
        assertThat(fail(() -> putApproved(a, e.id(), new ConfigInput(d("2026-09-01"), base(1), null, 1L))).kind()).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(putApproved(a, e.id(), new ConfigInput(d("2026-09-01"), base(370_000), null, 3L)).value().versionNo()).isEqualTo(4);
        // history cannot be rewritten or erased even by the application role
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update workforce.employee_pay_config set base_salary_xaf = 1"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("delete from workforce.employee_pay_config"))).isInstanceOf(Exception.class);
        // audited per change (ids, versions and dates; never amounts)
        assertThat(AUDIT).anyMatch(x -> x.startsWith("ten_s2|UPDATE_STAFF|" + e.id() + "|Approved pay configuration version 4"));
        assertThat(AUDIT.stream().filter(x -> x.startsWith("ten_s2|UPDATE_STAFF|" + e.id())).count()).isEqualTo(4);
        assertThat(AUDIT).noneMatch(x -> x.contains("360000") || x.contains("300000"));
    }

    @Test
    void gradesGiveTheBaseFromTheScaleInForceOnTheFirstDayOfThePeriodAndUnknownGradesAreRefused() {
        var a = admin("ten_s3");
        var e = employee("ten_s3", "Graded Person");
        assertThat(fail(() -> putApproved(a, e.id(), cfg("2026-01-01", new Components("G1", null, 0, 0, 0, 0, 0, 0, 0)))).kind()).isEqualTo(Kind.INVALID);   // no such grade yet: nothing is invented
        assertThat(pay.scales(a, null, false)).isEmpty();
        putScaleApproved(a, "g1", new ScaleInput("Grade one", d("2026-01-01"), 250_000, 0L));
        assertThat(fail(() -> putApproved(a, e.id(), cfg("2025-06-01", new Components("G1", null, 0, 0, 0, 0, 0, 0, 0)))).kind()).isEqualTo(Kind.INVALID);   // scale not yet in force on that date
        putApproved(a, e.id(), cfg("2026-01-01", new Components("G1", null, 10_000, 0, 0, 0, 0, 0, 0)));
        var p3 = pay.get(a, e.id(), d("2026-03-01")).current();
        assertThat(p3.baseXaf()).isEqualTo(250_000L);
        assertThat(p3.config().c().baseSalaryXaf()).isNull();                                               // stored as a grade, resolved on read
        putScaleApproved(a, "G1", new ScaleInput("Grade one", d("2026-06-01"), 280_000, 1L));
        assertThat(pay.get(a, e.id(), d("2026-05-31")).current().baseXaf()).isEqualTo(250_000L);
        assertThat(pay.get(a, e.id(), d("2026-06-01")).current().baseXaf()).isEqualTo(280_000L);           // the scale change follows the grade
        assertThat(pay.scales(a, d("2026-07-01"), false)).hasSize(1).first().extracting(s -> s.baseSalaryXaf()).isEqualTo(280_000L);
        assertThat(pay.scales(a, null, true)).hasSize(2);                                                    // history keeps both
        assertThat(fail(() -> putScaleApproved(a, "G1", new ScaleInput(null, d("2026-08-01"), 1, 1L))).kind()).isEqualTo(Kind.VERSION_CONFLICT);   // stale: latest is 2
        assertThat(putScaleApproved(a, "G1", new ScaleInput("Grade one", d("2026-06-01"), 280_000, null)).created()).isFalse();   // identical: idempotent
        // an explicit base overrides the grade
        putApproved(a, e.id(), cfg("2026-09-01", new Components("G1", 400_000L, 0, 0, 0, 0, 0, 0, 0)));
        assertThat(pay.get(a, e.id(), d("2026-09-15")).current().baseXaf()).isEqualTo(400_000L);
        assertThat(fail(() -> putApproved(a, e.id(), cfg("2026-10-01", new Components("NOPE", 1L, 0, 0, 0, 0, 0, 0, 0)))).kind()).isEqualTo(Kind.INVALID);
    }

    // ------------------------------------------------------------------------------------------------------------------------ payslips
    @Test
    void twoClinicsPayTheSameGradeDifferentSalariesAndEachPayslipRecordsItsSource() {
        var a = admin("ten_s4");
        var b = admin("ten_s5");
        var ea = employee("ten_s4", "Nurse At Clinic A");
        var eb = employee("ten_s5", "Nurse At Clinic B");
        putScaleApproved(a, "NURSE", new ScaleInput("Nurse", d("2026-01-01"), 210_000, null));
        putScaleApproved(b, "NURSE", new ScaleInput("Nurse", d("2026-01-01"), 260_000, null));
        putApproved(a, ea.id(), cfg("2026-01-01", new Components("NURSE", null, 10_000, 0, 0, 0, 7_000, 0, 0)));
        putApproved(b, eb.id(), cfg("2026-01-01", new Components("NURSE", null, 0, 5_000, 0, 0, 0, 0, 0)));
        var pa = staff.generateFromConfig(a, new PayslipRequestInput(ea.id(), "2026-11", "Bank Transfer"), "pa");
        var pb = staff.generateFromConfig(b, new PayslipRequestInput(eb.id(), "2026-11", "Bank Transfer"), "pb");
        assertThat(pa.baseSalaryXaf()).isEqualTo(210_000);
        assertThat(pb.baseSalaryXaf()).isEqualTo(260_000);
        assertThat(pa.onCallAllowanceXaf()).isEqualTo(10_000);
        assertThat(pb.clinicalRiskAllowanceXaf()).isEqualTo(5_000);
        assertThat(pa.calc().grossSalaryXaf()).isEqualTo(220_000);
        assertThat(pb.calc().grossSalaryXaf()).isEqualTo(265_000);
        assertThat(pa.calc().netPayableXaf()).isNotEqualTo(pb.calc().netPayableXaf());
        assertThat(staff.generateFromConfig(a, new PayslipRequestInput(ea.id(), "2026-11", "Bank Transfer"), "pa").id()).isEqualTo(pa.id());   // idempotent replay
        var src = staff.paySource(a, pa.id()).orElseThrow();
        assertThat(src.payConfigVersion()).isEqualTo(1);
        assertThat(src.gradeCode()).isEqualTo("NURSE");
        assertThat(src.baseFromScale()).isTrue();
        assertThat(src.statutorySetId()).isEqualTo(PayrollFixtures.ported().setId());
        assertThat(src.bonusXaf()).isEqualTo(7_000);                                                           // recorded with the source, not part of the statutory calculation (D838)
        assertThat(count(a, "select count(*) from workforce.payslip_pay_source")).isEqualTo(1);
        assertThat(count(b, "select count(*) from workforce.payslip")).isEqualTo(1);
        assertThat(fail(() -> staff.paySource(b, pa.id())).kind()).isEqualTo(Kind.NOT_FOUND);                    // another clinic's payslip does not exist for B
    }

    @Test
    void payslipFailsClosedWhenNothingOrNoBaseIsConfiguredAndWritesNothing() {
        var a = admin("ten_s6");
        var e = employee("ten_s6", "Unconfigured Person");
        var ex = fail(() -> staff.generateFromConfig(a, new PayslipRequestInput(e.id(), "2026-11", "Cash"), "f1"));
        assertThat(ex.kind()).isEqualTo(Kind.PAY_NOT_CONFIGURED);
        putApproved(a, e.id(), cfg("2027-01-01", base(100_000)));                                              // configured, but only from a later date
        assertThat(fail(() -> staff.generateFromConfig(a, new PayslipRequestInput(e.id(), "2026-11", "Cash"), "f2")).kind()).isEqualTo(Kind.PAY_NOT_CONFIGURED);
        assertThat(fail(() -> staff.generateFromConfig(a, new PayslipRequestInput(e.id(), "2026-13", "Cash"), "f3")).kind()).isEqualTo(Kind.INVALID);
        assertThat(count(a, "select count(*) from workforce.payslip")).isZero();
        assertThat(count(a, "select count(*) from workforce.sequence_counter where name = 'payslip'")).isZero();   // no number was consumed
        // in force on the first day of the period: a config effective on the 1st applies to that month
        var p = staff.generateFromConfig(a, new PayslipRequestInput(e.id(), "2027-01", "Cash"), "f4");
        assertThat(p.baseSalaryXaf()).isEqualTo(100_000);
        // no payment method anywhere: refused; a default in the pay period settings fills it
        var e2 = employee("ten_s6", "Second Person");
        putApproved(a, e2.id(), cfg("2026-01-01", base(150_000)));
        assertThat(fail(() -> staff.generateFromConfig(a, new PayslipRequestInput(e2.id(), "2026-11", null), "f5")).kind()).isEqualTo(Kind.INVALID);
        pay.saveSettings(a, new PayConfigService.SettingsInput(25, "  Mobile Money  ", 0L));
        assertThat(staff.generateFromConfig(a, new PayslipRequestInput(e2.id(), "2026-11", null), "f6").paymentMethod()).isEqualTo("Mobile Money");
    }

    @Test
    void aGeneratedPayslipIsUnchangedWhenThePayConfigurationIsEditedLater() {
        var a = admin("ten_s7");
        var e = employee("ten_s7", "Stable Person");
        putApproved(a, e.id(), cfg("2026-01-01", full(300_000)));
        var p = staff.generateFromConfig(a, new PayslipRequestInput(e.id(), "2026-11", "Bank"), "s1");
        double net = p.calc().netPayableXaf(), gross = p.calc().grossSalaryXaf();
        putApproved(a, e.id(), cfg("2026-01-01", full(999_000)));                                              // a correction of the SAME effective date, much higher
        putApproved(a, e.id(), cfg("2026-11-01", full(888_000)));
        var reread = staff.getPayslip(a, p.id());
        assertThat(reread.baseSalaryXaf()).isEqualTo(300_000);
        assertThat(reread.calc().grossSalaryXaf()).isEqualTo(gross);
        assertThat(reread.calc().netPayableXaf()).isEqualTo(net);
        assertThat(staff.paySource(a, p.id()).orElseThrow().payConfigVersion()).isEqualTo(1);                // still says which version it used
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update workforce.payslip set base_salary_xaf = 1 where id = ?", p.id()))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update workforce.payslip_pay_source set pay_config_version = 9"))).isInstanceOf(Exception.class);
        // the next month uses the newest version in force
        assertThat(staff.generateFromConfig(a, new PayslipRequestInput(e.id(), "2026-12", "Bank"), "s2").baseSalaryXaf()).isEqualTo(888_000);
    }

    // ------------------------------------------------------------------------------------------------------------------------ isolation and roles
    @Test
    void tenantsNeverSeeEachOthersSalariesAndOnlyAdminAndPayrollWrite() {
        var a = admin("ten_s8");
        var e = employee("ten_s8", "Isolated Person");
        putScaleApproved(a, "ZZ", new ScaleInput(null, d("2026-01-01"), 123_000, null));
        putApproved(a, e.id(), cfg("2026-01-01", base(456_000)));
        var other = admin("ten_s9");
        assertThat(fail(() -> pay.get(other, e.id(), null)).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> putApproved(other, e.id(), cfg("2026-01-01", base(1)))).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(pay.scales(other, null, true)).isEmpty();
        assertThat(pay.list(other, null)).isEmpty();
        assertThat(pay.readiness(other, null).employees()).isZero();
        assertThat(count(other, "select count(*) from workforce.employee_pay_config")).isZero();
        assertThat(count(other, "select count(*) from workforce.pay_scale")).isZero();
        assertThat(pay.importCsv(other, "employeeNumber,effectiveFrom,baseSalaryXaf\n" + e.employeeNumber() + ",2026-01-01,1\n", true).rejects()).extracting(r -> r.reason()).anyMatch(r -> r.contains("unknown employeeNumber"));
        assertThatThrownBy(() -> tx.execute(other, () -> app.update("insert into workforce.pay_scale (tenant_id, id, grade_code, effective_from, base_salary_xaf, version_no, created_at, created_by) values ('ten_s8','x','Q',now(),1,1,now(),'x')"))).isInstanceOf(Exception.class);
        for (String role : List.of("clinician", "pharmacist", "cashier", "triage_nurse", "lab_technician", "radiographer", "patient", "saas_admin", "research_officer", "fhir_partner")) {
            var c = ctx("ten_s8", role, "u-" + role);
            assertThat(fail(() -> putApproved(c, e.id(), cfg("2026-02-01", base(1)))).kind()).as(role).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> pay.get(c, e.id(), null)).kind()).as(role).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> pay.scales(c, null, false)).kind()).as(role).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> pay.importCsv(c, "garbage", false)).kind()).as(role).isEqualTo(Kind.FORBIDDEN);   // role before the csv is looked at
        }
        var hr = ctx("ten_s8", "hr_payroll", "u-hr");
        assertThat(putApproved(hr, e.id(), cfg("2026-03-01", base(470_000))).value().createdBy()).isEqualTo("u-hr");
        assertThat(fail(() -> staff.getPayslip(hr, "x")).kind()).isEqualTo(Kind.NOT_FOUND);                       // hr_payroll now reads payslips (owner task); unknown id
        assertThat(fail(() -> staff.approve(hr, "x", 1, "k")).kind()).isEqualTo(Kind.FORBIDDEN);                  // approval and payment: admin or accountant (maker-checker), never HR
        assertThat(fail(() -> staff.markPaid(hr, "x", 1, "k")).kind()).isEqualTo(Kind.FORBIDDEN);
    }

    @Test
    void anEmployeeReadsOnlyTheirOwnRecordThroughTheirLoginLink() {
        var a = admin("ten_s10");
        var mine = employee("ten_s10", "Mine");
        var theirs = employee("ten_s10", "Theirs");
        putApproved(a, mine.id(), cfg("2026-01-01", base(111_000)));
        putApproved(a, theirs.id(), cfg("2026-01-01", base(222_000)));
        var me = ctx("ten_s10", "clinician", "sub-mine");
        assertThat(fail(() -> pay.me(me, null)).kind()).isEqualTo(Kind.NOT_FOUND);                                // not linked: nothing
        pay.link(a, mine.id(), "sub-mine");
        assertThat(pay.me(me, null).current().baseXaf()).isEqualTo(111_000L);
        assertThat(pay.me(me, null).employee().id()).isEqualTo(mine.id());
        assertThat(fail(() -> pay.get(me, theirs.id(), null)).kind()).isEqualTo(Kind.FORBIDDEN);                  // no way to read a colleague
        assertThat(fail(() -> pay.link(me, theirs.id(), "sub-mine")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> pay.link(a, theirs.id(), "sub-mine")).kind()).isEqualTo(Kind.INVALID);              // one login, one employee
        assertThat(fail(() -> pay.me(ctx("ten_s10", "patient", "sub-mine"), null)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> pay.me(admin("ten_s11"), null)).kind()).isEqualTo(Kind.NOT_FOUND);                  // another tenant: the link is invisible
    }

    // ------------------------------------------------------------------------------------------------------------------------ readiness and CSV
    @Test
    void readinessListsEmployeesWithNoPayConfigurationAndTurnsReadyWhenAllAreConfigured() {
        var a = admin("ten_s12");
        assertThat(pay.readiness(a, null).ready()).isFalse();                                                     // nobody on file yet
        var e1 = employee("ten_s12", "Ready One");
        var e2 = employee("ten_s12", "Ready Two");
        var r0 = pay.readiness(a, d("2026-06-01"));
        assertThat(r0.employees()).isEqualTo(2);
        assertThat(r0.unconfigured()).isEqualTo(2);
        assertThat(r0.gaps()).extracting(g -> g.reason()).containsOnly("NO_PAY_CONFIGURATION");
        assertThat(r0.gradesDefined()).isZero();
        assertThat(r0.periodSettingsConfigured()).isFalse();
        putApproved(a, e1.id(), cfg("2026-01-01", base(100_000)));
        putApproved(a, e2.id(), cfg("2026-08-01", base(100_000)));
        var r1 = pay.readiness(a, d("2026-06-01"));
        assertThat(r1.configured()).isEqualTo(1);
        assertThat(r1.gaps()).extracting(g -> g.employeeId()).containsExactly(e2.id());                           // configured, but not yet in force on that date
        var r2 = pay.readiness(a, d("2026-09-01"));
        assertThat(r2.ready()).isTrue();
        assertThat(r2.gaps()).isEmpty();
        staff.offboard(a, e2.id());
        assertThat(pay.readiness(a, d("2026-06-01")).employees()).isEqualTo(1);                                    // leavers are not counted
    }

    @Test
    void csvDryRunReportsEveryRowWritesNothingAndApplyIsAllOrNothingAndIdempotent() {
        var a = admin("ten_s11");
        var e1 = employee("ten_s11", "Csv One");
        var e2 = employee("ten_s11", "=Formula Name");
        var e3 = employee("ten_s11", "Csv Three");
        putScaleApproved(a, "CSVG", new ScaleInput("Csv grade", d("2026-01-01"), 180_000, null));
        String exported = pay.exportCsv(a, d("2026-06-01"));
        assertThat(exported).startsWith(PayConfigService.EXPORT_HEADER + "\r\n");
        assertThat(exported).contains(e1.employeeNumber() + ",Csv One,,,,").contains(" =Formula Name");          // blank where unconfigured; formula neutralised
        assertThat(AUDIT).anyMatch(x -> x.startsWith("ten_s11|EXPORT_DATA|pay-configuration"));
        String head = "employeeNumber,fullName,effectiveFrom,gradeCode,baseSalaryXaf,onCallAllowanceXaf,bonusXaf,note\n";
        String bad = head
                + e1.employeeNumber() + ",x,2026-01-01,,300000,10000,5000,first\n"
                + e2.employeeNumber() + ",x,2026-01-01,CSVG,,,,\n"
                + e3.employeeNumber() + ",x,2026-01-01,,12.5,,,\n"                      // decimals
                + "EMP-0000-999,x,2026-01-01,,1,,,\n"                                     // unknown employee
                + e1.employeeNumber() + ",x,2026-01-01,,1,,,\n"                           // duplicate employee + date in file
                + e2.employeeNumber() + ",x,not-a-date,,1,,,\n"
                + e3.employeeNumber() + ",x,2026-02-01,NOPE,,,,\n"                        // unknown grade
                + e3.employeeNumber() + ",x,,,,,,\n";                                     // not filled in: skipped
        var dry = pay.importCsv(a, bad, true);
        assertThat(dry.dryRun()).isTrue();
        assertThat(dry.created()).isEqualTo(2);
        assertThat(dry.rejected()).isEqualTo(5);
        assertThat(dry.skipped()).isEqualTo(1);
        assertThat(dry.rejects()).extracting(r -> r.row()).containsExactly(3, 4, 5, 6, 7);
        assertThat(dry.rejects().get(0).reason()).contains("whole number");
        assertThat(dry.rejects().get(1).reason()).contains("unknown employeeNumber");
        assertThat(dry.rejects().get(2).reason()).contains("twice");
        assertThat(dry.rejects().get(3).reason()).contains("yyyy-MM-dd");
        assertThat(dry.rejects().get(4).reason()).contains("no approved scale amount");
        assertThat(count(a, "select count(*) from workforce.employee_pay_config where employee_id in ('" + e1.id() + "','" + e2.id() + "','" + e3.id() + "')")).isZero();   // dry run wrote nothing
        // apply of a file with bad rows: nothing at all is written, not even the good rows
        var ex = fail(() -> pay.importCsv(a, bad, false));
        assertThat(ex.kind()).isEqualTo(Kind.INVALID);
        assertThat(ex.getMessage()).contains("5 row(s) rejected, nothing was imported");
        assertThat(count(a, "select count(*) from workforce.employee_pay_config where employee_id in ('" + e1.id() + "','" + e2.id() + "','" + e3.id() + "')")).isZero();
        int auditBefore = AUDIT.size();   // (the test recorder is not transactional: a real one rolls back with the import)
        // a clean file applies, then replays as unchanged (idempotent)
        String good = head + e1.employeeNumber() + ",x,2026-01-01,,300000,10000,5000,first\n" + e2.employeeNumber() + ",x,2026-01-01,CSVG,,,,\n";
        var applied = pay.importCsv(a, good, false);
        assertThat(applied.created()).isEqualTo(2);
        assertThat(applied.rejected()).isZero();
        assertThat(count(a, "select count(*) from workforce.employee_pay_config where employee_id in ('" + e1.id() + "','" + e2.id() + "')")).isZero();   // D1090: the import only PROPOSES
        assertThat(count(a, "select count(*) from workforce.pay_change where tenant_id = 'ten_s11' and status = 'draft' and kind = 'config'")).isEqualTo(2);
        assertThat(AUDIT.stream().skip(auditBefore).filter(x -> x.contains("|UPDATE_STAFF|")).count()).isEqualTo(2);   // one audit entry per change
        assertThat(AUDIT).anyMatch(x -> x.startsWith("ten_s11|IMPORT_DATA|pay-configuration"));
        var replay = pay.importCsv(a, good, false);
        assertThat(replay.created()).isZero();
        assertThat(replay.unchanged()).isEqualTo(2);
        approveAll(a);
        assertThat(count(a, "select count(*) from workforce.employee_pay_config where employee_id in ('" + e1.id() + "','" + e2.id() + "')")).isEqualTo(2);
        assertThat(pay.get(a, e1.id(), d("2026-06-01")).current().config().c().bonusXaf()).isEqualTo(5_000);
        assertThat(pay.get(a, e2.id(), d("2026-06-01")).current().baseXaf()).isEqualTo(180_000L);
        // export then import round trips as unchanged
        String again = pay.exportCsv(a, d("2026-06-01"));
        var roundTrip = pay.importCsv(a, again, false);
        assertThat(roundTrip.created()).isZero();
        assertThat(roundTrip.unchanged()).isEqualTo(2);
        assertThat(roundTrip.skipped()).isEqualTo(1);                                                              // e3 is still unconfigured
        // shape errors
        assertThat(fail(() -> pay.importCsv(a, "foo,bar\n1,2\n", true)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> pay.importCsv(a, " ", true)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> pay.importCsv(a, head, true)).kind()).isEqualTo(Kind.INVALID);                      // nothing to import
    }

    // ------------------------------------------------------------------------------------------------------------------------ HTTP: role before body, flag, shapes
    @Test
    void theRoleIsCheckedBeforeTheBodyAndTheFlagBeforeTheRole() throws Exception {
        as("ten_s1", "admin", "u-http");
        var e = employee("ten_s1", "Http Person");
        String url = "/api/v1/workforce/pay-configurations/employees/" + e.id();
        for (String role : List.of("clinician", "cashier", "patient", "saas_admin", "research_officer", "radiographer")) {
            as("ten_s1", role, "u-" + role);
            call(put(url), "{ this is not json").andExpect(status().isForbidden());                               // malformed body, wrong role: 403
            call(put(url), "{\"effectiveFrom\":\"nope\",\"baseSalaryXaf\":-5}").andExpect(status().isForbidden());   // invalid values, wrong role: 403
            call(post("/api/v1/workforce/pay-configurations/import"), "").andExpect(status().isForbidden());
            call(put("/api/v1/workforce/pay-scales/G1"), "[]").andExpect(status().isForbidden());
            call(put("/api/v1/workforce/pay-period-settings"), "{\"payDayOfMonth\":99}").andExpect(status().isForbidden());
            call(put(url + "/login-link"), "{}").andExpect(status().isForbidden());
            mvc.perform(get(url)).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/workforce/pay-configurations/readiness")).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/workforce/pay-configurations/export")).andExpect(status().isForbidden());
        }
        as("ten_s1", "hr_payroll", "u-hr-http");                                                                   // the right role reaches validation
        call(put(url), "{ this is not json").andExpect(status().isBadRequest());
        call(put(url), "{\"effectiveFrom\":\"nope\",\"baseSalaryXaf\":100}").andExpect(status().isBadRequest());
        call(put(url), "{\"effectiveFrom\":\"2026-01-01\",\"baseSalaryXaf\":1.5}").andExpect(status().isBadRequest());
        call(put(url), "{\"effectiveFrom\":\"2026-01-01\",\"baseSalaryXaf\":-5}").andExpect(status().isBadRequest());
        call(put(url), "{\"effectiveFrom\":\"2026-01-01\"}").andExpect(status().isBadRequest());                  // neither grade nor base
        call(put("/api/v1/workforce/pay-period-settings"), "{\"payDayOfMonth\":99}").andExpect(status().isBadRequest());
        JsonNode saved = JSON.readTree(call(put(url), "{\"effectiveFrom\":\"2026-01-01\",\"baseSalaryXaf\":210000,\"onCallAllowanceXaf\":5000,\"note\":\"n\",\"expectedVersion\":0}").andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString());
        assertThat(saved.get("created").asBoolean()).isTrue();
        assertThat(saved.get("change").get("status").asString()).isEqualTo("draft");
        assertThat(saved.get("change").get("proposed").get("baseSalaryXaf").asLong()).isEqualTo(210_000);
        assertThat(JSON.readTree(mvc.perform(get(url).param("asOf", "2026-06-01")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("history")).isEmpty();   // a draft is not pay
        pay.approve(ctx("ten_s1", "admin", "u-checker"), saved.get("change").get("id").asString(), null);
        call(put(url), "{\"effectiveFrom\":\"2026-02-01\",\"baseSalaryXaf\":1,\"expectedVersion\":0}").andExpect(status().isConflict());
        JsonNode view = JSON.readTree(mvc.perform(get(url).param("asOf", "2026-06-01")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(view.get("current").get("resolvedBaseSalaryXaf").asLong()).isEqualTo(210_000);
        assertThat(view.get("history")).hasSize(1);
        JsonNode list = JSON.readTree(mvc.perform(get("/api/v1/workforce/pay-configurations")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(list.get("items").size()).isGreaterThan(0);
        // the payslip request takes no figures; the response is the draft computed from the configuration
        as("ten_s1", "admin", "u-http");
        JsonNode slip = JSON.readTree(mvc.perform(post("/api/v1/workforce/payslips").contentType(MediaType.APPLICATION_JSON).header("Idempotency-Key", "http-1")
                .content("{\"employeeId\":\"" + e.id() + "\",\"periodMonth\":\"2026-11\",\"paymentMethod\":\"Bank\",\"baseSalaryXaf\":99999999}")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        assertThat(slip.get("baseSalaryXaf").asLong()).isEqualTo(210_000);                                         // the figure sent in the body is ignored
        assertThat(slip.get("onCallAllowanceXaf").asLong()).isEqualTo(5_000);
        JsonNode source = JSON.readTree(mvc.perform(get("/api/v1/workforce/payslips/" + slip.get("id").asString() + "/pay-source")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(source.get("payConfigVersion").asInt()).isEqualTo(1);
        assertThat(source.get("statutorySetId").asLong()).isEqualTo(1);
        // no pay configuration: 422 problem detail
        var nobody = employee("ten_s1", "No Config Http");
        mvc.perform(post("/api/v1/workforce/payslips").contentType(MediaType.APPLICATION_JSON).header("Idempotency-Key", "http-2")
                .content("{\"employeeId\":\"" + nobody.id() + "\",\"periodMonth\":\"2026-11\",\"paymentMethod\":\"Bank\"}")).andExpect(status().isUnprocessableEntity());
        // flag off for another tenant: 404 even for the right role
        as("ten_s2", "admin", "u-flagoff");
        mvc.perform(get("/api/v1/workforce/pay-configurations/readiness")).andExpect(status().isNotFound());
        call(put(url), "{ not json").andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------------------------------------------------------------ maker-checker (D1090-D1099)
    @Test
    void aPayProposalNeedsASecondPersonAndUnapprovedPayNeverReachesAPayslip() {
        var maker = admin("ten_s12");
        var checker = checkerOf(maker);
        var e = employee("ten_s12", "Approval Case");
        var proposed = pay.upsert(maker, e.id(), cfg("2026-01-01", base(310_000)));
        assertThat(proposed.created()).isTrue();
        assertThat(proposed.value().status()).isEqualTo("draft");
        assertThat(pay.upsert(maker, e.id(), cfg("2026-01-01", base(310_000))).created()).isFalse();             // an identical proposal is not duplicated
        // proposed, not approved: nothing is in force, readiness still reports the gap, the payslip fails closed (422)
        assertThat(pay.get(maker, e.id(), d("2026-06-01")).current().config()).isNull();
        assertThat(pay.readiness(maker, d("2026-06-01")).gaps()).extracting(g -> g.employeeId()).contains(e.id());
        var gen = fail(() -> staff.generateFromConfig(maker, new PayslipRequestInput(e.id(), "2026-06", "Cash"), "ps-" + (++seq)));
        assertThat(gen.kind()).isEqualTo(Kind.PAY_NOT_CONFIGURED);
        assertThat(gen.getMessage()).contains("APPROVED");
        // the proposer cannot decide, at the service and at the database
        assertThat(fail(() -> pay.approve(maker, proposed.value().id(), null)).kind()).isEqualTo(Kind.SEPARATION_OF_DUTIES);
        assertThat(fail(() -> pay.reject(maker, proposed.value().id(), "x")).kind()).isEqualTo(Kind.SEPARATION_OF_DUTIES);
        assertThatThrownBy(() -> tx.execute(maker, () -> app.update("update workforce.pay_change set status = 'approved', checker = maker, decided_at = now() where id = ?", proposed.value().id()))).hasMessageContaining("maker-checker");
        assertThatThrownBy(() -> tx.execute(maker, () -> app.update("update workforce.pay_change set payload = '{}'::jsonb where id = ?", proposed.value().id()))).isInstanceOf(org.springframework.dao.DataAccessException.class);   // the application role has no UPDATE on the proposal itself
        // a rejection needs a reason and changes nothing
        assertThat(fail(() -> pay.reject(checker, proposed.value().id(), " ")).kind()).isEqualTo(Kind.INVALID);
        assertThat(pay.reject(checker, proposed.value().id(), "wrong figure").status()).isEqualTo("rejected");
        assertThat(count(maker, "select count(*) from workforce.employee_pay_config where employee_id = '" + e.id() + "'")).isZero();
        assertThat(fail(() -> pay.approve(checker, proposed.value().id(), null)).kind()).isEqualTo(Kind.VERSION_CONFLICT);   // a decided change is final
        // propose again, approve: now it pays, and the payslip source records the approval
        var again = pay.upsert(maker, e.id(), cfg("2026-01-01", base(310_000)));
        var done = pay.approve(checker, again.value().id(), "checked against the contract");
        assertThat(done.status()).isEqualTo("approved");
        assertThat(done.checker()).isEqualTo("u-checker");
        var slip = staff.generateFromConfig(maker, new PayslipRequestInput(e.id(), "2026-06", "Cash"), "ps-" + (++seq));
        assertThat(slip.baseSalaryXaf()).isEqualTo(310_000);
        assertThat(staff.paySource(maker, slip.id()).orElseThrow().approvalId()).isEqualTo(again.value().id());
        assertThat(AUDIT).anyMatch(x -> x.startsWith("ten_s12|UPDATE_STAFF|") && x.contains("Proposed Pay configuration"));
        assertThat(AUDIT).noneMatch(x -> x.contains("310000"));                                                      // amounts are never logged
    }

    @Test
    void theDatabaseRefusesAPayslipSourceThatPointsAtAnUnapprovedConfigurationAndLegacyVersionsPayNothing() {
        var maker = admin("ten_s13");
        var e = employee("ten_s13", "Legacy Case");
        // a version entered before approval existed (no approval id) is not in force and cannot be used by a payslip
        String legacyId = "legacy-" + (++seq);
        pg_owner().update("insert into workforce.employee_pay_config (tenant_id, id, employee_id, version_no, effective_from, base_salary_xaf, created_at, created_by) values ('ten_s13', ?, ?, 1, '2026-01-01', 400000, now(), 'old')", legacyId, e.id());
        assertThat(pay.get(maker, e.id(), d("2026-06-01")).current().config()).isNull();
        assertThat(fail(() -> staff.generateFromConfig(maker, new PayslipRequestInput(e.id(), "2026-06", "Cash"), "ps-" + (++seq))).kind()).isEqualTo(Kind.PAY_NOT_CONFIGURED);
        // the proof at the database: even a direct insert of a payslip source for it is refused
        var okSlip = approvedSlip("ten_s13", "Source Case");
        assertThatThrownBy(() -> tx.execute(maker, () -> app.update("insert into workforce.payslip_pay_source (tenant_id, payslip_id, pay_config_id, pay_config_version, pay_config_effective_from, base_from_scale, statutory_set_id, other_allowances_xaf, bonus_xaf, fixed_deductions_xaf, overtime_rate_per_hour_xaf, created_at) "
                + "select 'ten_s13', id, ?, 1, '2026-01-01', false, 1, 0, 0, 0, 0, now() from workforce.payslip where tenant_id = 'ten_s13' and id = ?", legacyId, okSlip))).hasMessageContaining("unapproved pay configuration");
        // re-proposing the same figures as the legacy row creates a draft (the legacy row never short-circuits it); once approved it pays
        var re = pay.upsert(maker, e.id(), cfg("2026-01-01", base(400_000)));
        assertThat(re.created()).isTrue();
        pay.approve(checkerOf(maker), re.value().id(), null);
        assertThat(staff.generateFromConfig(maker, new PayslipRequestInput(e.id(), "2026-06", "Cash"), "ps-" + (++seq)).baseSalaryXaf()).isEqualTo(400_000);
    }

    @Test
    void aScaleNeedsApprovalAndAGradeBasedConfigurationDoesNotPayFromAnUnapprovedScale() {
        var maker = admin("ten_s14");
        var checker = checkerOf(maker);
        var e = employee("ten_s14", "Grade Case");
        var scale = pay.upsertScale(maker, "g9", new ScaleInput("Grade nine", d("2026-01-01"), 250_000, null));
        assertThat(scale.created()).isTrue();
        // a configuration may be PROPOSED against a grade whose scale is waiting, but cannot be approved before the scale is
        var cfgChange = pay.upsert(maker, e.id(), cfg("2026-01-01", new Components("G9", null, 0, 0, 0, 0, 0, 0, 0)));
        assertThat(cfgChange.created()).isTrue();
        assertThat(fail(() -> pay.approve(checker, cfgChange.value().id(), null)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> staff.generateFromConfig(maker, new PayslipRequestInput(e.id(), "2026-06", "Cash"), "ps-" + (++seq))).kind()).isEqualTo(Kind.PAY_NOT_CONFIGURED);
        assertThat(pay.scales(maker, d("2026-06-01"), false)).isEmpty();                                           // the draft scale is not a scale in force
        pay.approve(checker, scale.value().id(), null);
        pay.approve(checker, cfgChange.value().id(), null);
        assertThat(staff.generateFromConfig(maker, new PayslipRequestInput(e.id(), "2026-06", "Cash"), "ps-" + (++seq)).baseSalaryXaf()).isEqualTo(250_000);
        // the created-by of an applied version is the PROPOSER; the approver is on the change
        assertThat(pay.scales(maker, null, true).get(0).createdBy()).isEqualTo("u-admin");
    }

    private static JdbcTemplate pg_owner() { return new JdbcTemplate(pg.getPostgresDatabase()); }

    private static String approvedSlip(String tenant, String name) {
        var a = admin(tenant);
        var emp = employee(tenant, name);
        putApproved(a, emp.id(), cfg("2026-01-01", base(120_000)));
        return staff.generateFromConfig(a, new PayslipRequestInput(emp.id(), "2026-06", "Cash"), "ps-" + (++seq)).id();
    }
}
