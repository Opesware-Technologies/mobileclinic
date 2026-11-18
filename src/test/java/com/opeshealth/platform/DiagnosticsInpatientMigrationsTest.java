package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.diagnostics.api.DiagnosticsProblemAdvice;
import com.opeshealth.diagnostics.application.DiagnosticsException;
import com.opeshealth.diagnostics.application.DiagnosticsMigrationService;
import com.opeshealth.diagnostics.infrastructure.JdbcDiagnosticsRepository;
import com.opeshealth.diagnostics.infrastructure.OutboxDiagnosticsEvents;
import com.opeshealth.inpatient_acute.api.InpatientProblemAdvice;
import com.opeshealth.inpatient_acute.application.InpatientException;
import com.opeshealth.inpatient_acute.application.InpatientMigrationService;
import com.opeshealth.inpatient_acute.infrastructure.JdbcInpatientRepository;
import com.opeshealth.inpatient_acute.infrastructure.OutboxInpatientEvents;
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
 * Legacy export -> typed tables for diagnostics (lab orders, radiology) and inpatient_acute (wards, beds, admissions, nursing notes), on real PostgreSQL as the
 * NOBYPASSRLS app role: counts, rejection reasons, dry run == real run, idempotent re-runs, checksums, occupancy consistency, counters, RLS, roles, audit, HTTP.
 * Fixtures are synthetic.
 */
class DiagnosticsInpatientMigrationsTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static DiagnosticsMigrationService diag;
    private static InpatientMigrationService inpatient;
    private static JdbcDiagnosticsRepository diagRepo;
    private static MockMvc mvc;
    private static final JsonMapper JSON = JsonMapper.builder().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(DiagnosticsInpatientMigrationsTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE dm_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_d' || g, 'D' || g FROM generate_series(1, 10) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) SELECT 'ten_d1', f, true FROM unnest(ARRAY['api.diagnostics','api.inpatient_acute']) f");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("dm_login", "postgres"), "dm_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        Clock clock = Clock.systemUTC();
        var flags = new JdbcTenantFeatureFlags(tx, app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(clock), clock);
        var runs = new JdbcMigrationRuns(app);
        diagRepo = new JdbcDiagnosticsRepository(app);
        diag = new DiagnosticsMigrationService(tx, diagRepo, new com.opeshealth.diagnostics.infrastructure.PatientAccessPatientDirectory(patients), new OutboxDiagnosticsEvents(app), runs, clock, 81, 41);
        inpatient = new InpatientMigrationService(tx, new JdbcInpatientRepository(app), new com.opeshealth.inpatient_acute.infrastructure.PatientAccessPatientDirectory(patients), new OutboxInpatientEvents(app), runs, clock);
        mvc = MockMvcBuilders.standaloneSetup(new com.opeshealth.diagnostics.api.MigrationController(diag, flags), new com.opeshealth.inpatient_acute.api.MigrationController(inpatient, flags))
                .setControllerAdvice(new DiagnosticsProblemAdvice(), new InpatientProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext admin(String tenant, String... fac) { return new TenantContext(tenant, Set.of(fac), "mig-admin", Set.of("admin"), false); }

    private static String patient(String tenant, String facility, String name) {
        return patients.register(admin(tenant, "*"), facility, new Patient(null, null, null, null, name, 40, Patient.Gender.MALE, "+237600000099", "V", null, null, null, null, List.of(), List.of(), null, null, 0)).id();
    }

    private static int count(String tenant, String sql, Object... args) { return tx.execute(admin(tenant, "*"), () -> app.queryForObject(sql, Integer.class, args)); }

    private static Reconciliation.EntityReport ent(Reconciliation.Report r, String name) { return r.entities().stream().filter(e -> e.entity().equals(name)).findFirst().orElseThrow(); }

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

    // ================================================== diagnostics ==================================================
    private static String lab(String id, String acc, String pid, String extra) {
        return "{\"id\":\"" + id + "\",\"accessionNumber\":\"" + acc + "\",\"patientId\":\"" + pid + "\",\"patientName\":\"Lab Patient\",\"clinicNumber\":\"MC-2025-0001\",\"testCategory\":\"hematology\","
                + "\"testName\":\"Full Blood Count\",\"specimenType\":\"blood\",\"specimenStatus\":\"pending_collection\",\"urgency\":\"routine\",\"clinicalIndication\":\"fever\","
                + "\"requestedBy\":\"Dr Synthetic\",\"requestedAt\":\"2026-03-01T08:00:00.000Z\",\"status\":\"pending\"" + extra + "}";
    }

    private static final String DONE = "\"specimenStatus\":\"completed\",\"status\":\"completed\",\"collectedAt\":\"2026-03-01T08:30:00.000Z\",\"receivedAt\":\"2026-03-01T09:00:00.000Z\",\"completedAt\":\"2026-03-01T11:00:00.000Z\","
            + "\"performedBy\":\"Tech T\",\"verifiedBy\":\"Dr V\",\"interpretation\":\"Anaemia\",\"results\":[{\"parameter\":\"Hb\",\"value\":\"6.1\",\"unit\":\"g/dL\",\"referenceRange\":\"12-16\",\"flag\":\"critical\"},"
            + "{\"parameter\":\"WBC\",\"value\":\"6\",\"unit\":\"x10^9/L\",\"referenceRange\":\"4-11\"}]";

    private static String st(String json, String from, String to) { return json.replace(from, to); }

    private static DiagnosticsMigrationService.LegacyExport diagExport(String pid, String otherPid) throws Exception {
        String pend = "\"specimenStatus\":\"pending_collection\",", pendStatus = "\"status\":\"pending\"";
        String json = "{\"labOrders\":["
                + lab("lab-1", "ACC-2026-081", pid, "")
                + "," + st(st(lab("lab-2", "ACC-2026-090", pid, ""), pend, ""), pendStatus, DONE)
                + "," + st(st(lab("lab-cancel", "ACC-2026-091", pid, ""), "\"specimenStatus\":\"pending_collection\"", "\"specimenStatus\":\"rejected\""), pendStatus, "\"status\":\"cancelled\",\"interpretation\":\"Order cancelled: duplicate request\"")
                + "," + lab("lab-note", "ACC-2026-092", pid, ",\"notes\":[{\"text\":\"Hemolysed, recollect\",\"notedBy\":\"Tech T\",\"notedAt\":\"2026-03-01T08:45:00.000Z\"}]")
                + "," + lab("lab-1", "ACC-2026-081", pid, "")                                                                             // repeated inside the file
                + "," + lab("lab-dupacc", "ACC-2026-081", pid, "")                                                                        // accession used by another order
                + "," + lab("lab-ghost", "ACC-2026-100", "no-such-patient", "")
                + "," + lab("lab-other", "ACC-2026-101", otherPid, "")
                + "," + st(lab("lab-cat", "ACC-2026-102", pid, ""), "hematology", "astrology")
                + "," + st(st(lab("lab-nores", "ACC-2026-103", pid, ""), pend, ""), pendStatus, "\"specimenStatus\":\"completed\",\"status\":\"completed\",\"completedAt\":\"2026-03-01T11:00:00.000Z\",\"verifiedBy\":\"Dr V\"")
                + "," + lab("lab-early", "ACC-2026-104", pid, ",\"completedAt\":\"2026-02-01T00:00:00.000Z\"")
                + "," + st(lab("lab-badflag", "ACC-2026-105", pid, ""), pendStatus, pendStatus + ",\"results\":[{\"parameter\":\"x\",\"value\":\"1\",\"unit\":\"u\",\"referenceRange\":\"r\",\"flag\":\"huge\"}]")
                + "," + st(lab("lab-date", "ACC-2026-106", pid, ""), "2026-03-01T08:00:00.000Z", "yesterday")
                + "],\"radiologyStudies\":["
                + "{\"id\":\"RAD-2026-041\",\"patientId\":\"" + pid + "\",\"type\":\"xray\",\"bodyPart\":\"Chest\",\"orderedAt\":\"2026-03-02T08:00:00.000Z\",\"status\":\"ordered\"}"
                + ",{\"id\":\"RAD-2026-042\",\"patientId\":\"" + pid + "\",\"type\":\"ultrasound\",\"bodyPart\":\"Abdomen\",\"orderedAt\":\"2026-03-02T09:00:00.000Z\",\"status\":\"completed\",\"findings\":\"Normal\",\"interpretation\":\"No abnormality\",\"imageUrl\":\"http://x/y\"}"
                + ",{\"id\":\"RAD-2026-043\",\"patientId\":\"" + pid + "\",\"type\":\"ct\",\"bodyPart\":\"Head\",\"orderedAt\":\"2026-03-02T10:00:00.000Z\",\"status\":\"completed\"}"
                + ",{\"id\":\"RAD-2026-044\",\"patientId\":\"" + pid + "\",\"type\":\"pet\",\"bodyPart\":\"Head\",\"orderedAt\":\"2026-03-02T10:00:00.000Z\",\"status\":\"ordered\"}"
                + ",{\"id\":\"RAD-2026-045\",\"patientId\":\"ghost\",\"type\":\"mri\",\"bodyPart\":\"Knee\",\"orderedAt\":\"2026-03-02T10:00:00.000Z\",\"status\":\"ordered\"}"
                + ",{\"id\":\"RAD-2026-041\",\"patientId\":\"" + pid + "\",\"type\":\"xray\",\"bodyPart\":\"Chest\",\"orderedAt\":\"2026-03-02T08:00:00.000Z\",\"status\":\"ordered\"}"
                + "],\"inventory\":[],\"changelog\":[]}";
        return JSON.readValue(json, DiagnosticsMigrationService.LegacyExport.class);
    }

    @Test
    void diagnosticsDryRunEqualsRealRunAndRerunIsIdempotent() throws Exception {
        String t = "ten_d1";
        String pid = patient(t, "fac_d", "Lab Patient"), other = patient(t, "fac_other", "Elsewhere");
        var export = diagExport(pid, other);
        var c = admin(t, "*");

        var dry = diag.run(c, "fac_d", export, true);
        assertThat(count(t, "select count(*) from diagnostics.lab_order")).isZero();            // a dry run writes nothing
        assertThat(count(t, "select count(*) from diagnostics.sequence_counter")).isZero();
        var real = diag.run(c, "fac_d", export, false);
        assertThat(counts(dry)).isEqualTo(counts(real));
        assertThat(counts(real)).containsExactly("labOrders:13/4/1/8", "radiologyStudies:6/2/1/3");
        sane(dry);
        sane(real);
        assertThat(reasons(real)).contains("lab-dupacc: accession number ACC-2026-081", "lab-ghost: unknown patient", "lab-other", "another facility", "lab-cat: invalid testCategory 'astrology'",
                "lab-nores: a completed order needs at least one result", "lab-early: completedAt is before requestedAt", "lab-badflag: invalid result flag 'huge'", "lab-date: invalid requestedAt",
                "RAD-2026-043: a completed study needs findings", "RAD-2026-044: invalid type 'pet'", "RAD-2026-045: unknown patient");

        // legacy ids, accession numbers, status and timestamps preserved; actor mapping; derived critical flag; cancel reason split out; results and notes stored
        assertThat(count(t, "select count(*) from diagnostics.lab_order where id = 'lab-2' and accession_number = 'ACC-2026-090' and status = 'completed' and completed_at = '2026-03-01T11:00:00Z' "
                + "and requested_at = '2026-03-01T08:00:00Z' and has_critical and verified_by_actor = 'Dr V' and requested_by_actor = 'legacy-import' and requested_by = 'Dr Synthetic'")).isEqualTo(1);
        assertThat(count(t, "select count(*) from diagnostics.lab_result where lab_order_id = 'lab-2'")).isEqualTo(2);
        assertThat(count(t, "select count(*) from diagnostics.lab_order where id = 'lab-cancel' and status = 'cancelled' and cancel_reason = 'duplicate request' and interpretation is null")).isEqualTo(1);
        assertThat(count(t, "select count(*) from diagnostics.lab_order_note where lab_order_id = 'lab-note' and noted_by = 'Tech T'")).isEqualTo(1);
        assertThat(count(t, "select count(*) from diagnostics.lab_order where id = 'lab-1' and version = 1 and status = 'pending'")).isEqualTo(1);
        assertThat(count(t, "select count(*) from diagnostics.radiology_study where id = 'RAD-2026-042' and study_number = 'RAD-2026-042' and status = 'completed' and completed_at is null and source = 'legacy-import' and legacy_source = 'typescript-offline-app' and number_legacy and patient_name = 'Lab Patient'")).isEqualTo(1);
        assertThat(real.warnings()).anyMatch(w -> w.contains("no legacy completion time")).anyMatch(w -> w.contains("imageUrl"));

        // numbering counters are raised past the imported numbers (accession 092, study 042)
        assertThat(count(t, "select next_value::int from diagnostics.sequence_counter where name = 'accession' and year = 2026 and facility_id = 'fac_d'")).isEqualTo(93);
        assertThat(count(t, "select next_value::int from diagnostics.sequence_counter where name = 'radiology' and year = 2026 and facility_id = 'fac_d'")).isEqualTo(43);
        assertThat(diagRepo.findLabByAccession(t, "fac_d", "ACC-2026-092")).isEmpty();   // lookups run in the tenant transaction; outside one RLS hides everything
        assertThat(count(t, "select count(*) from diagnostics.lab_order where accession_number = 'ACC-2026-092'")).isEqualTo(1);

        // re-run: everything valid is skipped, nothing is overwritten, still reconciled
        var again = diag.run(c, "fac_d", export, false);
        assertThat(counts(again)).containsExactly("labOrders:13/0/5/8", "radiologyStudies:6/0/3/3");
        sane(again);
        assertThat(count(t, "select count(*) from diagnostics.lab_order")).isEqualTo(4);
        // a later change to an imported order does not make the re-run look unreconciled (skipped records compare identity)
        tx.execute(c, () -> app.update("update diagnostics.lab_order set status = 'in_progress', specimen_status = 'processing' where id = 'lab-1'"));
        assertThat(diag.run(c, "fac_d", export, false).reconciled()).isTrue();

        // audit rows (dry runs included), event only for real runs
        assertThat(count(t, "select count(*) from platform.migration_run where module = 'diagnostics' and not dry_run")).isEqualTo(3);
        assertThat(count(t, "select count(*) from platform.migration_run where module = 'diagnostics' and dry_run")).isGreaterThanOrEqualTo(1);   // so are dry runs (the HTTP test adds more)

        // tenant isolation (read and write) and roles
        assertThat(count("ten_d2", "select count(*) from diagnostics.lab_order")).isZero();
        assertThat(count("ten_d2", "select count(*) from platform.migration_run")).isZero();
        var foreign = diag.run(admin("ten_d2", "*"), "fac_d", export, false);
        assertThat(foreign.entities().stream().mapToInt(Reconciliation.EntityReport::imported).sum()).isZero();   // another tenant cannot see or use this tenant's patients
        assertThatThrownBy(() -> diag.run(new TenantContext(t, Set.of("*"), "u", Set.of("clinician"), false), "fac_d", export, true)).isInstanceOf(DiagnosticsException.class).hasMessageContaining("role");
        assertThatThrownBy(() -> diag.run(admin(t, "fac_x"), "fac_d", export, true)).isInstanceOf(DiagnosticsException.class).hasMessageContaining("facility");
        assertThatThrownBy(() -> diag.run(c, " ", export, true)).isInstanceOf(DiagnosticsException.class);
    }

    // ================================================== inpatient_acute ==================================================
    private static InpatientMigrationService.LegacyExport inpatientExport(String pid, String otherPid) throws Exception {
        String json = "{\"wards\":["
                + "{\"id\":\"w-1\",\"name\":\"General\",\"category\":\"general\",\"capacity\":4,\"facilityId\":\"fac_i\"}"
                + ",{\"id\":\"w-2\",\"name\":\"ICU\",\"category\":\"icu\",\"capacity\":2,\"facilityId\":\"fac_i\"}"
                + ",{\"id\":\"w-bad\",\"name\":\"X\",\"category\":\"spa\",\"capacity\":2}"
                + ",{\"id\":\"w-frac\",\"name\":\"X\",\"category\":\"general\",\"capacity\":2.5}"
                + ",{\"id\":\"w-fac\",\"name\":\"X\",\"category\":\"general\",\"capacity\":2,\"facilityId\":\"fac_zzz\"}"
                + ",{\"id\":\"w-1\",\"name\":\"General\",\"category\":\"general\",\"capacity\":4}"
                + "],\"beds\":["
                + "{\"id\":\"b-1\",\"wardId\":\"w-1\",\"label\":\"BED-01\",\"status\":\"occupied\",\"currentAdmissionId\":\"a-1\"}"
                + ",{\"id\":\"b-2\",\"wardId\":\"w-1\",\"label\":\"BED-02\",\"status\":\"available\"}"
                + ",{\"id\":\"b-3\",\"wardId\":\"w-1\",\"label\":\"BED-03\",\"status\":\"cleaning\"}"
                + ",{\"id\":\"b-occ-none\",\"wardId\":\"w-1\",\"label\":\"BED-04\",\"status\":\"occupied\"}"
                + ",{\"id\":\"b-avail-adm\",\"wardId\":\"w-1\",\"label\":\"BED-05\",\"status\":\"available\",\"currentAdmissionId\":\"a-1\"}"
                + ",{\"id\":\"b-ghost-adm\",\"wardId\":\"w-1\",\"label\":\"BED-06\",\"status\":\"occupied\",\"currentAdmissionId\":\"a-nope\"}"
                + ",{\"id\":\"b-wrong-bed\",\"wardId\":\"w-1\",\"label\":\"BED-07\",\"status\":\"occupied\",\"currentAdmissionId\":\"a-3\"}"
                + ",{\"id\":\"b-disch\",\"wardId\":\"w-1\",\"label\":\"BED-08\",\"status\":\"occupied\",\"currentAdmissionId\":\"a-2\"}"
                + ",{\"id\":\"b-noward\",\"wardId\":\"w-none\",\"label\":\"BED-09\",\"status\":\"available\"}"
                + ",{\"id\":\"b-dup\",\"wardId\":\"w-1\",\"label\":\"BED-01\",\"status\":\"available\"}"
                + ",{\"id\":\"b-icu\",\"wardId\":\"w-2\",\"label\":\"BED-01\",\"status\":\"occupied\",\"currentAdmissionId\":\"a-5\"}"
                + ",{\"id\":\"b-badpat\",\"wardId\":\"w-2\",\"label\":\"BED-02\",\"status\":\"occupied\",\"currentAdmissionId\":\"a-ghost\"}"
                + ",{\"id\":\"b-1\",\"wardId\":\"w-1\",\"label\":\"BED-01\",\"status\":\"occupied\",\"currentAdmissionId\":\"a-1\"}"
                + "],\"admissions\":["
                + adm("a-1", pid, "w-1", "b-1", "admitted", "")
                + "," + adm("a-dbl", pid, "w-1", "b-1", "admitted", "")                                                                  // second active admission for bed b-1
                + "," + adm("a-2", pid, "w-1", "b-3", "discharged", ",\"dischargeDate\":\"2026-03-05T10:00:00.000Z\",\"summary\":\"Recovered\"")
                + "," + adm("a-3", pid, "w-1", "b-2", "admitted", "")                                                                    // b-2 is available: inconsistent
                + "," + adm("a-4", pid, "w-1", "b-3", "transferred", "")
                + "," + adm("a-5", pid, "w-2", "b-icu", "admitted", "")
                + "," + adm("a-ghost", "no-such-patient", "w-2", "b-badpat", "admitted", "")
                + "," + adm("a-nodate", pid, "w-1", "b-2", "discharged", "")
                + "," + adm("a-early", pid, "w-1", "b-2", "discharged", ",\"dischargeDate\":\"2026-01-01T00:00:00.000Z\"")
                + "," + adm("a-datewrong", pid, "w-1", "b-2", "transferred", ",\"dischargeDate\":\"2026-03-05T10:00:00.000Z\"")
                + "," + adm("a-otherfac", otherPid, "w-1", "b-2", "transferred", "")
                + "," + adm("a-nobed", pid, "w-1", "b-none", "transferred", "")
                + "," + adm("a-wardmix", pid, "w-2", "b-2", "transferred", "")
                + "," + adm("a-1", pid, "w-1", "b-1", "admitted", "")
                + "],\"nursingNotes\":["
                + "{\"id\":\"n-1\",\"admissionId\":\"a-1\",\"timestamp\":\"2026-03-01T12:00:00.000Z\",\"nurseName\":\"Nurse N\",\"vitals\":{\"systolicBp\":120,\"diastolicBp\":80,\"temperatureC\":36.8,\"spO2Percent\":98},\"observation\":\"Stable\",\"interventions\":\"Fluids\"}"
                + ",{\"id\":\"n-2\",\"admissionId\":\"a-2\",\"timestamp\":\"2026-03-01T13:00:00.000Z\",\"nurseName\":\"Nurse N\",\"observation\":\"Calm\",\"interventions\":\"\"}"
                + ",{\"id\":\"n-orphan\",\"admissionId\":\"a-dbl\",\"timestamp\":\"2026-03-01T13:00:00.000Z\",\"nurseName\":\"Nurse N\",\"observation\":\"x\",\"interventions\":\"\"}"
                + ",{\"id\":\"n-noobs\",\"admissionId\":\"a-1\",\"timestamp\":\"2026-03-01T13:00:00.000Z\",\"nurseName\":\"Nurse N\",\"observation\":\" \",\"interventions\":\"\"}"
                + ",{\"id\":\"n-time\",\"admissionId\":\"a-1\",\"timestamp\":\"later\",\"nurseName\":\"Nurse N\",\"observation\":\"x\",\"interventions\":\"\"}"
                + ",{\"id\":\"n-1\",\"admissionId\":\"a-1\",\"timestamp\":\"2026-03-01T12:00:00.000Z\",\"nurseName\":\"Nurse N\",\"observation\":\"Stable\",\"interventions\":\"Fluids\"}"
                + "],\"labOrders\":[],\"changelog\":[]}";
        return JSON.readValue(json, InpatientMigrationService.LegacyExport.class);
    }

    private static String adm(String id, String pid, String ward, String bed, String status, String extra) {
        return "{\"id\":\"" + id + "\",\"patientId\":\"" + pid + "\",\"patientName\":\"Inpatient P\",\"wardId\":\"" + ward + "\",\"bedId\":\"" + bed + "\",\"admittedAt\":\"2026-03-01T07:00:00.000Z\","
                + "\"admittedBy\":\"Dr Synthetic\",\"provisionalDiagnosis\":\"Malaria\",\"status\":\"" + status + "\"" + extra + "}";
    }

    @Test
    void inpatientImportRejectsInconsistentOccupancyAndNeverImportsASecondActiveAdmission() throws Exception {
        String t = "ten_d1";
        String pid = patient(t, "fac_i", "Inpatient P"), other = patient(t, "fac_other", "Elsewhere");
        var export = inpatientExport(pid, other);
        var c = admin(t, "*");

        var dry = inpatient.run(c, "fac_i", export, true);
        assertThat(count(t, "select count(*) from inpatient_acute.ward")).isZero();
        var real = inpatient.run(c, "fac_i", export, false);
        assertThat(counts(dry)).isEqualTo(counts(real));
        sane(dry);
        sane(real);
        assertThat(reasons(real)).contains("w-bad: invalid category", "w-frac: capacity must be a non-negative whole number", "w-fac: ward belongs to facility",
                "b-occ-none: inconsistent occupancy", "b-avail-adm: inconsistent occupancy", "b-ghost-adm: inconsistent occupancy: admission a-nope", "b-wrong-bed: inconsistent occupancy: admission a-3 names bed b-2",
                "b-noward: unknown ward", "b-dup: a bed labelled BED-01 already exists", "b-badpat: inconsistent occupancy",
                "b-disch: inconsistent occupancy: admission a-2 is discharged", "a-dbl: bed b-1 already has an active admission (a-1)", "a-3: inconsistent occupancy: bed b-2 is available", "a-ghost: unknown patient", "a-nodate: a discharged admission needs dischargeDate",
                "a-early: dischargeDate is before admittedAt", "a-datewrong: dischargeDate is set but the admission is transferred", "a-otherfac", "a-nobed: unknown bed", "a-wardmix: bed b-2 belongs to ward w-1",
                "n-orphan: unknown admission", "n-noobs: observation is required", "n-time: invalid timestamp");
        assertThat(counts(real)).containsExactly("wards:6/2/1/3", "beds:13/4/1/8", "admissions:14/4/1/9", "nursingNotes:6/2/1/3");

        // exactly one active admission per bed, consistent with the bed (a bed pointing at a discharged admission is rejected)
        assertThat(count(t, "select count(*) from inpatient_acute.admission where status = 'admitted'")).isEqualTo(2);
        assertThat(count(t, "select count(*) from inpatient_acute.bed b join inpatient_acute.admission a on a.tenant_id = b.tenant_id and a.id = b.current_admission_id and a.bed_id = b.id and a.status = 'admitted' where b.status = 'occupied'")).isEqualTo(2);
        assertThat(count(t, "select count(*) from inpatient_acute.bed where status = 'occupied'")).isEqualTo(2);
        assertThat(count(t, "select count(*) from inpatient_acute.admission where id = 'a-2' and status = 'discharged' and discharged_at = '2026-03-05T10:00:00Z' and admitted_at = '2026-03-01T07:00:00Z' and admitted_by_actor = 'legacy-import' and summary = 'Recovered'")).isEqualTo(1);
        assertThat(count(t, "select count(*) from inpatient_acute.nursing_note where id = 'n-1' and noted_at = '2026-03-01T12:00:00Z' and (vitals_json->>'systolicBp')::int = 120 and recorded_by_actor = 'legacy-import'")).isEqualTo(1);
        assertThat(real.warnings()).isEmpty();

        var again = inpatient.run(c, "fac_i", export, false);
        sane(again);
        assertThat(counts(again)).containsExactly("wards:6/0/3/3", "beds:13/0/5/8", "admissions:14/0/5/9", "nursingNotes:6/0/3/3");
        assertThat(count(t, "select count(*) from inpatient_acute.admission")).isEqualTo(4);

        assertThat(count(t, "select count(*) from platform.migration_run where module = 'inpatient_acute' and not dry_run")).isEqualTo(2);
        assertThat(count("ten_d2", "select count(*) from inpatient_acute.bed")).isZero();
        var foreign = inpatient.run(admin("ten_d2", "*"), "fac_i", export, false);
        assertThat(foreign.entities().stream().filter(e -> e.entity().equals("admissions") || e.entity().equals("nursingNotes")).mapToInt(Reconciliation.EntityReport::imported).sum()).isZero();
        assertThatThrownBy(() -> inpatient.run(new TenantContext(t, Set.of("*"), "u", Set.of("clinician"), false), "fac_i", export, true)).isInstanceOf(InpatientException.class).hasMessageContaining("role");
        assertThatThrownBy(() -> inpatient.run(admin(t, "fac_x"), "fac_i", export, true)).isInstanceOf(InpatientException.class).hasMessageContaining("facility");
    }

    @Test
    void existingDatabaseBedIsTheTruthForALaterExport() throws Exception {
        String t = "ten_d3";
        String pid = patient(t, "fac_i", "Inpatient P");
        var c = admin(t, "*");
        var first = JSON.readValue("{\"wards\":[{\"id\":\"w\",\"name\":\"G\",\"category\":\"general\",\"capacity\":1}],\"beds\":[{\"id\":\"b\",\"wardId\":\"w\",\"label\":\"B1\",\"status\":\"occupied\",\"currentAdmissionId\":\"a\"}],\"admissions\":["
                + adm("a", pid, "w", "b", "admitted", "") + "]}", InpatientMigrationService.LegacyExport.class);
        assertThat(inpatient.run(c, "fac_i", first, false).entities().stream().mapToInt(Reconciliation.EntityReport::rejected).sum()).isZero();
        // a later export tries to put a different active admission on the occupied bed (the bed exists in the database)
        var second = JSON.readValue("{\"admissions\":[" + adm("a2", pid, "w", "b", "admitted", "") + "]}", InpatientMigrationService.LegacyExport.class);
        var r = inpatient.run(c, "fac_i", second, false);
        assertThat(ent(r, "admissions").rejected()).isEqualTo(1);
        assertThat(count(t, "select count(*) from inpatient_acute.admission where status = 'admitted'")).isEqualTo(1);
    }

    // ================================================== HTTP ==================================================
    private static org.springframework.test.web.servlet.ResultActions send(String path, String body) throws Exception {
        return mvc.perform(post("/api/v1/" + path + "/migrations").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void migrationEndpointsAreAdminOnlyFlagGatedAndReturnTheReconciliationReport() throws Exception {
        String body = "{\"facilityId\":\"fac_h\",\"dryRun\":true,\"data\":{\"labOrders\":[],\"radiologyStudies\":[],\"wards\":[{\"id\":\"w-h\",\"name\":\"H\",\"category\":\"general\",\"capacity\":1}],\"changelog\":[]}}";
        TenantContextHolder.set(admin("ten_d6", "*"));
        for (String m : new String[] {"diagnostics", "inpatient-acute"}) send(m, body).andExpect(status().isNotFound());
        TenantContextHolder.set(new TenantContext("ten_d1", Set.of("*"), "u", Set.of("clinician"), false));
        for (String m : new String[] {"diagnostics", "inpatient-acute"}) send(m, body).andExpect(status().isForbidden());
        TenantContextHolder.set(admin("ten_d1", "*"));
        send("inpatient-acute", body).andExpect(status().isOk()).andExpect(jsonPath("$.module").value("inpatient_acute")).andExpect(jsonPath("$.dryRun").value(true))
                .andExpect(jsonPath("$.reconciled").value(true)).andExpect(jsonPath("$.entities[0].imported").value(1)).andExpect(jsonPath("$.entities.length()").value(4));
        send("diagnostics", body).andExpect(status().isOk()).andExpect(jsonPath("$.module").value("diagnostics")).andExpect(jsonPath("$.entities.length()").value(2));
        send("diagnostics", "{\"dryRun\":true,\"data\":{}}").andExpect(status().isBadRequest());
    }
}
