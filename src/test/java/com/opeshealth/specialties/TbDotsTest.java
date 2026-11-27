package com.opeshealth.specialties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcMigrationRuns;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.specialties.api.SpecialtiesProblemAdvice;
import com.opeshealth.specialties.api.TbDotsMigrationController;
import com.opeshealth.specialties.api.TbDotsRecordsController;
import com.opeshealth.specialties.application.SpecialtiesException;
import com.opeshealth.specialties.application.SpecialtiesException.Kind;
import com.opeshealth.specialties.application.TbDotsMigrationService;
import com.opeshealth.specialties.application.TbDotsMigrationService.LegacyExport;
import com.opeshealth.specialties.application.TbDotsMigrationService.LegacyTb;
import com.opeshealth.specialties.application.TbDotsService;
import com.opeshealth.specialties.application.TbDotsService.Input;
import com.opeshealth.specialties.domain.TbDots;
import com.opeshealth.specialties.infrastructure.JdbcTbDotsRepository;
import com.opeshealth.specialties.infrastructure.OutboxSpecialtiesEvents;
import com.opeshealth.specialties.infrastructure.PatientAccessPatientDirectory;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.nio.file.Files;
import java.nio.file.Path;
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
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * TB DOTS (D480-D482) on real PostgreSQL as the NOBYPASSRLS app role. (1) domain: vocabularies equal the TypeScript literals read from SpecializedClinics.tsx;
 * (2) service: enrol, idempotency, roles, facility scope, RLS read+write isolation, create-only; (3) contract: HTTP, flag-off 404, importer. Synthetic data.
 */
class TbDotsTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static TbDotsService service;
    private static TbDotsMigrationService migration;
    private static MockMvc mvc;
    private static final JsonMapper JSON = JsonMapper.builder().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(TbDotsTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE tb_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_tb' || g, 'T' || g FROM generate_series(1, 9) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_tb9','api.specialties',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("tb_login", "postgres"), "tb_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        var dir = new PatientAccessPatientDirectory(patients);
        var repo = new JdbcTbDotsRepository(app);
        var events = new OutboxSpecialtiesEvents(app);
        service = new TbDotsService(tx, repo, dir, events, new JdbcIdempotencyKeys(app), CLOCK);
        migration = new TbDotsMigrationService(tx, repo, dir, events, new JdbcMigrationRuns(app), CLOCK);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        mvc = MockMvcBuilders.standaloneSetup(new TbDotsRecordsController(service, flags), new TbDotsMigrationController(migration, flags)).setControllerAdvice(new SpecialtiesProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false); }

    private static Patient newPatient(String tenant, String facility) {
        return patients.register(ctx(tenant, "admin", "*"), facility, new Patient(null, null, null, null, "TB Patient", 40, Patient.Gender.MALE, "+237600000097", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    private static int count(TenantContext c, String sql) { return tx.execute(c, () -> app.queryForObject(sql, Integer.class)); }

    private static ResultActions send(String url, String body, String key) throws Exception {
        var r = post(url).contentType(MediaType.APPLICATION_JSON).content(body);
        if (key != null) r.header("Idempotency-Key", key);
        return mvc.perform(r);
    }

    private static JsonNode body(ResultActions a) throws Exception { return JSON.readTree(a.andReturn().getResponse().getContentAsString()); }

    // ---- 1. domain parity with the TypeScript ---------------------------------------------------------------------------------
    @Test
    void vocabulariesAreTheTypeScriptLiteralsVerbatim() throws Exception {
        String ts = Files.readString(Path.of("src/components/SpecializedClinics.tsx"));
        int start = ts.indexOf("interface TbDotsRecord");
        String decl = ts.substring(start, ts.indexOf('}', start));
        for (TbDots.Phase p : TbDots.Phase.values()) assertThat(decl).contains("'" + p.wire() + "'");
        for (TbDots.GeneXpert g : TbDots.GeneXpert.values()) assertThat(decl).contains("'" + g.wire() + "'");
        for (TbDots.Status s : TbDots.Status.values()) assertThat(decl).contains("'" + s.db() + "'");
        assertThat(TbDots.Phase.values()).hasSize(2);
        assertThat(TbDots.GeneXpert.values()).hasSize(2);
        assertThat(TbDots.Status.values()).hasSize(2);
        assertThat(ts).contains("adherencePct: server default");   // the web enrol no longer sends a value: the server default DEFAULT_ADHERENCE_PCT applies
        assertThat(TbDotsService.DEFAULT_ADHERENCE_PCT).isEqualTo(100);
        assertThatThrownBy(() -> TbDots.Phase.fromWire("intensive")).isInstanceOf(IllegalArgumentException.class);
    }

    // ---- 2. service -----------------------------------------------------------------------------------------------------------
    @Test
    void enrolDefaultsIdempotencyValidationAndEvent() {
        var c = ctx("ten_tb1", "clinician", "f1");
        var p = newPatient("ten_tb1", "f1");
        var in = new Input(p.id(), null, TbDots.Phase.INTENSIVE, TbDots.GeneXpert.MTB_DETECTED_RIF_SENSITIVE, null, null);
        var a = service.enroll(c, in, "k1");
        assertThat(a.status()).isEqualTo(TbDots.Status.ACTIVE);
        assertThat(a.adherencePct()).isEqualTo(100);
        assertThat(a.enrollmentDate()).isEqualTo(LocalDate.now(java.time.ZoneOffset.UTC));
        assertThat(a.facilityId()).isEqualTo("f1");
        assertThat(service.enroll(c, in, "k1").id()).isEqualTo(a.id());
        // D521: replay by a user without the record's facility is refused (direct canAccessFacility check)
        assertThatThrownBy(() -> service.enroll(ctx("ten_tb1", "clinician", "f_other"), in, "k1")).extracting(e -> ((SpecialtiesException) e).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(count(c, "select count(*) from specialties.tb_dots_record")).isEqualTo(1);
        assertThat(count(c, "select count(*) from platform.outbox_events where event_type = 'specialties.tb_dots.enrolled'")).isEqualTo(1);
        assertThatThrownBy(() -> service.enroll(c, new Input(p.id(), null, TbDots.Phase.CONTINUATION, TbDots.GeneXpert.MTB_DETECTED_RIF_SENSITIVE, null, null), "k1")).extracting(e -> ((SpecialtiesException) e).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThatThrownBy(() -> service.enroll(c, new Input(p.id(), null, null, TbDots.GeneXpert.MTB_DETECTED_RIF_SENSITIVE, null, null), "k2")).extracting(e -> ((SpecialtiesException) e).kind()).isEqualTo(Kind.INVALID);
        assertThatThrownBy(() -> service.enroll(c, new Input(p.id(), null, TbDots.Phase.INTENSIVE, TbDots.GeneXpert.MTB_DETECTED_RIF_SENSITIVE, 101, null), "k3")).extracting(e -> ((SpecialtiesException) e).kind()).isEqualTo(Kind.INVALID);
        assertThatThrownBy(() -> service.enroll(c, new Input("ghost", null, TbDots.Phase.INTENSIVE, TbDots.GeneXpert.MTB_DETECTED_RIF_SENSITIVE, null, null), "k4")).extracting(e -> ((SpecialtiesException) e).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThatThrownBy(() -> service.enroll(ctx("ten_tb1", "admin", "f1"), in, "k5")).extracting(e -> ((SpecialtiesException) e).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThatThrownBy(() -> service.get(ctx("ten_tb1", "saas_admin", "f1"), a.id())).extracting(e -> ((SpecialtiesException) e).kind()).isEqualTo(Kind.FORBIDDEN);
    }

    @Test
    void tenantIsolationFacilityScopeAndCreateOnly() {
        var c = ctx("ten_tb2", "clinician", "f1");
        var p = newPatient("ten_tb2", "f1");
        var r = service.enroll(c, new Input(p.id(), LocalDate.of(2026, 7, 2), TbDots.Phase.CONTINUATION, TbDots.GeneXpert.SMEAR_NEGATIVE_CLINICAL_TB, 87, TbDots.Status.COMPLETED), "k");
        assertThat(service.get(c, r.id()).phase()).isEqualTo(TbDots.Phase.CONTINUATION);
        var other = ctx("ten_tb3", "clinician", "f1");
        assertThat(service.list(other, null, null, null, 10).items()).isEmpty();
        assertThatThrownBy(() -> service.get(other, r.id())).extracting(e -> ((SpecialtiesException) e).kind()).isEqualTo(Kind.NOT_FOUND);
        var f2 = ctx("ten_tb2", "clinician", "f2");
        assertThat(service.list(f2, null, null, null, 10).items()).isEmpty();
        assertThatThrownBy(() -> service.get(f2, r.id())).extracting(e -> ((SpecialtiesException) e).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(service.list(c, null, TbDots.Status.ACTIVE, null, 10).items()).isEmpty();
        assertThat(service.list(c, p.id(), TbDots.Status.COMPLETED, null, 10).items()).hasSize(1);
        // RLS write isolation + create-only grants + DB constraints
        assertThatThrownBy(() -> tx.execute(other, () -> app.update("insert into specialties.tb_dots_record (tenant_id, id, patient_id, enrollment_date, phase, genexpert_status, adherence_pct, status, enrolled_by_actor, enrolled_at) values ('ten_tb2','x','p',now(),'Intensive (2HRZE)','MTB Detected / RIF Sensitive',1,'active','a',now())"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("update specialties.tb_dots_record set adherence_pct = 1"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("delete from specialties.tb_dots_record"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("insert into specialties.tb_dots_record (tenant_id, id, patient_id, enrollment_date, phase, genexpert_status, adherence_pct, status, enrolled_by_actor, enrolled_at) values ('ten_tb2','y','p',now(),'bogus','MTB Detected / RIF Sensitive',1,'active','a',now())"))).isInstanceOf(Exception.class);
    }

    @Test
    void paging() {
        var c = ctx("ten_tb4", "clinician", "f1");
        var p = newPatient("ten_tb4", "f1");
        for (int i = 0; i < 3; i++) service.enroll(c, new Input(p.id(), null, TbDots.Phase.INTENSIVE, TbDots.GeneXpert.MTB_DETECTED_RIF_SENSITIVE, i * 10, null), "pg" + i);
        var first = service.list(c, null, null, null, 2);
        assertThat(first.items()).hasSize(2);
        assertThat(service.list(c, null, null, first.nextCursor(), 2).items()).hasSize(1);
    }

    // ---- 3. contract: HTTP + importer -------------------------------------------------------------------------------------------
    @Test
    void httpEnforcesFlagKeyRolesAndVocabulary() throws Exception {
        var p = newPatient("ten_tb9", "f1");
        String ok = "{\"patientId\":\"" + p.id() + "\",\"enrollmentDate\":\"2026-09-15\",\"phase\":\"Intensive (2HRZE)\",\"geneXpertStatus\":\"MTB Detected / RIF Sensitive\",\"adherencePct\":96}";
        TenantContextHolder.set(ctx("ten_tb9", "clinician", "*"));
        send("/api/v1/specialties/tb-dots-records", ok, null).andExpect(status().isBadRequest());                      // Idempotency-Key required
        JsonNode v = body(send("/api/v1/specialties/tb-dots-records", ok, "h1").andExpect(status().isCreated()));
        assertThat(v.get("phase").asString()).isEqualTo("Intensive (2HRZE)");
        assertThat(v.get("adherencePct").asInt()).isEqualTo(96);
        assertThat(v.get("status").asString()).isEqualTo("active");
        send("/api/v1/specialties/tb-dots-records", ok.replace("Intensive (2HRZE)", "intensive"), "h2").andExpect(status().isBadRequest());
        send("/api/v1/specialties/tb-dots-records", ok.replace("\"phase\":\"Intensive (2HRZE)\",", ""), "h3").andExpect(status().isBadRequest());
        send("/api/v1/specialties/tb-dots-records", ok.replace("2026-09-15", "soon"), "h4").andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/specialties/tb-dots-records/" + v.get("id").asString())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/specialties/tb-dots-records").param("status", "bogus")).andExpect(status().isBadRequest());
        assertThat(body(mvc.perform(get("/api/v1/specialties/tb-dots-records").param("patientId", p.id())).andExpect(status().isOk())).get("items")).hasSize(1);
        TenantContextHolder.set(ctx("ten_tb9", "admin", "*"));
        send("/api/v1/specialties/tb-dots-records", ok, "h5").andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/specialties/tb-dots-records")).andExpect(status().isOk());
        TenantContextHolder.set(ctx("ten_tb1", "clinician", "*"));
        mvc.perform(get("/api/v1/specialties/tb-dots-records")).andExpect(status().isNotFound());                    // flag off
        send("/api/v1/specialties/migrations/tb-dots", "{\"facilityId\":\"f1\",\"dryRun\":true,\"data\":{\"tbRecords\":[]}}", null).andExpect(status().isNotFound());
    }

    private static LegacyTb tb(String id, String pid, String date, String phase, String gx, Double adh, String st) { return new LegacyTb(id, pid, date, phase, gx, adh, st); }

    @Test
    void importerIsIdempotentValidatingReconciledAndDryRunEqualsRealRun() {
        var admin = ctx("ten_tb5", "admin", "*");
        var p1 = newPatient("ten_tb5", "f1");
        var p2 = newPatient("ten_tb5", "f2");
        var export = new LegacyExport(List.of(
                tb("tb-1", p1.id(), "2026-09-15", "Intensive (2HRZE)", "MTB Detected / RIF Sensitive", 96.0, "active"),
                tb("tb-2", p1.id(), "2026-07-02", "Continuation (4HR)", "Smear Negative / Clinical TB", 100.0, "completed"),
                tb("tb-bad-phase", p1.id(), "2026-07-02", "ZZ", "Smear Negative / Clinical TB", 100.0, "active"),
                tb("tb-bad-adh", p1.id(), "2026-07-02", "Continuation (4HR)", "Smear Negative / Clinical TB", 100.5, "active"),
                tb("tb-bad-adh2", p1.id(), "2026-07-02", "Continuation (4HR)", "Smear Negative / Clinical TB", 120.0, "active"),
                tb("tb-ghost", "ghost", "2026-07-02", "Continuation (4HR)", "Smear Negative / Clinical TB", 100.0, "active"),
                tb("tb-other-fac", p2.id(), "2026-07-02", "Continuation (4HR)", "Smear Negative / Clinical TB", 100.0, "active"),
                tb("tb-nodate", p1.id(), null, "Continuation (4HR)", "Smear Negative / Clinical TB", 100.0, "active"),
                tb("bad id!", p1.id(), "2026-07-02", "Continuation (4HR)", "Smear Negative / Clinical TB", 100.0, "active"),
                tb("tb-1", p1.id(), "2026-09-15", "Intensive (2HRZE)", "MTB Detected / RIF Sensitive", 96.0, "active")));   // duplicate id inside the file
        var dry = migration.run(admin, "f1", export, true);
        assertThat(count(admin, "select count(*) from specialties.tb_dots_record")).isZero();
        var real = migration.run(admin, "f1", export, false);
        var e = real.entities().get(0);
        assertThat(real.reconciled()).isTrue();
        assertThat(e.source()).isEqualTo(10);
        assertThat(e.imported()).isEqualTo(2);
        assertThat(e.skippedExisting()).isEqualTo(1);
        assertThat(e.rejected()).isEqualTo(7);
        assertThat(dry.entities().get(0).imported()).isEqualTo(e.imported());
        assertThat(dry.entities().get(0).rejected()).isEqualTo(e.rejected());
        assertThat(e.rejections().stream().map(x -> x.id() + ":" + x.reason()).toList()).contains("tb-ghost:unknown patient", "tb-other-fac:patient is registered in another facility", "tb-nodate:enrollmentDate is required");
        assertThat(e.rejections()).noneMatch(x -> x.reason().contains("ZZ"));
        var again = migration.run(admin, "f1", export, false);
        assertThat(again.entities().get(0).imported()).isZero();
        assertThat(again.entities().get(0).skippedExisting()).isEqualTo(3);
        assertThat(count(admin, "select count(*) from specialties.tb_dots_record")).isEqualTo(2);
        assertThat(tx.execute(admin, () -> app.queryForObject("select enrolled_by_actor from specialties.tb_dots_record where id = 'tb-1'", String.class))).isEqualTo("legacy-import");
        assertThat(count(admin, "select count(*) from platform.migration_run where module = 'specialties-tb'")).isEqualTo(3);
        // isolation: other tenant sees nothing; roles and scope
        assertThat(count(ctx("ten_tb6", "admin", "*"), "select count(*) from specialties.tb_dots_record")).isZero();
        assertThatThrownBy(() -> migration.run(ctx("ten_tb5", "clinician", "*"), "f1", export, true)).extracting(x -> ((SpecialtiesException) x).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThatThrownBy(() -> migration.run(ctx("ten_tb5", "admin", "f2"), "f1", export, true)).extracting(x -> ((SpecialtiesException) x).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThatThrownBy(() -> migration.run(admin, " ", export, true)).extracting(x -> ((SpecialtiesException) x).kind()).isEqualTo(Kind.INVALID);
    }

    @Test
    void importerOverHttpReadsTheLocalStorageShape() throws Exception {
        var p = newPatient("ten_tb9", "f1");
        TenantContextHolder.set(ctx("ten_tb9", "admin", "*"));
        String json = "{\"facilityId\":\"f1\",\"dryRun\":false,\"data\":{\"tbRecords\":[{\"id\":\"tb-http\",\"patientId\":\"" + p.id() + "\",\"enrollmentDate\":\"2026-09-15\",\"phase\":\"Intensive (2HRZE)\",\"geneXpertStatus\":\"MTB Detected / RIF Sensitive\",\"adherencePct\":96,\"status\":\"active\"}]}}";
        JsonNode r = body(send("/api/v1/specialties/migrations/tb-dots", json, null).andExpect(status().isOk()));
        assertThat(r.get("entities").get(0).get("imported").asInt()).isEqualTo(1);
        TenantContextHolder.set(ctx("ten_tb9", "clinician", "*"));
        send("/api/v1/specialties/migrations/tb-dots", json, null).andExpect(status().isForbidden());
    }
}
