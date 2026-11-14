package com.opeshealth.specialties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcMigrationRuns;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.specialties.api.MigrationController;
import com.opeshealth.specialties.api.SpecialtiesProblemAdvice;
import com.opeshealth.specialties.application.ProgramsMigrationService;
import com.opeshealth.specialties.application.SpecialtiesException;
import com.opeshealth.specialties.infrastructure.JdbcSpecialtiesRepository;
import com.opeshealth.specialties.infrastructure.OutboxSpecialtiesEvents;
import com.opeshealth.specialties.infrastructure.PatientAccessPatientDirectory;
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
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Legacy export -> typed specialties tables (pregnancy and HIV/ART programme records) on real PostgreSQL as the NOBYPASSRLS app role: counts, rejection
 * reasons (never carrying an HIV value), dry run == real run, idempotent re-runs, checksums, RLS read/write isolation, roles, audit, HTTP. Synthetic fixtures.
 */
class SpecialtiesMigrationTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static ProgramsMigrationService service;
    private static MockMvc mvc;
    private static final JsonMapper JSON = JsonMapper.builder().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();

    // distinctive synthetic HIV values that must never surface in a rejection reason
    private static final String SECRET_REGIMEN = "ZZREGIMENQX";
    private static final String SECRET_STATUS = "zzstatusqx";
    private static final String SECRET_DATE = "zzdateqx";

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(SpecialtiesMigrationTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE sm_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_s' || g, 'S' || g FROM generate_series(1, 5) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_s1', 'api.specialties', true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("sm_login", "postgres"), "sm_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        Clock clock = Clock.systemUTC();
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(clock), clock);
        service = new ProgramsMigrationService(tx, new JdbcSpecialtiesRepository(app), new PatientAccessPatientDirectory(patients), new OutboxSpecialtiesEvents(app), new JdbcMigrationRuns(app), clock);
        mvc = MockMvcBuilders.standaloneSetup(new MigrationController(service, new JdbcTenantFeatureFlags(tx, app))).setControllerAdvice(new SpecialtiesProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext admin(String tenant, String... fac) { return new TenantContext(tenant, Set.of(fac), "mig-admin", Set.of("admin"), false); }

    private static String patient(String tenant, String facility, String name) {
        return patients.register(admin(tenant, "*"), facility, new Patient(null, null, null, null, name, 28, Patient.Gender.FEMALE, "+237600000098", "V", null, null, null, null, List.of(), List.of(), null, null, 0)).id();
    }

    private static int count(String tenant, String sql, Object... args) { return tx.execute(admin(tenant, "*"), () -> app.queryForObject(sql, Integer.class, args)); }

    private static List<String> counts(Reconciliation.Report r) { return r.entities().stream().map(e -> e.entity() + ":" + e.source() + "/" + e.imported() + "/" + e.skippedExisting() + "/" + e.rejected()).toList(); }

    private static String reasons(Reconciliation.Report r, String entity) {
        return r.entities().stream().filter(e -> e.entity().equals(entity)).flatMap(e -> e.rejections().stream()).map(x -> x.id() + ": " + x.reason()).reduce("", (a, b) -> a + "\n" + b);
    }

    private static void sane(Reconciliation.Report r) {
        assertThat(r.reconciled()).isTrue();
        for (var e : r.entities()) {
            assertThat(e.checksumMatch()).isTrue();
            assertThat(e.source()).isEqualTo(e.imported() + e.skippedExisting() + e.rejected());
            assertThat(e.rejections()).hasSize(e.rejected());
            assertThat(e.rejections()).allSatisfy(x -> assertThat(x.reason()).isNotBlank());
        }
    }

    private static String preg(String id, String pid, String extra) {
        return "{\"id\":\"" + id + "\",\"patientId\":\"" + pid + "\",\"expectedDeliveryDate\":\"2026-09-15\",\"gravidity\":2,\"parity\":1,\"status\":\"active\",\"riskFactors\":[\"Anaemia\",\" \"]" + extra + "}";
    }

    private static String hiv(String id, String pid, String extra) {
        return "{\"id\":\"" + id + "\",\"patientId\":\"" + pid + "\",\"enrollmentDate\":\"2025-01-10\",\"artStartDate\":\"2025-01-20\",\"regimen\":\"" + SECRET_REGIMEN + "\","
                + "\"latestViralLoad\":40,\"latestCD4\":512,\"status\":\"active\"" + extra + "}";
    }

    private static String r(String json, String from, String to) { return json.replace(from, to); }

    private static ProgramsMigrationService.LegacyExport export(String pid, String otherPid) throws Exception {
        String json = "{\"pregnancyRecords\":["
                + preg("preg-1", pid, "")
                + "," + r(preg("preg-2", pid, ""), "\"active\"", "\"completed\"")
                + "," + preg("preg-1", pid, "")                                             // repeated inside the file
                + "," + preg("preg-ghost", "no-such-patient", "")
                + "," + preg("preg-other", otherPid, "")
                + "," + r(preg("preg-status", pid, ""), "\"active\"", "\"miscarried\"")
                + "," + r(preg("preg-date", pid, ""), "2026-09-15", "next spring")
                + "," + r(preg("preg-frac", pid, ""), "\"gravidity\":2", "\"gravidity\":2.5")
                + "," + r(preg("preg-neg", pid, ""), "\"parity\":1", "\"parity\":-1")
                + "," + r(preg("preg-noedd", pid, ""), "\"expectedDeliveryDate\":\"2026-09-15\",", "")
                + "," + r(preg("bad id!", pid, ""), "", "")
                + "],\"hivRecords\":["
                + hiv("hiv-1", pid, "")
                + "," + r(r(hiv("hiv-2", pid, ""), ",\"artStartDate\":\"2025-01-20\"", ""), ",\"latestViralLoad\":40,\"latestCD4\":512", "")
                + "," + hiv("hiv-1", pid, "")
                + "," + hiv("hiv-ghost", "no-such-patient", "")
                + "," + hiv("hiv-other", otherPid, "")
                + "," + r(hiv("hiv-status", pid, ""), "\"status\":\"active\"", "\"status\":\"" + SECRET_STATUS + "\"")
                + "," + r(hiv("hiv-date", pid, ""), "2025-01-20", SECRET_DATE)
                + "," + r(hiv("hiv-enrol", pid, ""), "\"enrollmentDate\":\"2025-01-10\",", "")
                + "," + r(hiv("hiv-vl", pid, ""), "\"latestViralLoad\":40", "\"latestViralLoad\":40.75")
                + "," + r(hiv("hiv-cd4", pid, ""), "\"latestCD4\":512", "\"latestCD4\":-512")
                + "," + r(hiv("hiv-reg", pid, ""), "\"regimen\":\"" + SECRET_REGIMEN + "\"", "\"regimen\":\" \"")
                + "," + r(hiv("hiv-long", pid, ""), SECRET_REGIMEN, SECRET_REGIMEN + "x".repeat(200))
                + "]}";
        return JSON.readValue(json, ProgramsMigrationService.LegacyExport.class);
    }

    @Test
    void dryRunEqualsRealRunRerunIsIdempotentAndHivValuesNeverAppearInReasons() throws Exception {
        String t = "ten_s1";
        String pid = patient(t, "fac_s", "Synthetic Mother"), other = patient(t, "fac_other", "Elsewhere");
        var export = export(pid, other);
        var c = admin(t, "*");

        var dry = service.run(c, "fac_s", export, true);
        assertThat(count(t, "select count(*) from specialties.pregnancy_record")).isZero();          // a dry run writes nothing
        assertThat(count(t, "select count(*) from specialties.hiv_program_record")).isZero();
        assertThat(count(t, "select count(*) from platform.outbox_events where event_type = 'specialties.migration.completed'")).isZero();
        var real = service.run(c, "fac_s", export, false);
        assertThat(counts(dry)).isEqualTo(counts(real));
        assertThat(counts(real)).containsExactly("pregnancyRecords:11/2/1/8", "hivRecords:12/2/1/9");
        sane(dry);
        sane(real);
        assertThat(reasons(real, "pregnancyRecords")).contains("preg-ghost: unknown patient", "preg-other: patient is registered in another facility", "preg-status: invalid status 'miscarried'",
                "preg-date: invalid expectedDeliveryDate", "preg-frac: gravidity must be a non-negative whole number", "preg-neg: parity must be a non-negative whole number",
                "preg-noedd: expectedDeliveryDate is required", "bad id!: invalid id");
        String hivReasons = reasons(real, "hivRecords");
        assertThat(hivReasons).contains("hiv-ghost: unknown patient", "hiv-other: patient is registered in another facility", "hiv-status: invalid status", "hiv-date: invalid artStartDate",
                "hiv-enrol: enrollmentDate is required", "hiv-vl: latestViralLoad must be a non-negative whole number", "hiv-cd4: latestCD4 must be a non-negative whole number",
                "hiv-reg: regimen is required", "hiv-long: regimen is longer than 200 characters");
        // no HIV value (regimen, status, dates, viral load, CD4) is ever echoed back
        for (String secret : List.of(SECRET_REGIMEN, SECRET_STATUS, SECRET_DATE, "40.75", "-512", "512", "2025-01-10", "2025-01-20")) assertThat(hivReasons).doesNotContain(secret);

        // ids, fields and actor mapping preserved; blank risk factor dropped
        assertThat(count(t, "select count(*) from specialties.pregnancy_record where id = 'preg-1' and patient_id = ? and facility_id = 'fac_s' and expected_delivery_date = '2026-09-15' "
                + "and gravidity = 2 and parity = 1 and status = 'active' and risk_factors = '[\"Anaemia\"]'::jsonb and enrolled_by_actor = 'legacy-import' and version = 1", pid)).isEqualTo(1);
        assertThat(count(t, "select count(*) from specialties.pregnancy_record where id = 'preg-2' and status = 'completed'")).isEqualTo(1);
        assertThat(count(t, "select count(*) from specialties.hiv_program_record where id = 'hiv-1' and enrollment_date = '2025-01-10' and art_start_date = '2025-01-20' and regimen = ? "
                + "and latest_viral_load = 40 and latest_cd4 = 512 and status = 'active' and enrolled_by_actor = 'legacy-import'", SECRET_REGIMEN)).isEqualTo(1);
        assertThat(count(t, "select count(*) from specialties.hiv_program_record where id = 'hiv-2' and art_start_date is null and latest_viral_load is null and latest_cd4 is null")).isEqualTo(1);
        // the completion event carries counts only
        assertThat(count(t, "select count(*) from platform.outbox_events where event_type = 'specialties.migration.completed' and payload::text not like ?", "%" + SECRET_REGIMEN + "%")).isEqualTo(1);

        // re-run: everything valid is skipped, nothing duplicated or overwritten
        var again = service.run(c, "fac_s", export, false);
        assertThat(counts(again)).containsExactly("pregnancyRecords:11/0/3/8", "hivRecords:12/0/3/9");
        sane(again);
        assertThat(count(t, "select count(*) from specialties.pregnancy_record")).isEqualTo(2);
        assertThat(count(t, "select count(*) from specialties.hiv_program_record")).isEqualTo(2);
        // an id reused for another patient is rejected, not overwritten
        String other2 = patient(t, "fac_s", "Second Mother");
        var clash = service.run(c, "fac_s", JSON.readValue("{\"pregnancyRecords\":[" + preg("preg-1", other2, "") + "],\"hivRecords\":[" + hiv("hiv-1", other2, "") + "]}",
                ProgramsMigrationService.LegacyExport.class), false);
        assertThat(counts(clash)).containsExactly("pregnancyRecords:1/0/0/1", "hivRecords:1/0/0/1");
        assertThat(reasons(clash, "hivRecords")).contains("hiv-1: id already exists for another patient");
        assertThat(count(t, "select count(*) from specialties.hiv_program_record where id = 'hiv-1' and patient_id = ?", pid)).isEqualTo(1);

        // one audit row per run, dry runs included
        assertThat(count(t, "select count(*) from platform.migration_run where module = 'specialties' and not dry_run")).isEqualTo(3);
        assertThat(count(t, "select count(*) from platform.migration_run where module = 'specialties' and dry_run")).isGreaterThanOrEqualTo(1);

        // RLS: another tenant reads nothing and cannot write through this tenant's patients
        assertThat(count("ten_s2", "select count(*) from specialties.pregnancy_record")).isZero();
        assertThat(count("ten_s2", "select count(*) from specialties.hiv_program_record")).isZero();
        assertThat(count("ten_s2", "select count(*) from platform.migration_run")).isZero();
        var foreign = service.run(admin("ten_s2", "*"), "fac_s", export, false);
        assertThat(foreign.entities().stream().mapToInt(Reconciliation.EntityReport::imported).sum()).isZero();
        assertThat(count("ten_s2", "select count(*) from specialties.hiv_program_record")).isZero();
        assertThat(count(t, "select count(*) from specialties.hiv_program_record")).isEqualTo(2);
        assertThatThrownBy(() -> tx.execute(admin("ten_s2", "*"), () -> app.update("insert into specialties.pregnancy_record (tenant_id, id, patient_id, expected_delivery_date, gravidity, parity, status, enrolled_by_actor, enrolled_at) "
                + "values ('ten_s1', 'x', 'p', '2026-01-01', 0, 0, 'active', 'a', now())"))).isInstanceOf(RuntimeException.class);

        // admin only, facility ABAC, facility required
        assertThatThrownBy(() -> service.run(new TenantContext(t, Set.of("*"), "u", Set.of("clinician"), false), "fac_s", export, true)).isInstanceOf(SpecialtiesException.class).hasMessageContaining("role");
        assertThatThrownBy(() -> service.run(admin(t, "fac_x"), "fac_s", export, true)).isInstanceOf(SpecialtiesException.class).hasMessageContaining("facility");
        assertThatThrownBy(() -> service.run(c, " ", export, true)).isInstanceOf(SpecialtiesException.class);
    }

    private static org.springframework.test.web.servlet.ResultActions send(String body) throws Exception {
        return mvc.perform(post("/api/v1/specialties/migrations").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void endpointIsAdminOnlyFlagGatedAndReturnsTheReport() throws Exception {
        String pid = patient("ten_s1", "fac_h", "Http Mother");
        String body = "{\"facilityId\":\"fac_h\",\"dryRun\":true,\"data\":{\"pregnancyRecords\":[" + preg("preg-h", pid, "") + "],\"hivRecords\":[],\"invoices\":[]}}";
        TenantContextHolder.set(admin("ten_s3", "*"));
        send(body).andExpect(status().isNotFound());                                   // flag off
        TenantContextHolder.set(new TenantContext("ten_s1", Set.of("*"), "u", Set.of("clinician"), false));
        send(body).andExpect(status().isForbidden());
        TenantContextHolder.set(admin("ten_s1", "*"));
        send(body).andExpect(status().isOk()).andExpect(jsonPath("$.module").value("specialties")).andExpect(jsonPath("$.dryRun").value(true))
                .andExpect(jsonPath("$.reconciled").value(true)).andExpect(jsonPath("$.entities[0].imported").value(1)).andExpect(jsonPath("$.entities.length()").value(2));
        assertThat(count("ten_s1", "select count(*) from specialties.pregnancy_record where id = 'preg-h'")).isZero();
        send("{\"dryRun\":true,\"data\":{}}").andExpect(status().isBadRequest());
    }
}
