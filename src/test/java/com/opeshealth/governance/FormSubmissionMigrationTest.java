package com.opeshealth.governance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.governance.api.GovernanceProblemAdvice;
import com.opeshealth.governance.api.FormSubmissionMigrationController;
import com.opeshealth.governance.application.FormService;
import com.opeshealth.governance.application.FormSubmissionMigrationService;
import com.opeshealth.governance.application.FormSubmissionMigrationService.LegacyExport;
import com.opeshealth.governance.application.FormSubmissionMigrationService.LegacySubmission;
import com.opeshealth.governance.application.GovernanceException;
import com.opeshealth.governance.domain.Forms;
import com.opeshealth.governance.domain.Forms.Field;
import com.opeshealth.governance.domain.Forms.FieldType;
import com.opeshealth.governance.infrastructure.JdbcGovernanceRepository;
import com.opeshealth.governance.infrastructure.OutboxGovernanceEvents;
import com.opeshealth.governance.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcMigrationRuns;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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

/**
 * Legacy form submissions -> governance.form_submission on real PostgreSQL as the NOBYPASSRLS app role: seal re-hash (mismatch rejected, never re-sealed), counts,
 * reasons, dry run == real run, idempotent re-run, checksum, RLS read/write isolation, roles, audit row, HTTP. Fixtures are synthetic.
 */
class FormSubmissionMigrationTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static FormService forms;
    private static FormSubmissionMigrationService service;
    private static MockMvc mvc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(FormSubmissionMigrationTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE gm_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_g' || g, 'G' || g FROM generate_series(1, 5) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_g1', 'api.governance', true), ('ten_g4', 'api.governance', true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("gm_login", "postgres"), "gm_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        Clock clock = Clock.systemUTC();
        patients = new PatientService(tx, new com.opeshealth.patient_access.infrastructure.JdbcPatientRepository(app), new com.opeshealth.patient_access.infrastructure.OutboxPatientEvents(app), ClinicNumberFormat.legacy(clock), clock);
        var repo = new JdbcGovernanceRepository(app);
        var events = new OutboxGovernanceEvents(app);
        var dir = new PatientAccessPatientDirectory(patients);
        forms = new FormService(tx, repo, dir, events, null, clock);
        service = new FormSubmissionMigrationService(tx, repo, dir, events, new JdbcMigrationRuns(app));
        mvc = MockMvcBuilders.standaloneSetup(new FormSubmissionMigrationController(service, new JdbcTenantFeatureFlags(tx, app))).setControllerAdvice(new GovernanceProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext admin(String tenant, String... fac) { return new TenantContext(tenant, Set.of(fac), "mig-admin", Set.of("admin"), false); }

    private static String patient(String tenant, String facility, String name) {
        return patients.register(admin(tenant, "*"), facility, new Patient(null, null, null, null, name, 40, Patient.Gender.FEMALE, "+237600000098", "V", null, null, null, null, List.of(), List.of(), null, null, 0)).id();
    }

    private static int count(String tenant, String sql, Object... args) { return tx.execute(admin(tenant, "*"), () -> app.queryForObject(sql, Integer.class, args)); }

    private static List<String> counts(Reconciliation.Report r) { return r.entities().stream().map(e -> e.entity() + ":" + e.source() + "/" + e.imported() + "/" + e.skippedExisting() + "/" + e.rejected()).toList(); }

    private static String reasons(Reconciliation.Report r) { return r.entities().stream().flatMap(e -> e.rejections().stream()).map(x -> x.id() + ": " + x.reason()).reduce("", (a, b) -> a + "\n" + b); }

    private static void sane(Reconciliation.Report r) {
        assertThat(r.reconciled()).isTrue();
        for (var e : r.entities()) {
            assertThat(e.checksumMatch()).isTrue();
            assertThat(e.source()).isEqualTo(e.imported() + e.skippedExisting() + e.rejected());
            assertThat(e.rejections()).hasSize(e.rejected());
            assertThat(e.rejections()).allSatisfy(x -> assertThat(x.reason()).isNotBlank());
        }
    }

    private static String form(String tenant, String code) {
        var fields = List.of(new Field("i-score", "score", "Score", "Score", FieldType.NUMBER, true, List.of(), null, null, null),
                new Field("i-note", "note", "Note", "Note", FieldType.TEXT, false, List.of(), null, null, null));
        return forms.create(admin(tenant, "*"), new FormService.FormInput(code, "sec-1", 7, "Title " + code, "Titre " + code, fields, null), null).template().id();
    }

    private static final String AT = "2026-02-01T09:30:00.123Z";

    /** A legacy record whose hash is the server seal (good = true) or the TypeScript random placeholder. */
    private static LegacySubmission sub(String id, String formId, String code, String pid, Map<String, Object> values, String at, boolean good) {
        String hash = good ? Forms.seal(code, 1, pid, "Dr Synthetic", Instant.parse(at), values) : "SHA256-FRM-A1B2C3D";
        return new LegacySubmission(id, formId, code, "Title " + code, 1, "v1.0", pid, "Form Patient", "Dr Synthetic", at, values, hash);
    }

    private static Map<String, Object> vals(Object score) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("score", score);
        m.put("note", "synthetic");
        return m;
    }

    private static LegacyExport export(String formId, String pid, String otherPid) {
        String c = "FRM-A";
        LegacySubmission ok = sub("fsub-1", formId, c, pid, vals(7), AT, true);
        LegacySubmission tampered = new LegacySubmission("fsub-tamper", formId, c, "Title FRM-A", 1, "v1.0", pid, "Form Patient", "Dr Synthetic", AT, vals(9), ok.verificationHash());
        return new LegacyExport(List.of(
                ok,
                sub("fsub-2", formId, c, pid, vals(3), "2026-02-02T10:00:00Z", true),
                sub("fsub-1", formId, c, pid, vals(7), AT, true),                         // repeated in the file
                sub("fsub-random", formId, c, pid, vals(5), AT, false),                   // TypeScript random hash
                tampered,                                                                 // values changed after sealing
                sub("fsub-ghost", formId, c, "no-such-patient", vals(5), AT, true),
                sub("fsub-other", formId, c, otherPid, vals(5), AT, true),
                sub("fsub-noform", "form-none", c, pid, vals(5), AT, true),
                sub("fsub-time", formId, c, pid, vals(5), "last tuesday", false),
                sub("fsub-type", formId, c, pid, vals("high"), AT, true),                 // number field holds text
                new LegacySubmission("fsub-ver", formId, c, "Title FRM-A", 2, "v2.0", pid, "Form Patient", "Dr Synthetic", AT, vals(5), "x"),
                new LegacySubmission("bad id!", formId, c, "Title", 1, "v1.0", pid, "P", "Dr", AT, vals(1), "x")));
    }

    @Test
    void importsOnlyRecordsWhoseSealVerifiesAndIsIdempotent() {
        String t = "ten_g1";
        var c = admin(t, "*");
        String pid = patient(t, "fac_g", "Form Patient"), other = patient(t, "fac_other", "Elsewhere");
        String formId = form(t, "FRM-A");
        var export = export(formId, pid, other);

        var dry = service.run(c, "fac_g", export, true);
        assertThat(count(t, "select count(*) from governance.form_submission")).isZero();   // a dry run writes nothing
        assertThat(count(t, "select count(*) from platform.migration_run where module = 'governance' and dry_run")).isEqualTo(1);
        var real = service.run(c, "fac_g", export, false);
        assertThat(counts(dry)).isEqualTo(counts(real)).containsExactly("formSubmissions:12/2/1/9");
        sane(dry);
        sane(real);
        assertThat(reasons(real)).contains("fsub-random: seal mismatch", "fsub-tamper: seal mismatch", "fsub-ghost: unknown patient", "fsub-other", "another facility",
                "fsub-noform: unknown form", "fsub-time: invalid submittedAt", "fsub-type: score must be a number", "fsub-ver: unknown version 2", "invalid id");

        // stored verbatim: legacy id, hash, time and submitter; the stored row re-seals to the stored hash
        assertThat(count(t, "select count(*) from governance.form_submission where id = 'fsub-1' and submitted_at = '2026-02-01T09:30:00.123Z' and submitted_by_actor = 'Dr Synthetic' "
                + "and facility_id = 'fac_g' and locked_version = 1 and (values_json->>'score')::int = 7")).isEqualTo(1);
        var stored = tx.execute(c, () -> new JdbcGovernanceRepository(app).findSubmission(t, "fsub-1")).orElseThrow();
        assertThat(Forms.seal(stored.formCode(), stored.lockedVersion(), stored.patientId(), stored.submittedByActor(), stored.submittedAt(), stored.values())).isEqualTo(stored.verificationHash());

        var again = service.run(c, "fac_g", export, false);
        sane(again);
        assertThat(counts(again)).containsExactly("formSubmissions:12/0/3/9");
        assertThat(count(t, "select count(*) from governance.form_submission")).isEqualTo(2);
        assertThat(count(t, "select count(*) from platform.migration_run where module = 'governance' and not dry_run")).isEqualTo(2);
        assertThat(count(t, "select count(*) from platform.outbox_events where event_type = 'governance.migration.completed'")).isEqualTo(2);

        // RLS: another tenant reads nothing, cannot write into this tenant, and cannot use this tenant's forms or patients
        assertThat(count("ten_g2", "select count(*) from governance.form_submission")).isZero();
        assertThat(count("ten_g2", "select count(*) from platform.migration_run")).isZero();
        assertThatThrownBy(() -> tx.execute(admin("ten_g2", "*"), () -> app.update("insert into governance.form_submission (tenant_id, id, form_id, form_code, form_title, locked_version, locked_version_label, "
                + "patient_id, patient_name, submitted_by_actor, submitted_at, values_json, verification_hash) values ('ten_g1','x',?, 'FRM-A','t',1,'v1.0','p','n','a',now(),'{}','h')", formId))).isInstanceOf(Exception.class);
        var foreign = service.run(admin("ten_g2", "*"), "fac_g", export, false);
        assertThat(foreign.entities().get(0).imported()).isZero();
        assertThat(count(t, "select count(*) from governance.form_submission")).isEqualTo(2);

        assertThatThrownBy(() -> service.run(new TenantContext(t, Set.of("*"), "u", Set.of("clinician"), false), "fac_g", export, true)).isInstanceOf(GovernanceException.class).hasMessageContaining("role");
        assertThatThrownBy(() -> service.run(admin(t, "fac_x"), "fac_g", export, true)).isInstanceOf(GovernanceException.class).hasMessageContaining("facility");
        assertThatThrownBy(() -> service.run(c, " ", export, true)).isInstanceOf(GovernanceException.class);
    }

    @Test
    void migrationEndpointIsAdminOnlyAndFlagGated() throws Exception {
        String body = "{\"facilityId\":\"fac_h\",\"dryRun\":true,\"data\":{\"formSubmissions\":[{\"id\":\"fsub-h\",\"formId\":\"nope\",\"formCode\":\"X\",\"formTitle\":\"X\",\"lockedVersion\":1,"
                + "\"lockedVersionLabel\":\"v1.0\",\"patientId\":\"p\",\"patientName\":\"P\",\"submittedBy\":\"Dr\",\"submittedAt\":\"2026-02-01T00:00:00Z\",\"values\":{},\"verificationHash\":\"SHA256-FRM-X\"}],\"changelog\":[]}}";
        TenantContextHolder.set(admin("ten_g3", "*"));
        mvc.perform(post("/api/v1/governance/migrations/form-submissions").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isNotFound());
        TenantContextHolder.set(new TenantContext("ten_g4", Set.of("*"), "u", Set.of("clinician"), false));
        mvc.perform(post("/api/v1/governance/migrations/form-submissions").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        TenantContextHolder.set(admin("ten_g4", "*"));
        mvc.perform(post("/api/v1/governance/migrations/form-submissions").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk())
                .andExpect(jsonPath("$.module").value("governance")).andExpect(jsonPath("$.dryRun").value(true)).andExpect(jsonPath("$.reconciled").value(true))
                .andExpect(jsonPath("$.entities[0].rejected").value(1));
        mvc.perform(post("/api/v1/governance/migrations/form-submissions").contentType(MediaType.APPLICATION_JSON).content("{\"dryRun\":true,\"data\":{}}")).andExpect(status().isBadRequest());
    }
}
