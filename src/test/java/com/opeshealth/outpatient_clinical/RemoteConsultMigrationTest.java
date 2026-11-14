package com.opeshealth.outpatient_clinical;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.outpatient_clinical.api.OutpatientProblemAdvice;
import com.opeshealth.outpatient_clinical.api.RemoteConsultMigrationController;
import com.opeshealth.outpatient_clinical.application.OutpatientException;
import com.opeshealth.outpatient_clinical.application.RemoteConsultMigrationService;
import com.opeshealth.outpatient_clinical.domain.FollowUp;
import com.opeshealth.outpatient_clinical.infrastructure.JdbcConsultRepository;
import com.opeshealth.outpatient_clinical.infrastructure.JdbcOutpatientRepository;
import com.opeshealth.outpatient_clinical.infrastructure.OutboxOutpatientEvents;
import com.opeshealth.outpatient_clinical.infrastructure.PatientAccessPatientDirectory;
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
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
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
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Pass 6J (D211): legacy {@code state.remoteConsults} importer into outpatient_clinical.remote_consult. Real PostgreSQL as a NOBYPASSRLS role; synthetic data only.
 */
class RemoteConsultMigrationTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static JdbcOutpatientRepository outpatient;
    private static RemoteConsultMigrationService mig;
    private static MockMvc mvc;
    private static final JsonMapper JSON = JsonMapper.builder().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(RemoteConsultMigrationTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE rc6j_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_rc' || g, 'RC' || g FROM generate_series(1, 9) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_rc1', 'api.outpatient_clinical', true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("rc6j_login", "postgres"), "rc6j_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        outpatient = new JdbcOutpatientRepository(app);
        mig = new RemoteConsultMigrationService(tx, new JdbcConsultRepository(app), outpatient, new PatientAccessPatientDirectory(patients), new OutboxOutpatientEvents(app),
                new JdbcMigrationRuns(app));
        mvc = MockMvcBuilders.standaloneSetup(new RemoteConsultMigrationController(mig, new JdbcTenantFeatureFlags(tx, app)))
                .setControllerAdvice(new OutpatientProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    // ---- helpers ----------------------------------------------------------------------------------------------------------
    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac.length == 0 ? new String[] {"*"} : fac), "dev-" + role, Set.of(role), false); }

    private static TenantContext admin(String tenant, String... fac) { return ctx(tenant, "admin", fac); }

    private static String patient(String tenant, String facility, String name) {
        return patients.register(admin(tenant), facility, new Patient(null, null, null, null, name, 40, Patient.Gender.FEMALE, "+237600000066", "V", null, null, null, null, List.of(), List.of(), null, null, 0)).id();
    }

    private static int count(String tenant, String sql, Object... args) { return tx.execute(admin(tenant), () -> app.queryForObject(sql, Integer.class, args)); }

    private static List<String> counts(Reconciliation.Report r) {
        return r.entities().stream().map(e -> e.entity() + ":" + e.source() + "/" + e.imported() + "/" + e.skippedExisting() + "/" + e.rejected()).toList();
    }

    private static List<String> reasons(Reconciliation.Report r) {
        return r.entities().stream().flatMap(e -> e.rejections().stream()).map(x -> x.id() + ": " + x.reason()).toList();
    }

    private static void assertReconciled(Reconciliation.Report r) {
        assertThat(r.reconciled()).isTrue();
        for (var e : r.entities()) {
            assertThat(e.checksumMatch()).isTrue();
            assertThat(e.source()).isEqualTo(e.imported() + e.skippedExisting() + e.rejected());
            assertThat(e.rejections()).hasSize(e.rejected());
            assertThat(e.rejections()).allSatisfy(x -> assertThat(x.reason()).isNotBlank());
        }
    }

    private static void assertRejected(Reconciliation.Report r, String id, String reasonPart) {
        assertThat(reasons(r)).anySatisfy(s -> assertThat(s).startsWith(id + ": ").contains(reasonPart));
    }

    private static Map<String, Object> o(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private static Map<String, Object> rc(String id, String pid, String status, String priority) {
        return o("id", id, "patientId", pid, "patientName", "Synthetic Patient", "requestingClinician", "Dr Synthetic", "consultantName", "Dr Remote", "priority", priority,
                "requestedAt", "2026-03-01T08:30:00.000Z", "status", status, "reason", "Synthetic consult reason " + id, "meetingUrl", "https://meet.example.test/" + id,
                "consultationType", "video");
    }

    private static Map<String, Object> with(Map<String, Object> m, Object... kv) {
        Map<String, Object> c = new LinkedHashMap<>(m);
        for (int i = 0; i < kv.length; i += 2) c.put((String) kv[i], kv[i + 1]);
        return c;
    }

    private static RemoteConsultMigrationService.LegacyExport export(List<Map<String, Object>> rows) {
        return JSON.readValue(JSON.writeValueAsString(o("remoteConsults", rows, "patients", List.of(o("ignored", true)))), RemoteConsultMigrationService.LegacyExport.class);
    }

    // ================================================================================================================================
    @Test
    void importsMapsFieldsRejectsWithReasonsDryRunEqualsRealRunAndReRunIsIdempotent() {
        String t = "ten_rc2";
        String pid = patient(t, "fac_a", "Synthetic Patient"), other = patient(t, "fac_b", "Elsewhere Patient");
        tx.execute(admin(t), () -> {
            outpatient.insertFollowUp(t, new FollowUp("fu-1", "fac_a", pid, "Synthetic Patient", "+237600000066", null, FollowUp.Origin.BULK, LocalDate.parse("2026-03-10"), "Review",
                    "Nurse N", FollowUp.Status.PENDING, null, List.of(), 1), "test");
            return null;
        });
        var rows = List.of(
                with(rc("rc-1", pid, "completed", "urgent"), "durationMinutes", 25, "consultationNotes", "Synthetic notes", "completedAt", "2026-03-01T09:10:00.000Z", "clinicNumber", "CN-LEG-1"),
                rc("rc-2", pid, "queued", "routine"),
                with(rc("rc-3", pid, "completed", "emergency"), "consultationType", "audio"),                 // completed without completedAt: the domain does not require it
                with(rc("rc-4", pid, "active", "routine"), "followUpId", "fu-1", "consultationType", null),
                rc("rc-1", pid, "completed", "urgent"),                                                      // repeated in the file -> skipped
                rc("rc-badstatus", pid, "pending", "routine"),
                rc("rc-badprio", pid, "queued", "high"),
                with(rc("rc-badtype", pid, "queued", "routine"), "consultationType", "chat"),
                with(rc("rc-badts", pid, "queued", "routine"), "requestedAt", "yesterday"),
                with(rc("rc-nots", pid, "queued", "routine"), "requestedAt", null),
                with(rc("rc-badcomp", pid, "completed", "routine"), "completedAt", "2026-13-01"),
                with(rc("rc-frac", pid, "completed", "routine"), "durationMinutes", 12.5),
                with(rc("rc-zero", pid, "completed", "routine"), "durationMinutes", 0),
                with(rc("rc-noreason", pid, "queued", "routine"), "reason", " "),
                with(rc("rc-noclin", pid, "queued", "routine"), "requestingClinician", null),
                rc("rc-unknown", "no-such-patient", "queued", "routine"),
                rc("rc-otherfac", other, "queued", "routine"),
                with(rc("rc-nofu", pid, "queued", "routine"), "followUpId", "fu-missing"),
                rc("bad id!", pid, "queued", "routine"));
        var ex = export(rows);
        var c = admin(t);

        var dry = mig.run(c, "fac_a", ex, true);
        assertThat(count(t, "select count(*) from outpatient_clinical.remote_consult")).isZero();
        assertThat(count(t, "select count(*) from platform.outbox_events where event_type like 'outpatient_clinical.remote_consult%'")).isZero();
        var real = mig.run(c, "fac_a", ex, false);
        assertThat(counts(real)).isEqualTo(counts(dry)).containsExactly("remoteConsults:19/4/1/14");
        assertThat(dry.dryRun()).isTrue();
        assertReconciled(dry);
        assertReconciled(real);
        assertRejected(real, "rc-badstatus", "invalid value 'PENDING' for Status");
        assertRejected(real, "rc-badprio", "invalid value 'HIGH' for Priority");
        assertRejected(real, "rc-badtype", "invalid value 'CHAT' for Type");
        assertRejected(real, "rc-badts", "invalid requestedAt");
        assertRejected(real, "rc-nots", "requestedAt is required");
        assertRejected(real, "rc-badcomp", "invalid completedAt");
        assertRejected(real, "rc-frac", "whole number");
        assertRejected(real, "rc-zero", "must be positive");
        assertRejected(real, "rc-noreason", "reason is required");
        assertRejected(real, "rc-noclin", "requestingClinician is required");
        assertRejected(real, "rc-unknown", "unknown patient");
        assertRejected(real, "rc-otherfac", "another facility");
        assertRejected(real, "rc-nofu", "unknown follow-up");
        assertRejected(real, "bad id!", "invalid id");

        // field-by-field mapping; legacy actor in created_by; requesting clinician kept as the display value
        assertThat(count(t, "select count(*) from outpatient_clinical.remote_consult where id = 'rc-1' and facility_id = 'fac_a' and patient_id = ? and patient_name = 'Synthetic Patient'"
                + " and clinic_number = 'CN-LEG-1' and requesting_clinician = 'Dr Synthetic' and consultant_name = 'Dr Remote' and priority = 'urgent' and status = 'completed'"
                + " and reason = 'Synthetic consult reason rc-1' and meeting_url = 'https://meet.example.test/rc-1' and consultation_type = 'video' and duration_minutes = 25"
                + " and consultation_notes = 'Synthetic notes' and follow_up_id is null and requested_at = '2026-03-01T08:30:00Z' and completed_at = '2026-03-01T09:10:00Z'"
                + " and created_by = 'legacy-import' and version = 1", pid)).isEqualTo(1);
        assertThat(count(t, "select count(*) from outpatient_clinical.remote_consult where id = 'rc-2' and clinic_number is not null and completed_at is null and status = 'queued'")).isEqualTo(1);
        assertThat(count(t, "select count(*) from outpatient_clinical.remote_consult where id = 'rc-3' and status = 'completed' and completed_at is null and consultation_type = 'audio'")).isEqualTo(1);
        assertThat(count(t, "select count(*) from outpatient_clinical.remote_consult where id = 'rc-4' and follow_up_id = 'fu-1' and consultation_type is null")).isEqualTo(1);
        // counts-only completion event on the real run only; no per-record events
        assertThat(count(t, "select count(*) from platform.outbox_events where event_type = 'outpatient_clinical.remote_consult_migration.completed'")).isEqualTo(1);
        assertThat(count(t, "select count(*) from platform.outbox_events where event_type = 'outpatient_clinical.remote_consult.requested'")).isZero();
        // audit: one migration_run row per run, dry runs too
        assertThat(count(t, "select count(*) from platform.migration_run where module = 'outpatient_clinical'")).isEqualTo(2);
        assertThat(count(t, "select count(*) from platform.migration_run where module = 'outpatient_clinical' and dry_run")).isEqualTo(1);

        // the record moves on after import (status update); a re-run skips it and never overwrites it, and still reconciles
        tx.execute(c, () -> { app.update("update outpatient_clinical.remote_consult set status = 'canceled', version = 2 where tenant_id = ? and id = 'rc-2'", t); return null; });
        var again = mig.run(c, "fac_a", ex, false);
        assertThat(counts(again)).containsExactly("remoteConsults:19/0/5/14");
        assertReconciled(again);
        assertThat(count(t, "select count(*) from outpatient_clinical.remote_consult where id = 'rc-2' and status = 'canceled' and version = 2")).isEqualTo(1);
        assertThat(count(t, "select count(*) from outpatient_clinical.remote_consult")).isEqualTo(4);
        var againDry = mig.run(c, "fac_a", ex, true);
        assertThat(counts(againDry)).isEqualTo(counts(again));

        // same id for another patient -> rejected, never overwritten
        String pid2 = patient(t, "fac_a", "Second Synthetic");
        var clash = mig.run(c, "fac_a", export(List.of(rc("rc-1", pid2, "queued", "routine"))), false);
        assertThat(counts(clash)).containsExactly("remoteConsults:1/0/0/1");
        assertRejected(clash, "rc-1", "id already exists for another patient");
        assertThat(count(t, "select count(*) from outpatient_clinical.remote_consult where id = 'rc-1' and patient_id = ?", pid)).isEqualTo(1);
        // within one file: first occurrence wins, a later one for another patient is rejected
        var inFile = mig.run(c, "fac_a", export(List.of(rc("rc-9", pid, "queued", "routine"), rc("rc-9", pid2, "queued", "routine"))), true);
        assertThat(counts(inFile)).containsExactly("remoteConsults:2/1/0/1");
    }

    @Test
    void requiresAdminFacilityAndScope() {
        String t = "ten_rc3";
        var ex = export(List.of());
        assertThatThrownBy(() -> mig.run(ctx(t, "clinician"), "fac_a", ex, true)).isInstanceOf(OutpatientException.class).hasMessageContaining("role not permitted");
        assertThatThrownBy(() -> mig.run(admin(t), " ", ex, true)).isInstanceOf(OutpatientException.class).hasMessageContaining("facilityId is required");
        assertThatThrownBy(() -> mig.run(admin(t, "fac_x"), "fac_a", ex, true)).isInstanceOf(OutpatientException.class).hasMessageContaining("facility not allowed");
        var big = new ArrayList<Map<String, Object>>();
        for (int i = 0; i <= Reconciliation.MAX_RECORDS; i++) big.add(o("id", "x" + i));
        assertThatThrownBy(() -> mig.run(admin(t), "fac_a", export(big), true)).isInstanceOf(OutpatientException.class).hasMessageContaining("at most");
        assertThat(count(t, "select count(*) from platform.migration_run")).isZero();
        // an empty export still reconciles and is audited
        var empty = mig.run(admin(t), "fac_a", ex, true);
        assertThat(counts(empty)).containsExactly("remoteConsults:0/0/0/0");
        assertThat(empty.reconciled()).isTrue();
        assertThat(count(t, "select count(*) from platform.migration_run")).isEqualTo(1);
    }

    @Test
    void rlsIsolatesReadsAndWritesBetweenTenants() {
        String a = "ten_rc4", b = "ten_rc5";
        String pa = patient(a, "fac_a", "Tenant A Patient");
        mig.run(admin(a), "fac_a", export(List.of(rc("rc-rls", pa, "queued", "routine"))), false);
        assertThat(count(a, "select count(*) from outpatient_clinical.remote_consult")).isEqualTo(1);
        assertThat(count(b, "select count(*) from outpatient_clinical.remote_consult")).isZero();
        assertThat(count(b, "select count(*) from platform.migration_run")).isZero();
        // tenant B cannot import tenant A's patient (not visible through the directory), and cannot see or reuse the id
        String pb = patient(b, "fac_a", "Tenant B Patient");
        var r = mig.run(admin(b), "fac_a", export(List.of(rc("rc-x", pa, "queued", "routine"), rc("rc-rls", pb, "queued", "routine"))), false);
        assertThat(counts(r)).containsExactly("remoteConsults:2/1/0/1");
        assertRejected(r, "rc-x", "unknown patient");
        assertThat(count(b, "select count(*) from outpatient_clinical.remote_consult where id = 'rc-rls' and patient_id = ?", pb)).isEqualTo(1);
        assertThat(count(a, "select count(*) from outpatient_clinical.remote_consult where id = 'rc-rls' and patient_id = ?", pa)).isEqualTo(1);
        // write isolation: inserting a row for another tenant is refused by the policy
        assertThatThrownBy(() -> tx.execute(admin(b), () -> app.update("insert into outpatient_clinical.remote_consult (tenant_id, id, patient_id, patient_name, requesting_clinician, priority, status, "
                + "reason, requested_at, created_by) values (?, 'rc-evil', 'p', 'n', 'c', 'routine', 'queued', 'r', ?, 'x')", a, java.sql.Timestamp.from(Instant.now())))).rootCause()
                .hasMessageContaining("row-level security");
        assertThat(tx.execute(admin(b), () -> app.update("update outpatient_clinical.remote_consult set status = 'canceled' where tenant_id = ?", a))).isZero();
        assertThat(count(a, "select count(*) from outpatient_clinical.remote_consult where status = 'queued'")).isEqualTo(1);
    }

    @Test
    void httpIsFlaggedAdminOnlyAndReturnsTheReport() throws Exception {
        String pid = patient("ten_rc1", "fac_a", "Http Patient");
        String body = JSON.writeValueAsString(o("facilityId", "fac_a", "dryRun", true, "data", o("remoteConsults", List.of(rc("rc-http", pid, "queued", "routine")))));
        TenantContextHolder.set(admin("ten_rc6"));                           // flag OFF => 404
        mvc.perform(post("/api/v1/outpatient-clinical/migrations/remote-consults").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isNotFound());
        TenantContextHolder.set(ctx("ten_rc1", "clinician"));                // flag ON, wrong role => 403
        mvc.perform(post("/api/v1/outpatient-clinical/migrations/remote-consults").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        TenantContextHolder.set(admin("ten_rc1"));
        mvc.perform(post("/api/v1/outpatient-clinical/migrations/remote-consults").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk())
                .andExpect(jsonPath("$.dryRun").value(true)).andExpect(jsonPath("$.reconciled").value(true))
                .andExpect(jsonPath("$.entities[0].entity").value("remoteConsults")).andExpect(jsonPath("$.entities[0].imported").value(1));
        assertThat(count("ten_rc1", "select count(*) from outpatient_clinical.remote_consult")).isZero();
    }
}
