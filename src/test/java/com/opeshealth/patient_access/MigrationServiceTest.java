package com.opeshealth.patient_access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.MigrationService;
import com.opeshealth.patient_access.application.MigrationService.EntityReport;
import com.opeshealth.patient_access.application.MigrationService.LegacyExport;
import com.opeshealth.patient_access.application.MigrationService.Report;
import com.opeshealth.patient_access.application.PatientAccessException;
import com.opeshealth.patient_access.application.PatientAccessException.Kind;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcInsuranceRepository;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.domain.TenantContext;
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
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** Legacy browser export -> typed tables: counts, rejections, idempotency, preserved numbers, counter advance, checksums, dry run, audit. */
class MigrationServiceTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static MigrationService migration;
    private static PatientService patients;
    private static final JsonMapper JSON = JsonMapper.builder().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();   // as Spring Boot configures it

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(MigrationServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE mg_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_m' || g, 'M' || g FROM generate_series(1, 12) g");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("mg_login", "postgres"), "mg_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var events = new OutboxPatientEvents(app);
        var pr = new JdbcPatientRepository(app);
        var ir = new JdbcInsuranceRepository(app);
        patients = new PatientService(tx, pr, events, ClinicNumberFormat.legacy(Clock.systemUTC()), Clock.systemUTC());
        migration = new MigrationService(tx, pr, ir, events, Clock.systemUTC());
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext admin(String tenant, String... fac) { return new TenantContext(tenant, Set.of(fac), "mig-admin", Set.of("admin"), false); }

    private static String patient(String id, String number, String name, String extra) {
        return "{\"id\":\"" + id + "\",\"clinicNumber\":\"" + number + "\",\"fullName\":\"" + name + "\",\"age\":30,\"gender\":\"female\",\"phone\":\"+237600000020\","
                + "\"village\":\"Legacy Village\",\"knownAllergies\":[\"penicillin\"],\"chronicConditions\":[],\"registeredAt\":\"2026-03-04T08:15:00.000Z\"" + extra + "}";
    }

    /** Looks like offlineDb.exportJson(): the whole state, with keys this importer must ignore. */
    private static LegacyExport export(String patientsJson, String policiesJson, String verificationsJson) throws Exception {
        String json = "{\"patients\":[" + patientsJson + "],\"policies\":[" + policiesJson + "],\"verificationLogs\":[" + verificationsJson + "],"
                + "\"inventory\":[{\"id\":\"inv-1\"}],\"changelog\":[],\"isSimulatedOffline\":false,\"currentUser\":{\"id\":\"u-1\"}}";
        return JSON.readValue(json, LegacyExport.class);
    }

    private static EntityReport ent(Report r, String name) { return r.entities().stream().filter(e -> e.entity().equals(name)).findFirst().orElseThrow(); }

    private static final String P_OK = patient("p-101", "MC-2026-085", "Alice Legacy", ",\"coordinates\":{\"lat\":4.0512345678,\"lng\":9.7678912345}")
            + "," + patient("p-102", "MC-2026-0100", "Bob Legacy", "")
            + "," + patient("p-103", "MC-2026-0101x", "Bad Gender", "").replace("female", "robot")
            + "," + patient("p-104", "MC-2026-085", "Duplicate Number", "")
            + "," + patient("p-105", "MC-2026-0102", "No Age", "").replace("\"age\":30,", "")
            + "," + patient("p-106", "MC-2026-0103", "X".repeat(300), "")
            + "," + patient("p-101", "MC-2026-085", "Alice Legacy", ",\"coordinates\":{\"lat\":4.0512345678,\"lng\":9.7678912345}");
    private static final String POL = "{\"id\":\"pol-1\",\"patientId\":\"p-101\",\"provider\":\"CNPS\",\"policyNumber\":\"CN-1\",\"expiryDate\":\"2027-03-01\",\"coverageLevel\":\"Premium\",\"status\":\"active\",\"lastVerifiedAt\":\"2026-03-05T09:00:00.000Z\"},"
            + "{\"id\":\"pol-2\",\"patientId\":\"p-999\",\"provider\":\"NSIA\",\"policyNumber\":\"N-2\",\"expiryDate\":\"2027-03-01\",\"coverageLevel\":\"Standard\",\"status\":\"active\"},"
            + "{\"id\":\"pol-3\",\"patientId\":\"p-101\",\"provider\":\"CNPS\",\"policyNumber\":\"CN-1\",\"expiryDate\":\"2027-03-01\",\"coverageLevel\":\"Standard\",\"status\":\"active\"},"
            + "{\"id\":\"pol-4\",\"patientId\":\"p-102\",\"provider\":\"Unknown Insurer\",\"policyNumber\":\"U-1\",\"expiryDate\":\"2027-03-01\",\"coverageLevel\":\"Standard\",\"status\":\"active\"}";
    private static final String VER = "{\"id\":\"v-1\",\"policyId\":\"pol-1\",\"timestamp\":\"2026-03-05T09:00:00.000Z\",\"status\":\"verified\",\"message\":\"Manual override: Verified via paper certificate\",\"verifiedBy\":\"Nurse Legacy\",\"isOfflineOverride\":true},"
            + "{\"id\":\"v-2\",\"policyId\":\"pol-404\",\"timestamp\":\"2026-03-05T09:00:00.000Z\",\"status\":\"verified\",\"message\":\"x\",\"verifiedBy\":\"y\",\"isOfflineOverride\":false}";

    @Test
    void importReportsCountsRejectionsAndReconcilesByChecksum() throws Exception {
        TenantContext c = admin("ten_m1", "*");
        Report r = migration.run(c, "fac_mig1", export(P_OK, POL, VER), false);
        EntityReport pr = ent(r, "patients");
        assertThat(pr.source()).isEqualTo(7);
        assertThat(pr.imported()).isEqualTo(2);
        assertThat(pr.skippedExisting()).isEqualTo(1);                 // the repeated p-101
        assertThat(pr.rejected()).isEqualTo(4);
        assertThat(pr.rejections()).extracting(x -> x.id()).containsExactlyInAnyOrder("p-103", "p-104", "p-105", "p-106");
        assertThat(pr.rejections().stream().filter(x -> x.id().equals("p-104")).findFirst().orElseThrow().reason()).contains("already used");
        assertThat(pr.checksumMatch()).isTrue();
        assertThat(pr.sourceChecksum()).isEqualTo(pr.targetChecksum()).hasSize(64);
        EntityReport pol = ent(r, "policies");
        assertThat(List.of(pol.source(), pol.imported(), pol.skippedExisting(), pol.rejected())).containsExactly(4, 1, 0, 3);
        assertThat(pol.rejections().stream().map(x -> x.reason()).toList()).anyMatch(s -> s.contains("unknown patient")).anyMatch(s -> s.contains("already has that policy"));
        EntityReport ver = ent(r, "verificationLogs");
        assertThat(List.of(ver.source(), ver.imported(), ver.rejected())).containsExactly(2, 1, 1);
        assertThat(r.reconciled()).isTrue();
        assertThat(r.dryRun()).isFalse();
    }

    @Test
    void legacyNumbersTimesAndNormalisedCoordinatesArePreservedAndTheCounterAdvances() throws Exception {
        TenantContext c = admin("ten_m2", "*");
        migration.run(c, "fac_mig2", export(P_OK, POL, VER), false);
        Patient alice = patients.get(c, "p-101");
        assertThat(alice.clinicNumber()).isEqualTo("MC-2026-085");
        assertThat(alice.registeredAt()).isEqualTo(java.time.Instant.parse("2026-03-04T08:15:00Z"));
        assertThat(alice.coordinates()).isEqualTo(new Patient.Coordinates(4.051235, 9.767891));   // normalised to the column's 6 decimals
        assertThat(alice.facilityId()).isEqualTo("fac_mig2");
        assertThat(alice.knownAllergies()).containsExactly("penicillin");
        // highest imported number is ...0100 -> the next new registration must be 0101, never a duplicate
        Patient fresh = patients.register(c, "fac_mig2", new Patient(null, null, null, null, "Fresh After Import", 20, Patient.Gender.MALE, "+237600000021", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
        assertThat(fresh.clinicNumber()).endsWith("-0101");
        // historical verification log keeps its original verifier text
        var verifier = tx.execute(c, () -> app.queryForObject("select verified_by from patient_access.insurance_verification where id = 'v-1'", String.class));
        assertThat(verifier).isEqualTo("Nurse Legacy");
    }

    @Test
    void rerunningIsIdempotentAndNeverOverwritesOrLowersTheCounter() throws Exception {
        TenantContext c = admin("ten_m3", "*");
        migration.run(c, "fac_mig3", export(P_OK, POL, VER), false);
        int before = tx.execute(c, () -> app.queryForObject("select count(*) from patient_access.patient where facility_id = 'fac_mig3'", Integer.class));
        Report again = migration.run(c, "fac_mig3", export(P_OK, POL, VER), false);
        assertThat(ent(again, "patients").imported()).isZero();
        assertThat(ent(again, "patients").skippedExisting()).isEqualTo(3);    // p-101 twice + p-102
        assertThat(ent(again, "policies").imported()).isZero();
        assertThat(ent(again, "verificationLogs").imported()).isZero();
        assertThat(again.reconciled()).isTrue();
        assertThat(tx.execute(c, () -> app.queryForObject("select count(*) from patient_access.patient where facility_id = 'fac_mig3'", Integer.class))).isEqualTo(before);
        // an older, smaller export must not pull the counter back
        migration.run(c, "fac_mig3", export(patient("p-201", "MC-2026-0090", "Older", ""), "", ""), false);
        Patient fresh = patients.register(c, "fac_mig3", new Patient(null, null, null, null, "After Rerun", 20, Patient.Gender.MALE, "+237600000022", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
        assertThat(fresh.clinicNumber()).endsWith("-0101");
        // an existing record is never overwritten by a different version of itself
        migration.run(c, "fac_mig3", export(patient("p-101", "MC-2026-085", "Changed Name", ""), "", ""), false);
        assertThat(patients.get(c, "p-101").fullName()).isEqualTo("Alice Legacy");
    }

    @Test
    void dryRunWritesNothingButReportsWhatWouldHappen() throws Exception {
        TenantContext c = admin("ten_m4", "*");
        Report r = migration.run(c, "fac_mig4", export(P_OK, POL, VER), true);
        assertThat(r.dryRun()).isTrue();
        assertThat(ent(r, "patients").imported()).isEqualTo(2);
        assertThat(ent(r, "patients").rejected()).isEqualTo(4);
        assertThat(ent(r, "policies").imported()).isEqualTo(1);
        assertThat(r.reconciled()).isTrue();
        assertThat(tx.execute(c, () -> app.queryForObject("select count(*) from patient_access.patient where facility_id = 'fac_mig4'", Integer.class))).isZero();
        assertThat(tx.execute(c, () -> app.queryForObject("select count(*) from patient_access.insurance_policy where facility_id = 'fac_mig4'", Integer.class))).isZero();
        assertThat(tx.execute(c, () -> app.queryForObject("select count(*) from platform.outbox_events where event_type = 'patient_access.migration.completed' and facility_id = 'fac_mig4'", Integer.class))).isZero();
        // the dry run itself is audited
        assertThat(tx.execute(c, () -> app.queryForObject("select count(*) from patient_access.migration_run where facility_id = 'fac_mig4' and dry_run", Integer.class))).isEqualTo(1);
    }

    @Test
    void runsAreAuditedWithReportAndEvent() throws Exception {
        TenantContext c = admin("ten_m5", "*");
        Report r = migration.run(c, "fac_mig5", export(P_OK, POL, VER), false);
        var row = tx.execute(c, () -> app.queryForMap("select actor, dry_run, report->>'runId' as run_id, report->'entities'->0->>'imported' as imported from patient_access.migration_run where id = ?", r.runId()));
        assertThat(row).containsEntry("actor", "mig-admin").containsEntry("dry_run", false).containsEntry("run_id", r.runId()).containsEntry("imported", "2");
        assertThat(tx.execute(c, () -> app.queryForObject("select count(*) from platform.outbox_events where event_type = 'patient_access.migration.completed' and aggregate_id = ?", Integer.class, r.runId()))).isEqualTo(1);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("update patient_access.migration_run set dry_run = true where id = ?", r.runId()))).isInstanceOf(Exception.class);   // append-only
    }

    @Test
    void onlyAdminsInScopeMayMigrateAndTenantsStayIsolated() throws Exception {
        LegacyExport tiny = export(patient("p-301", "MC-2026-0300", "Iso Legacy", ""), "", "");
        assertThatThrownBy(() -> migration.run(new TenantContext("ten_m6", Set.of("*"), "doc", Set.of("clinician"), false), "fac_mig6", tiny, false))
                .isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        assertThatThrownBy(() -> migration.run(admin("ten_m6", "fac_other"), "fac_mig6", tiny, false))
                .isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FACILITY_FORBIDDEN));
        assertThatThrownBy(() -> migration.run(admin("ten_m6", "*"), " ", tiny, false)).isInstanceOf(PatientAccessException.class);
        migration.run(admin("ten_m6", "*"), "fac_mig6", tiny, false);
        // tenant B can import the same legacy ids/numbers independently and never sees A's rows
        Report b = migration.run(admin("ten_m7", "*"), "fac_mig6", tiny, false);
        assertThat(ent(b, "patients").imported()).isEqualTo(1);
        assertThat(tx.execute(admin("ten_m7", "*"), () -> app.queryForObject("select count(*) from patient_access.patient", Integer.class))).isEqualTo(1);
    }

    @Test
    void anIdAlreadyPresentInAnotherFacilityIsRejectedNotSilentlySkipped() throws Exception {
        TenantContext c = admin("ten_m9", "*");
        migration.run(c, "fac_x", export(patient("p-501", "MC-2026-0500", "Moved Patient", ""), "", ""), false);
        Report r = migration.run(c, "fac_y", export(patient("p-501", "MC-2026-0500", "Moved Patient", ""), "", ""), false);
        assertThat(ent(r, "patients").imported()).isZero();
        assertThat(ent(r, "patients").skippedExisting()).isZero();
        assertThat(ent(r, "patients").rejections()).extracting(x -> x.reason()).containsExactly("patient id already exists in another facility");
        assertThat(patients.get(c, "p-501").facilityId()).isEqualTo("fac_x");
    }

    @Test
    void aDryRunPredictsTheRealRunExactly() throws Exception {
        Report dry = migration.run(admin("ten_m10", "*"), "fac_par", export(P_OK, POL, VER), true);
        Report real = migration.run(admin("ten_m11", "*"), "fac_par", export(P_OK, POL, VER), false);
        for (String e : List.of("patients", "policies", "verificationLogs")) {
            EntityReport d = ent(dry, e), r = ent(real, e);
            assertThat(List.of(d.source(), d.imported(), d.skippedExisting(), d.rejected())).as(e).isEqualTo(List.of(r.source(), r.imported(), r.skippedExisting(), r.rejected()));
            assertThat(d.rejections()).as(e).isEqualTo(r.rejections());
            assertThat(d.sourceChecksum()).as(e).isEqualTo(r.sourceChecksum());
        }
    }

    @Test
    void oversizedExportsAreRefusedUpFront() throws Exception {
        List<MigrationService.LegacyPatient> many = new ArrayList<>();
        for (int i = 0; i <= MigrationService.MAX_RECORDS; i++) many.add(null);
        assertThatThrownBy(() -> migration.run(admin("ten_m7", "*"), "fac_mig7", new LegacyExport(many, null, null), false))
                .isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
    }
}
