package com.opeshealth.workforce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import com.opeshealth.workforce.api.PayslipsController;
import com.opeshealth.workforce.api.StaffEmployeesController;
import com.opeshealth.workforce.api.WorkforceProblemAdvice;
import com.opeshealth.workforce.application.StaffService;
import com.opeshealth.workforce.application.StaffService.EmployeeInput;
import com.opeshealth.workforce.application.StaffService.PayslipInput;
import com.opeshealth.workforce.application.WorkforceException;
import com.opeshealth.workforce.application.WorkforceException.Kind;
import com.opeshealth.workforce.domain.CameroonPayroll;
import com.opeshealth.workforce.domain.Staff.*;
import com.opeshealth.workforce.infrastructure.JdbcWorkforceRepository;
import com.opeshealth.workforce.infrastructure.OutboxWorkforceEvents;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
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

/** Programme enrolments and advisories on real PostgreSQL as the NOBYPASSRLS app role: services (RLS read+write, roles, idempotency, confidentiality) and the HTTP layer. */
class StaffServiceTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
        private static StaffService svc;
        private static com.opeshealth.workforce.application.PayConfigService payCfg;
        private static MockMvc mvc;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(StaffServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE wf_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_w' || g, 'W' || g FROM generate_series(1, 10) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_w9','api.workforce',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("wf_login", "postgres"), "wf_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        var idem = new JdbcIdempotencyKeys(app);
        var repo = new JdbcWorkforceRepository(app);
        var payRepo = new com.opeshealth.workforce.infrastructure.JdbcPayConfigRepository(app);
        svc = new StaffService(tx, repo, new OutboxWorkforceEvents(app), idem, CLOCK).withPayrollParameters(PayrollFixtures.port()).withPayConfig(payRepo);
        payCfg = new com.opeshealth.workforce.application.PayConfigService(tx, payRepo, CLOCK);
        mvc = MockMvcBuilders.standaloneSetup(new StaffEmployeesController(svc, flags), new PayslipsController(svc, flags)).setControllerAdvice(new WorkforceProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String actor) { return new TenantContext(tenant, Set.of("f1"), actor, Set.of(role), false); }
    private static TenantContext admin(String tenant) { return ctx(tenant, "admin", "u-admin-1"); }
    private static void as(String tenant, String role, String actor) { TenantContextHolder.set(new TenantContext(tenant, Set.of("*"), actor, Set.of(role), false)); }

    private static EmployeeInput emp(String name, String cnps) {
        return new EmployeeInput(null, name, Role.SENIOR_CLINICIAN, SystemRole.CLINICIAN, Department.CLINICAL_OPD, Contract.PERMANENT_CDI, "ONMC-123", LocalDate.of(2030, 1, 1), LocalDate.of(2024, 3, 1), "+237600000130",
                "staff@example.org", Lifecycle.ACTIVE, "Spouse +237 1", 80, 21, "Ward A", cnps);
    }

    private static PayslipInput slip(String employeeId, String period, long base) { return new PayslipInput(employeeId, period, base, 20_000, 15_000, 30_000, "Bank Transfer (Virement)"); }

    private static WorkforceException fail(Runnable r) {
        try { r.run(); } catch (WorkforceException e) { return e; }
        throw new AssertionError("expected WorkforceException");
    }

    private static int count(TenantContext c, String sql) { return tx.execute(c, () -> app.queryForObject(sql, Integer.class)); }

    private static ResultActions send(String url, String body, String key) throws Exception {
        var r = post(url).contentType(MediaType.APPLICATION_JSON).content(body);
        if (key != null) r.header("Idempotency-Key", key);
        return mvc.perform(r);
    }

    private static JsonNode body(ResultActions a) throws Exception { return JSON.readTree(a.andReturn().getResponse().getContentAsString()); }

    @Test
    void staffLifecycleNumberingIdempotencyValidationAndOffboardingInsteadOfDeletion() {
        var a = admin("ten_w1");
        var e1 = svc.onboard(a, emp("Ada Nkeng", "CNPS-1"), "k1");
        var e2 = svc.onboard(a, emp("Bo Tabi", null), "k2");
        int y = java.time.Year.now(java.time.ZoneOffset.UTC).getValue();
        assertThat(e1.employeeNumber()).isEqualTo("EMP-" + y + "-001");
        assertThat(e2.employeeNumber()).isEqualTo("EMP-" + y + "-002");
        assertThat(svc.onboard(a, emp("Ada Nkeng", "CNPS-1"), "k1").id()).isEqualTo(e1.id());
        var upd = svc.update(a, e1.id(), emp("Ada Nkeng-Etoa", "CNPS-1"));
        assertThat(upd.fullName()).isEqualTo("Ada Nkeng-Etoa");
        assertThat(upd.employeeNumber()).isEqualTo(e1.employeeNumber());                       // never changes
        assertThat(fail(() -> svc.onboard(a, new EmployeeInput(null, "x", Role.TRIAGE_NURSE, SystemRole.CLINICIAN, Department.PHARMACY, Contract.PERMANENT_CDI, "L", null, LocalDate.now(), "p", "not-an-email", null, null, null, 0, null, null), "k3")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.onboard(a, new EmployeeInput(null, "x", Role.TRIAGE_NURSE, SystemRole.CLINICIAN, Department.PHARMACY, Contract.PERMANENT_CDI, "L", null, LocalDate.now(), "p", "a@b.cd", null, null, 150, 0, null, null), "k4")).kind()).isEqualTo(Kind.INVALID);
        assertThat(svc.list(a, Lifecycle.ACTIVE, null, "ada", null, 10).items()).hasSize(1);
        assertThat(svc.list(a, null, Department.PHARMACY, null, null, 10).items()).isEmpty();
        var gone = svc.offboard(a, e2.id());
        assertThat(gone.status()).isEqualTo(Lifecycle.OFFBOARDED);
        assertThat(fail(() -> svc.update(a, e2.id(), emp("Changed", null))).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.offboard(a, e2.id())).kind()).isEqualTo(Kind.INVALID);
        assertThat(svc.get(a, e2.id()).fullName()).isEqualTo("Bo Tabi");                       // still there
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("delete from workforce.staff_employee"))).isInstanceOf(Exception.class);
    }

    @Test
    void payslipAmountsAreExactlyTheStatutoryRuleAndPersistedAsWholeXaf() {
        var a = admin("ten_w2");
        var e = svc.onboard(a, emp("Pay Me", "CNPS-777"), "k");
        var p = svc.generate(a, slip(e.id(), "2026-11", 400_000), "g1");
        CameroonPayroll.Result r = CameroonPayroll.calculate(com.opeshealth.workforce.PayrollFixtures.ported(), 400_000, 20_000, 15_000, 30_000);
        assertThat(p.status()).isEqualTo(PayslipStatus.DRAFT);
        assertThat(p.payslipNumber()).isEqualTo("PAIE-CM-2026-11-001");
        assertThat(p.calc()).isEqualTo(r);
        assertThat(p.calc().grossSalaryXaf()).isEqualTo(465_000);
        assertThat(p.cnpsMatricule()).isEqualTo("CNPS-777");                                   // from the record, not invented
        assertThat(p.dipeDeclared()).isFalse();                                                 // not hard-coded true
        assertThat(svc.getPayslip(a, p.id()).calc()).isEqualTo(r);                              // round-trips through the database unchanged
        assertThat(svc.generate(a, slip(e.id(), "2026-11", 400_000), "g1").id()).isEqualTo(p.id());      // idempotent
        assertThat(fail(() -> svc.generate(a, slip(e.id(), "2026-11", 400_000), "g2")).kind()).isEqualTo(Kind.INVALID);   // one per month
        var e2 = svc.onboard(a, emp("Second", null), "k2");
        assertThat(svc.generate(a, slip(e2.id(), "2026-11", 100_000), "g3").payslipNumber()).isEqualTo("PAIE-CM-2026-11-002");
        assertThat(svc.generate(a, slip(e2.id(), "2026-12", 100_000), "g4").payslipNumber()).isEqualTo("PAIE-CM-2026-12-001");   // counted per month
        assertThat(svc.generate(a, slip(e.id(), "2026-12", 400_000), "g5").cnpsMatricule()).isEqualTo("CNPS-777");
        assertThat(svc.generate(a, slip(e2.id(), "2027-01", 100_000), "g6").cnpsMatricule()).isNull();                          // no matricule on record => none on the slip
        assertThat(svc.payslips(a, e.id(), null, null, null, 10).items()).hasSize(2);
        assertThat(svc.payslips(a, null, "2026-11", PayslipStatus.DRAFT, null, 10).items()).hasSize(2);
    }

    @Test
    void payslipValidationAndApprovalPathWithSeparationOfDuties() {
        var gen = ctx("ten_w3", "admin", "u-generator");
        var appr = ctx("ten_w3", "admin", "u-approver");
        var e = svc.onboard(gen, emp("Flow", "C"), "k");
        assertThat(fail(() -> svc.generate(gen, slip(e.id(), "2026-13", 1), "a")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.generate(gen, slip(e.id(), "Nov 2026", 1), "b")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.generate(gen, new PayslipInput(e.id(), "2026-11", -1, 0, 0, 0, "x"), "c")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.generate(gen, new PayslipInput(e.id(), "2026-11", 1, 0, 0, 0, " "), "d")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.generate(gen, slip("ghost", "2026-11", 1), "e")).kind()).isEqualTo(Kind.NOT_FOUND);
        var p = svc.generate(gen, slip(e.id(), "2026-11", 250_000), "g");
        assertThat(fail(() -> svc.markPaid(gen, p.id())).kind()).isEqualTo(Kind.INVALID);          // not approved yet
        assertThat(fail(() -> svc.declareDipe(gen, p.id())).kind()).isEqualTo(Kind.INVALID);       // draft cannot be declared
        assertThat(fail(() -> svc.approve(gen, p.id())).kind()).isEqualTo(Kind.INVALID);           // generator cannot approve
        var approved = svc.approve(appr, p.id());
        assertThat(approved.status()).isEqualTo(PayslipStatus.APPROVED);
        assertThat(approved.approvedByActor()).isEqualTo("u-approver");
        assertThat(fail(() -> svc.approve(appr, p.id())).kind()).isEqualTo(Kind.INVALID);
        assertThat(svc.declareDipe(appr, p.id()).dipeDeclared()).isTrue();
        assertThat(fail(() -> svc.declareDipe(appr, p.id())).kind()).isEqualTo(Kind.INVALID);
        var paid = svc.markPaid(appr, p.id());
        assertThat(paid.status()).isEqualTo(PayslipStatus.PAID);
        assertThat(paid.paidAt()).isNotNull();
        assertThat(paid.calc()).isEqualTo(p.calc());                                                // amounts never move
        assertThat(fail(() -> svc.markPaid(appr, p.id())).kind()).isEqualTo(Kind.INVALID);
        svc.offboard(gen, e.id());
        assertThat(fail(() -> svc.generate(gen, slip(e.id(), "2026-12", 1), "h")).kind()).isEqualTo(Kind.INVALID);   // leavers are not paid
    }

    @Test
    void databaseFreezesAmountsAndEnforcesSeparationOfDuties() {
        var a = admin("ten_w4");
        var e = svc.onboard(a, emp("Frozen", "C"), "k");
        var p = svc.generate(a, slip(e.id(), "2026-11", 300_000), "g");
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update workforce.payslip set net_payable_xaf = net_payable_xaf + 1000, base_salary_xaf = base_salary_xaf"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update workforce.payslip set base_salary_xaf = base_salary_xaf + 1, gross_salary_xaf = gross_salary_xaf + 1"))).isInstanceOf(Exception.class);   // trigger: amounts immutable
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update workforce.payslip set status = 'approved', approved_by_actor = generated_by_actor"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("delete from workforce.payslip"))).isInstanceOf(Exception.class);
        assertThat(svc.getPayslip(a, p.id()).calc()).isEqualTo(p.calc());
    }

    @Test
    void personnelDataIsAdminOnlyAndTenantIsolated() {
        var a = admin("ten_w5");
        var e = svc.onboard(a, emp("Private", "C"), "k");
        var p = svc.generate(a, slip(e.id(), "2026-11", 200_000), "g");
        for (String role : List.of("clinician", "saas_admin", "nurse")) {
            var other = ctx("ten_w5", role, "u-" + role);
            assertThat(fail(() -> svc.get(other, e.id())).kind()).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.list(other, null, null, null, null, 10)).kind()).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.getPayslip(other, p.id())).kind()).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.onboard(other, emp("X", null), "x-" + role)).kind()).isEqualTo(Kind.FORBIDDEN);
        }
        var otherTenant = admin("ten_w6");
        assertThat(svc.list(otherTenant, null, null, null, null, 10).items()).isEmpty();
        assertThat(svc.payslips(otherTenant, null, null, null, null, 10).items()).isEmpty();
        assertThat(fail(() -> svc.get(otherTenant, e.id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.generate(otherTenant, slip(e.id(), "2026-11", 1), "z")).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThatThrownBy(() -> tx.execute(otherTenant, () -> app.update("insert into workforce.sequence_counter (tenant_id, name, scope, next_value) values ('ten_w5','x','y',1)"))).isInstanceOf(Exception.class);
        assertThat(count(a, "select count(*) from platform.outbox_events where event_type like 'workforce.%'")).isEqualTo(2);
    }

    @Test
    void httpLayerBindsEnumsAmountsAndFlagsAndRoles() throws Exception {
        as("ten_w9", "admin", "u-admin-http");
        String emp = "{\"fullName\":\"Http Staff\",\"role\":\"Triage Nurse\",\"systemAppRole\":\"clinician\",\"department\":\"Clinical OPD\",\"contractType\":\"Fixed-Term (CDD)\",\"onmcLicenseNumber\":\"L1\",\"hireDate\":\"2025-01-01\","
                + "\"phone\":\"+237 1\",\"email\":\"h@example.org\",\"cnpsMatricule\":\"CN-9\"}";
        send("/api/v1/workforce/staff-employees", emp, null).andExpect(status().isBadRequest());
        JsonNode e = body(send("/api/v1/workforce/staff-employees", emp, "h1").andExpect(status().isCreated()));
        assertThat(e.get("employeeNumber").asString()).startsWith("EMP-");
        assertThat(e.get("status").asString()).isEqualTo("onboarding");
        send("/api/v1/workforce/staff-employees", emp.replace("Triage Nurse", "Wizard"), "h2").andExpect(status().isBadRequest());
        send("/api/v1/workforce/staff-employees", emp.replace("2025-01-01", "yesterday"), "h3").andExpect(status().isBadRequest());
        mvc.perform(put("/api/v1/workforce/staff-employees/" + e.get("id").asString()).contentType(MediaType.APPLICATION_JSON).content(emp.replace("Http Staff", "Renamed"))).andExpect(status().isOk());
        send("/api/v1/workforce/payslips", "{\"employeeId\":\"" + e.get("id").asString() + "\",\"periodMonth\":\"2026-11\",\"paymentMethod\":\"MTN MoMo Corporate\"}", "h3b").andExpect(status().isUnprocessableEntity());   // no pay configuration yet: fails closed
        var proposed = payCfg.upsert(ctx("ten_w9", "admin", "u-admin-http"), e.get("id").asString(), new com.opeshealth.workforce.application.PayConfigService.ConfigInput(LocalDate.of(2026, 1, 1),
                new com.opeshealth.workforce.domain.PayConfig.Components(null, 200_000L, 0, 0, 0, 0, 0, 0, 0), null, null));
        send("/api/v1/workforce/payslips", "{\"employeeId\":\"" + e.get("id").asString() + "\",\"periodMonth\":\"2026-11\",\"paymentMethod\":\"MTN MoMo Corporate\"}", "h3c").andExpect(status().isUnprocessableEntity());   // proposed but not approved: still no pay
        payCfg.approve(ctx("ten_w9", "admin", "u-second-admin"), proposed.value().id(), null);   // D1090: a second person approves
        JsonNode p = body(send("/api/v1/workforce/payslips", "{\"employeeId\":\"" + e.get("id").asString() + "\",\"periodMonth\":\"2026-11\",\"paymentMethod\":\"MTN MoMo Corporate\"}", "h4").andExpect(status().isCreated()));
        assertThat(p.get("grossSalaryXaf").asLong()).isEqualTo(200_000);
        assertThat(p.get("netPayableXaf").asLong()).isGreaterThan(0);
        assertThat(p.get("cnpsMatricule").asString()).isEqualTo("CN-9");
        send("/api/v1/workforce/payslips/" + p.get("id").asString() + "/approval", "", null).andExpect(status().isBadRequest());     // same actor generated it
        as("ten_w9", "admin", "u-other-admin");
        assertThat(body(send("/api/v1/workforce/payslips/" + p.get("id").asString() + "/approval", "", null).andExpect(status().isOk())).get("status").asString()).isEqualTo("approved");
        assertThat(body(send("/api/v1/workforce/payslips/" + p.get("id").asString() + "/dipe-declaration", "", null).andExpect(status().isOk())).get("dipeDeclared").asBoolean()).isTrue();
        assertThat(body(send("/api/v1/workforce/payslips/" + p.get("id").asString() + "/payment", "", null).andExpect(status().isOk())).get("status").asString()).isEqualTo("paid");
        assertThat(body(mvc.perform(get("/api/v1/workforce/payslips").param("status", "paid")).andExpect(status().isOk())).get("items")).hasSize(1);
        mvc.perform(get("/api/v1/workforce/payslips").param("status", "bogus")).andExpect(status().isBadRequest());
        as("ten_w9", "clinician", "u-clin");
        mvc.perform(get("/api/v1/workforce/staff-employees")).andExpect(status().isForbidden());
        send("/api/v1/workforce/staff-employees", "{not json", "m1").andExpect(status().isForbidden());   // role before body
        mvc.perform(put("/api/v1/workforce/staff-employees/any").contentType(MediaType.APPLICATION_JSON).content("{not json")).andExpect(status().isForbidden());
        as("ten_w9", "admin", "u-x");
        send("/api/v1/workforce/staff-employees", "{not json", "m1").andExpect(status().isBadRequest());
        as("ten_w1", "admin", "u-x");
        mvc.perform(get("/api/v1/workforce/staff-employees")).andExpect(status().isNotFound());                                       // flag off
    }
}
