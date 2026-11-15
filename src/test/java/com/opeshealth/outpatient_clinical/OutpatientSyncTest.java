package com.opeshealth.outpatient_clinical;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.outpatient_clinical.application.EncounterService;
import com.opeshealth.outpatient_clinical.application.FollowUpService;
import com.opeshealth.outpatient_clinical.application.TriageService;
import com.opeshealth.outpatient_clinical.infrastructure.JdbcOutpatientRepository;
import com.opeshealth.outpatient_clinical.infrastructure.OutboxOutpatientEvents;
import com.opeshealth.outpatient_clinical.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.outpatient_clinical.infrastructure.sync.OutpatientSyncHandlers;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.application.SyncService;
import com.opeshealth.platform.application.SyncService.Change;
import com.opeshealth.platform.application.SyncService.Result;
import com.opeshealth.platform.application.SyncService.Status;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.CallerTransaction;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import tools.jackson.databind.json.JsonMapper;

/** Offline sync for outpatient_clinical: platform SyncService + real handlers (joined to the batch transaction) on PostgreSQL as the NOBYPASSRLS role. */
class OutpatientSyncTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static SyncService sync;
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(OutpatientSyncTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE os_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_s' || g, 'S' || g FROM generate_series(1, 8) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) SELECT 'ten_s' || g, 'api.outpatient_clinical', true FROM generate_series(1, 7) g");   // D251; ten_s8 OFF
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("os_login", "postgres"), "os_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        var repo = new JdbcOutpatientRepository(app);
        var dir = new PatientAccessPatientDirectory(patients);
        var events = new OutboxOutpatientEvents(app);
        var idem = new JdbcIdempotencyKeys(app);
        var joined = new CallerTransaction();
        var handlers = OutpatientSyncHandlers.of(new TriageService(joined, repo, dir, events, idem, CLOCK).withGates(com.opeshealth.platform.TestGates.on(com.opeshealth.platform.domain.ClinicalGate.TRIAGE_SCORING, com.opeshealth.platform.domain.ClinicalGate.DECISION_SUPPORT_ALERTS)), new EncounterService(joined, repo, dir, events, idem, CLOCK), new FollowUpService(joined, repo, dir, events, CLOCK),
                JsonMapper.builder().build(), new com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags(joined, app));
        sync = new SyncService(tx, app, SyncService.DEFAULT_REVIEW_ENTITIES, 100, handlers);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role) { return new TenantContext(tenant, Set.of("*"), "dev-" + role, Set.of(role), false); }

    private static Patient patient(String tenant) {
        return patients.register(ctx(tenant, "admin"), "fac_s", new Patient(null, null, null, null, "Sync Patient", 35, Patient.Gender.FEMALE, "+237600000080", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    private static Change ch(String op, String entity, String id, long base, String action, String payload) { return new Change(op, entity, id, "fac_s", base, action, payload); }

    private static int count(TenantContext c, String sql, Object... a) { return tx.execute(c, () -> app.queryForObject(sql, Integer.class, a)); }

    private static String triageJson(String pid) {
        return "{\"patientId\":\"" + pid + "\",\"reasonForVisit\":\"Fever\",\"symptoms\":[\"fever\"],\"durationValue\":2,\"durationUnit\":\"days\",\"tookPriorMedication\":false,\"painScore\":3,\"vitals\":{\"heartRate\":80}}";
    }

    private static String encounterJson(String pid, boolean followUp) {
        return "{\"patientId\":\"" + pid + "\",\"clinicianName\":\"Dr S\",\"clinicianRole\":\"doctor\",\"chiefComplaint\":\"Cough\",\"examinationNotes\":\"clear\",\"primaryDiagnosis\":\"URTI\",\"labTests\":[],\"prescriptions\":[],"
                + "\"followUpRequired\":" + followUp + (followUp ? ",\"followUpDate\":\"2030-01-01\",\"followUpReason\":\"review\"" : "") + "}";
    }

    @Test
    void preconsultSyncCreatesOnceAndReplaysAreIdempotent() {
        var c = ctx("ten_s1", "clinician");
        var p = patient("ten_s1");
        Change create = ch("op-1", "preconsult", "dev-pre-1", 0, "UPSERT", triageJson(p.id()));
        assertThat(sync.push(c, List.of(create)).get(0).status()).isEqualTo(Status.APPLIED);
        assertThat(sync.push(c, List.of(create)).get(0).status()).isEqualTo(Status.DUPLICATE);                         // same opId
        Result again = sync.push(c, List.of(ch("op-2", "preconsult", "dev-pre-1", 0, "UPSERT", triageJson(p.id())))).get(0);   // new opId, same record
        assertThat(again.status()).isIn(Status.APPLIED, Status.CONFLICT);
        assertThat(count(c, "select count(*) from outpatient_clinical.preconsult")).isEqualTo(1);
        assertThat(count(c, "select count(*) from outpatient_clinical.triage_vitals")).isEqualTo(1);
    }

    @Test
    void encounterSyncRecordsEncounterFollowUpAndEventAndRejectionsDoNotAbortTheBatch() {
        var c = ctx("ten_s2", "clinician");
        var p = patient("ten_s2");
        List<Result> rs = sync.push(c, List.of(
                ch("op-b1", "encounter", "dev-enc-bad", 0, "UPSERT", encounterJson("no-such-patient", false)),
                ch("op-b2", "encounter", "dev-enc-1", 0, "UPSERT", encounterJson(p.id(), true)),
                ch("op-b3", "encounter", "dev-enc-junk", 0, "UPSERT", "{not json"),
                ch("op-b4", "encounter", "dev-enc-2", 0, "DELETE", "{}")));
        assertThat(rs.stream().map(Result::status).toList()).containsExactly(Status.REJECTED, Status.APPLIED, Status.REJECTED, Status.REJECTED);
        assertThat(count(c, "select count(*) from outpatient_clinical.encounter")).isEqualTo(1);
        assertThat(count(c, "select count(*) from outpatient_clinical.follow_up")).isEqualTo(1);
        assertThat(count(c, "select count(*) from platform.outbox_events where event_type = 'outpatient_clinical.encounter.recorded'")).isEqualTo(1);
    }

    @Test
    void followUpStatusSyncsAndWrongRoleIsRejected() {
        var c = ctx("ten_s3", "clinician");
        var p = patient("ten_s3");
        sync.push(c, List.of(ch("op-f1", "encounter", "dev-enc-f", 0, "UPSERT", encounterJson(p.id(), true))));
        String fu = tx.execute(c, () -> app.queryForObject("select id from outpatient_clinical.follow_up", String.class));
        assertThat(sync.push(c, List.of(ch("op-f2", "follow_up", fu, 0, "UPSERT", "{\"status\":\"contacted\",\"note\":\"called\"}"))).get(0).status()).isEqualTo(Status.APPLIED);
        assertThat(count(c, "select count(*) from outpatient_clinical.follow_up where status = 'contacted'")).isEqualTo(1);
        assertThat(sync.push(c, List.of(ch("op-f3", "follow_up", fu, 1, "DELETE", "{}"))).get(0).status()).isEqualTo(Status.REJECTED);
        assertThat(sync.push(ctx("ten_s3", "nurse"), List.of(ch("op-f4", "preconsult", "dev-pre-x", 0, "UPSERT", triageJson(p.id())))).get(0).status()).isEqualTo(Status.REJECTED);
    }

    @Test
    void facilityMismatchInsideABatchIsRejectedWithoutRollingBackTheBatch() {
        var admin = ctx("ten_s6", "admin");
        var other = patients.register(admin, "fac_other", new Patient(null, null, null, null, "Elsewhere", 40, Patient.Gender.MALE, "+237600000081", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
        var own = patient("ten_s6");
        var restricted = new TenantContext("ten_s6", Set.of("fac_s"), "dev-clin", Set.of("clinician"), false);   // may NOT see fac_other patients
        List<Result> rs = sync.push(restricted, List.of(
                ch("op-m1", "preconsult", "dev-pre-m1", 0, "UPSERT", triageJson(own.id())),
                ch("op-m2", "preconsult", "dev-pre-m2", 0, "UPSERT", triageJson(other.id())),
                ch("op-m3", "preconsult", "dev-pre-m3", 0, "UPSERT", triageJson(own.id()))));
        assertThat(rs.stream().map(Result::status).toList()).containsExactly(Status.APPLIED, Status.REJECTED, Status.APPLIED);
        assertThat(count(admin, "select count(*) from outpatient_clinical.preconsult")).isEqualTo(2);   // the batch committed; only the mismatching change was refused
    }

    @Test
    void tenantIsolation() {
        var a = ctx("ten_s4", "clinician");
        var p = patient("ten_s4");
        sync.push(a, List.of(ch("op-t1", "preconsult", "dev-pre-t", 0, "UPSERT", triageJson(p.id()))));
        var other = ctx("ten_s5", "clinician");
        assertThat(count(other, "select count(*) from outpatient_clinical.preconsult")).isZero();
        assertThat(sync.push(other, List.of(ch("op-t2", "preconsult", "dev-pre-t2", 0, "UPSERT", triageJson(p.id())))).get(0).status()).isEqualTo(Status.REJECTED);   // other tenant's patient is invisible
    }

    // D251: with api.outpatient_clinical OFF every outpatient sync change is rejected and nothing is written (intentional behaviour change)
    @Test
    void flagOffRejectsPreconsultEncounterAndFollowUp() {
        var c = ctx("ten_s8", "clinician");
        List<Result> rs = sync.push(c, List.of(
                ch("op-off1", "preconsult", "dev-off-1", 0, "UPSERT", "{}"),
                ch("op-off2", "encounter", "dev-off-2", 0, "UPSERT", "{}"),
                ch("op-off3", "follow_up", "dev-off-3", 0, "UPSERT", "{}"),
                ch("op-off4", "encounter", "dev-off-4", 0, "DELETE", "{}")));
        assertThat(rs).allSatisfy(r -> {
            assertThat(r.status()).isEqualTo(Status.REJECTED);
            assertThat(r.detail()).contains("not enabled");
        });
        assertThat(tx.execute(c, () -> app.queryForObject("select count(*) from platform.sync_records", Integer.class))).isZero();
    }
}
