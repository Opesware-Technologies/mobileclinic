package com.opeshealth.public_health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.public_health.api.StdControllers;
import com.opeshealth.public_health.api.StdProblemAdvice;
import com.opeshealth.public_health.application.StdException;
import com.opeshealth.public_health.application.StdException.Kind;
import com.opeshealth.public_health.application.StdService;
import com.opeshealth.public_health.infrastructure.JdbcStdRepository;
import com.opeshealth.public_health.infrastructure.OutboxStdEvents;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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

/** Published-standard registers on real PostgreSQL as the NOBYPASSRLS app role (own tenants ph1..ph4). */
class PublicHealthStandardsServiceTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static StdService svc;
    private static com.opeshealth.inpatient_acute.application.paediatrics.PaediatricsService paediatrics;
    private static MockMvc mvc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(PublicHealthStandardsServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE ph_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ph' || g, 'P' || g FROM generate_series(1, 4) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ph3','api.disease_surveillance',true), ('ph3','api.immunisation_cold_chain',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("ph_login", "postgres"), "ph_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        paediatrics = new com.opeshealth.inpatient_acute.application.paediatrics.PaediatricsService(tx, new com.opeshealth.inpatient_acute.infrastructure.paediatrics.JdbcPaediatricReferenceRepository(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
        svc = new StdService(tx, new JdbcStdRepository(app), new OutboxStdEvents(app), new JdbcIdempotencyKeys(app), Clock.systemUTC())
                .withImmunisationSchedule(new com.opeshealth.public_health.infrastructure.PaediatricImmunisationScheduleSource(paediatrics));
        mvc = MockMvcBuilders.standaloneSetup(new StdControllers.DiseaseSurveillance(svc, flags), new StdControllers.MalariaRegister(svc, flags), new StdControllers.Immunisation(svc, flags))
                .setControllerAdvice(new StdProblemAdvice()).build();
    }

    @AfterAll static void stop() throws Exception { pg.close(); }

    @AfterEach void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false); }

    private static StdException fail(Runnable r) {
        try { r.run(); } catch (StdException e) { return e; }
        throw new AssertionError("expected StdException");
    }

    private static StdService.Input in(String fac, String subject, String parent, Map<String, Object> data) { return new StdService.Input(fac, subject, parent, data); }

    private static Map<String, Object> measles(String onset, int age, String cls) {
        return Map.of("diseaseCode", "measles", "classification", cls, "onsetDate", onset, "ageYears", age);
    }

    @Test
    void surveillanceWeeklyAlertsRlsRolesAndIdempotency() {
        var a = ctx("ph1", "admin", "f1");
        var r = svc.create(a, "disease_surveillance", "case_report", in("f1", null, null, Map.of("diseaseCode", "cholera", "classification", "suspected", "onsetDate", "2024-03-05", "ageYears", 30)), "c1");
        assertThat(r.isoYear()).isEqualTo(2024); assertThat(r.isoWeek()).isEqualTo(10);
        assertThat(svc.create(a, "disease_surveillance", "case_report", in("f1", null, null, Map.of("diseaseCode", "cholera", "classification", "suspected", "onsetDate", "2024-03-05", "ageYears", 30)), "c1").id()).isEqualTo(r.id());
        assertThat(fail(() -> svc.create(a, "disease_surveillance", "case_report", in("f1", null, null, measles("2024-03-05", 3, "suspected")), "c1")).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        svc.create(a, "disease_surveillance", "case_report", in("f1", null, null, measles("2024-03-06", 3, "confirmed")), "c2");
        var week = svc.weekly(a, 2024, 10);
        assertThat(week.stream().filter(w -> w.diseaseCode().equals("cholera") && w.ageBand().equals("over5")).findFirst().orElseThrow().cases()).isEqualTo(1);
        assertThat(week.stream().filter(w -> w.diseaseCode().equals("measles") && w.ageBand().equals("under5")).findFirst().orElseThrow().confirmed()).isEqualTo(1);
        var alerts = svc.alerts(a, 2024, 10);
        assertThat(alerts.stream().filter(x -> x.diseaseCode().equals("cholera")).findFirst().orElseThrow().status()).isEqualTo("ALERT");   // single suspected case
        assertThat(alerts.stream().filter(x -> x.diseaseCode().equals("measles")).findFirst().orElseThrow().status()).isEqualTo("INSUFFICIENT_DATA");
        // per-tenant configurable threshold, versioned (If-Match 0 creates, then 1)
        svc.putConfig(a, "disease_surveillance", "idsr_threshold:cholera", Map.of("alertCount", 3, "epidemicCount", 6), 0);
        assertThat(svc.alerts(a, 2024, 10).stream().filter(x -> x.diseaseCode().equals("cholera")).findFirst().orElseThrow().status()).isEqualTo("NORMAL");
        assertThat(fail(() -> svc.putConfig(a, "disease_surveillance", "idsr_threshold:cholera", Map.of("alertCount", 2), 0)).kind()).isEqualTo(Kind.PRECONDITION_FAILED);
        svc.putConfig(a, "disease_surveillance", "idsr_threshold:cholera", Map.of("alertCount", 1), 1);
        assertThat(fail(() -> svc.putConfig(ctx("ph1", "clinician", "f1"), "disease_surveillance", "idsr_threshold:cholera", Map.of(), 2)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.putConfig(a, "disease_surveillance", "idsr_threshold:nope", Map.of(), 0)).kind()).isEqualTo(Kind.INVALID);
        // another tenant sees nothing; a forged tenant row is refused by RLS
        var b = ctx("ph2", "admin", "f1");
        assertThat(svc.weekly(b, 2024, 10).stream().mapToLong(w -> w.cases()).sum()).isZero();
        assertThat(fail(() -> svc.get(b, "disease_surveillance", "case_report", r.id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThatThrownBy(() -> tx.execute(b, () -> app.update("insert into public_health.phs_record (tenant_id, id, module, kind, code, event_date, iso_year, iso_week, classification, status, data, created_by_actor, created_at, updated_at) "
                + "values ('ph1','forged','disease_surveillance','case_report','x',now(),2024,1,'suspected','unknown','{}'::jsonb,'x',now(),now())"))).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(fail(() -> svc.create(ctx("ph1", "patient", "f1"), "disease_surveillance", "case_report", in("f1", null, null, Map.of()), "k")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.create(a, "disease_surveillance", "case_report", in("f9", null, null, Map.of()), "k")).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        // update re-validates and bumps the version; stale If-Match refused
        var u = svc.update(a, "disease_surveillance", "case_report", r.id(), Map.of("classification", "confirmed", "labConfirmed", true), 1);
        assertThat(u.version()).isEqualTo(2); assertThat(u.classification()).isEqualTo("confirmed");
        assertThat(fail(() -> svc.update(a, "disease_surveillance", "case_report", r.id(), Map.of("outcome", "dead"), 1)).kind()).isEqualTo(Kind.PRECONDITION_FAILED);
    }

    @Test
    void ncdVisitsComputeControlAndImmunisationUsesTheImportedSchedule() {
        var a = ctx("ph1", "admin", "f1");
        var en = svc.create(a, "ncd_register", "ncd_enrolment", in("f1", "P-1", null, Map.of("condition", "both", "enrolmentDate", "2024-01-10", "ageYears", 55, "sex", "female", "heightCm", 160, "weightKg", 80)), "n1");
        assertThat(en.data().get("bmiClass")).isEqualTo("obese");
        var v = svc.create(a, "ncd_register", "ncd_visit", in(null, null, en.id(), Map.of("visitDate", "2024-02-10", "bpReadings", List.of(Map.of("systolic", 150, "diastolic", 95), Map.of("systolic", 138, "diastolic", 88), Map.of("systolic", 134, "diastolic", 86)),
                "fastingGlucose", Map.of("value", 126, "unit", "mg/dL"), "nextVisitDate", "2024-03-01")), "n2");
        assertThat(v.data().get("hypertensionControl")).isEqualTo("controlled");   // mean of 2nd and 3rd = 136/87
        assertThat(v.data().get("glycaemicCategory")).isEqualTo("diabetes");
        assertThat(v.status()).isEqualTo("controlled");                            // no HbA1c: fasting glucose 7.0 mmol/L is inside the ADA 4.4-7.2 target
        var s = svc.controlStatus(a, java.time.LocalDate.of(2024, 4, 1), null);
        assertThat(s.enrolled()).isEqualTo(1); assertThat(s.followUpOverdue()).isEqualTo(1);
        // schedule: none is built in; the register reads the clinic's ONE imported schedule (module 24 reference data) and keeps no copy
        var D = java.time.LocalDate.of(2024, 1, 1);
        assertThat(fail(() -> svc.schedule(a)).kind()).isEqualTo(Kind.NOT_CONFIGURED);
        assertThat(fail(() -> svc.due(a, D, D.plusDays(31), null, List.of())).kind()).isEqualTo(Kind.NOT_CONFIGURED);
        assertThat(fail(() -> svc.create(a, "immunisation_cold_chain", "vaccination", in("f1", "C-1", null, Map.of("vaccine", "BCG", "dose", 1, "administeredOn", "2024-01-02")), "v0")).kind()).isEqualTo(Kind.NOT_CONFIGURED);
        assertThat(fail(() -> svc.putConfig(a, "immunisation_cold_chain", "epi_schedule", Map.of("entries", List.of()), 0)).kind()).isEqualTo(Kind.INVALID);   // no second schedule store
        // synthetic fixture (NOT a clinical schedule): one vaccine, two doses, day counts chosen only to exercise the arithmetic
        paediatrics.importSchedule(a, new com.opeshealth.inpatient_acute.application.paediatrics.PaediatricsService.ScheduleImport("test fixture", "TEST-v1", List.of(
                new com.opeshealth.inpatient_acute.application.paediatrics.PaediatricsService.DoseIn("BCG", 1, "Fixture dose 1", 0, 0, 10, null),
                new com.opeshealth.inpatient_acute.application.paediatrics.PaediatricsService.DoseIn("BCG", 2, "Fixture dose 2", 20, 30, null, 15))), "imp-1");
        var sch = svc.schedule(a);
        assertThat(sch.version()).isEqualTo("TEST-v1"); assertThat(sch.source()).isEqualTo("test fixture"); assertThat(sch.doses()).hasSize(2);
        var due = svc.due(a, D, D.plusDays(31), null, List.of());
        assertThat(due).hasSize(2);
        assertThat(due.get(0).status()).isEqualTo("OVERDUE");   // past overdueAfterDays 10
        assertThat(due.get(1).status()).isEqualTo("DUE");       // due age 30 reached; no overdue age => never overdue
        var vac = svc.create(a, "immunisation_cold_chain", "vaccination", in("f1", "C-1", null, Map.of("vaccine", "BCG", "dose", 1, "administeredOn", "2024-01-25")), "v1");
        assertThat(vac.data().get("definitionVersion")).isEqualTo("TEST-v1");   // the record names the imported schedule version it was validated against
        var after = svc.due(a, D, D.plusDays(31), "C-1", List.of());            // register dose read by subjectRef; dose 2 waits for the 15 day minimum interval (2024-02-09)
        assertThat(after.get(0).status()).isEqualTo("GIVEN");
        assertThat(after.get(1).status()).isEqualTo("UPCOMING"); assertThat(after.get(1).dueFrom()).isEqualTo(java.time.LocalDate.of(2024, 2, 9));
        assertThat(fail(() -> svc.create(a, "immunisation_cold_chain", "vaccination", in("f1", "C-1", null, Map.of("vaccine", "XXX", "dose", 1, "administeredOn", "2024-01-25")), "v2")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.due(a, D, D.minusDays(1), null, List.of())).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.schedule(ctx("ph2", "admin", "f1"))).kind()).isEqualTo(Kind.NOT_CONFIGURED);   // another tenant never sees this tenant's import
        assertThat(fail(() -> svc.schedule(ctx("ph1", "patient", "f1"))).kind()).isEqualTo(Kind.FORBIDDEN);
        // stock balance
        svc.create(a, "immunisation_cold_chain", "vaccine_stock_log", in("f1", null, null, Map.of("vaccine", "BCG", "movementDate", "2024-01-05", "movementType", "received", "quantityDoses", 100, "lotNumber", "L1", "expiryDate", "2025-01-01", "tempMinC", 3, "tempMaxC", 7)), "s1");
        svc.create(a, "immunisation_cold_chain", "vaccine_stock_log", in("f1", null, null, Map.of("vaccine", "BCG", "movementDate", "2024-01-06", "movementType", "wastage", "quantityDoses", 20, "lotNumber", "L1", "expiryDate", "2025-01-01", "wastageReason", "expired")), "s2");
        var bal = svc.stockBalance(a);
        assertThat(bal).hasSize(1); assertThat(bal.get(0).balance()).isEqualTo(80); assertThat(bal.get(0).wastage()).isEqualTo(20);
    }

    @Test
    void httpFlagOffIs404RoleBeforeBodyAndIfMatch() throws Exception {
        TenantContextHolder.set(new TenantContext("ph4", Set.of("*"), "u", Set.of("admin"), false));
        mvc.perform(get("/api/v1/disease-surveillance/catalogue")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/malaria-register/catalogue")).andExpect(status().isNotFound());
        TenantContextHolder.set(new TenantContext("ph3", Set.of("*"), "u", Set.of("patient"), false));
        mvc.perform(post("/api/v1/disease-surveillance/case-reports").header("Idempotency-Key", "x").contentType(MediaType.APPLICATION_JSON).content("not json")).andExpect(status().isForbidden());   // role before body
        mvc.perform(get("/api/v1/disease-surveillance/catalogue")).andExpect(status().isForbidden());
        TenantContextHolder.set(new TenantContext("ph3", Set.of("*"), "u", Set.of("admin"), false));
        mvc.perform(get("/api/v1/disease-surveillance/catalogue")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/malaria-register/catalogue")).andExpect(status().isNotFound());   // a different module's flag
        String body = "{\"facilityId\":null,\"data\":{\"diseaseCode\":\"measles\",\"classification\":\"suspected\",\"onsetDate\":\"2024-06-03\",\"ageYears\":4}}";
        mvc.perform(post("/api/v1/disease-surveillance/case-reports").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());   // Idempotency-Key required
        var res = mvc.perform(post("/api/v1/disease-surveillance/case-reports").header("Idempotency-Key", "h1").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated()).andReturn();
        String id = tools.jackson.databind.json.JsonMapper.builder().build().readTree(res.getResponse().getContentAsString()).get("id").asString();
        String patch = "{\"data\":{\"outcome\":\"dead\"}}";
        mvc.perform(patch("/api/v1/disease-surveillance/case-reports/" + id).contentType(MediaType.APPLICATION_JSON).content(patch)).andExpect(status().isBadRequest());   // If-Match required
        mvc.perform(patch("/api/v1/disease-surveillance/case-reports/" + id).header("If-Match", "\"7\"").contentType(MediaType.APPLICATION_JSON).content(patch)).andExpect(status().isPreconditionFailed());
        mvc.perform(patch("/api/v1/disease-surveillance/case-reports/" + id).header("If-Match", "\"1\"").contentType(MediaType.APPLICATION_JSON).content(patch)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/disease-surveillance/reports/weekly?isoYear=2024&isoWeek=23")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/disease-surveillance/reports/weekly?isoYear=2024&isoWeek=60")).andExpect(status().isBadRequest());
        // no schedule imported for ph3: 422, never a built-in schedule
        mvc.perform(post("/api/v1/immunisation-cold-chain/due-calculation").contentType(MediaType.APPLICATION_JSON).content("{\"dateOfBirth\":\"2024-01-01\",\"asOf\":\"2024-02-12\"}")).andExpect(status().isUnprocessableEntity());
        mvc.perform(get("/api/v1/immunisation-cold-chain/schedule")).andExpect(status().isUnprocessableEntity());
        TenantContextHolder.set(new TenantContext("ph3", Set.of("*"), "u", Set.of("patient"), false));
        mvc.perform(post("/api/v1/immunisation-cold-chain/due-calculation").contentType(MediaType.APPLICATION_JSON).content("not json")).andExpect(status().isForbidden());
    }
}
