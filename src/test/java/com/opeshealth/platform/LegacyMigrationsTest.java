package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.orders_medication.api.StockProblemAdvice;
import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.application.StockMigrationService;
import com.opeshealth.orders_medication.domain.StockMovement;
import com.opeshealth.orders_medication.infrastructure.JdbcStockRepository;
import com.opeshealth.orders_medication.infrastructure.OutboxStockEvents;
import com.opeshealth.outpatient_clinical.api.OutpatientProblemAdvice;
import com.opeshealth.outpatient_clinical.application.OutpatientException;
import com.opeshealth.outpatient_clinical.application.OutpatientMigrationService;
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
import com.opeshealth.revenue_cycle.api.RevenueProblemAdvice;
import com.opeshealth.revenue_cycle.application.BillingMigrationService;
import com.opeshealth.revenue_cycle.application.BillingService;
import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.revenue_cycle.infrastructure.JdbcRevenueRepository;
import com.opeshealth.revenue_cycle.infrastructure.OutboxRevenueEvents;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Year;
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
 * Legacy TypeScript export -> typed tables for outpatient_clinical, orders_medication (stock) and revenue_cycle, on real PostgreSQL as the NOBYPASSRLS app role:
 * counts, per-record rejection reasons, dry run == real run, idempotent re-runs, reconciliation checksums, RLS read and write isolation, role and facility scope,
 * the audit row, no side effects (no stock deduction event), numbering counters, and the HTTP layer (admin only, flag-gated). Fixtures are synthetic.
 */
class LegacyMigrationsTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static OutpatientMigrationService outpatient;
    private static StockMigrationService stock;
    private static BillingMigrationService billing;
    private static BillingService billingService;
    private static JdbcStockRepository stockRepo;
    private static MockMvc mvc;
    private static final JsonMapper JSON = JsonMapper.builder().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();   // as Spring Boot configures it
    private static final int YEAR = Year.now().getValue();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(LegacyMigrationsTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE lm_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_l' || g, 'L' || g FROM generate_series(1, 20) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) SELECT 'ten_l1', f, true FROM unnest(ARRAY['api.outpatient_clinical','api.orders_medication','api.revenue_cycle']) f");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("lm_login", "postgres"), "lm_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        Clock clock = Clock.systemUTC();
        var flags = new JdbcTenantFeatureFlags(tx, app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(clock), clock);
        var runs = new JdbcMigrationRuns(app);
        var oRepo = new JdbcOutpatientRepository(app);
        outpatient = new OutpatientMigrationService(tx, oRepo, new PatientAccessPatientDirectory(patients), new OutboxOutpatientEvents(app), runs, clock);
        stockRepo = new JdbcStockRepository(app);
        stock = new StockMigrationService(tx, stockRepo, new OutboxStockEvents(app), runs, clock);
        var rRepo = new JdbcRevenueRepository(app);
        var rDir = new com.opeshealth.revenue_cycle.infrastructure.PatientAccessPatientDirectory(patients);
        billing = new BillingMigrationService(tx, rRepo, rDir, new OutboxRevenueEvents(app), runs, clock);
        billingService = new BillingService(tx, rRepo, rDir, new OutboxRevenueEvents(app), new com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys(app), clock, 81, 101);
        mvc = MockMvcBuilders.standaloneSetup(new com.opeshealth.outpatient_clinical.api.MigrationController(outpatient, flags),
                        new com.opeshealth.orders_medication.api.MigrationController(stock, flags),
                        new com.opeshealth.revenue_cycle.api.MigrationController(billing, flags))
                .setControllerAdvice(new OutpatientProblemAdvice(), new StockProblemAdvice(), new RevenueProblemAdvice()).build();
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

    private static List<String> counts(Reconciliation.Report r) {
        return r.entities().stream().map(e -> e.entity() + ":" + e.source() + "/" + e.imported() + "/" + e.skippedExisting() + "/" + e.rejected()).toList();
    }

    // ================================================== outpatient_clinical ==================================================
    private static OutpatientMigrationService.LegacyExport outpatientExport(String pid, String otherFacilityPid) throws Exception {
        String vit = "{\"systolicBp\":120,\"diastolicBp\":80,\"heartRate\":72,\"respiratoryRate\":16,\"temperatureC\":36.8,\"spO2Percent\":98,\"bloodGlucoseMgDl\":95,\"weightKg\":70.5}";
        String json = "{\"preconsults\":["
                + pre("pc-1", pid, "Fever", "\"durationValue\":2,\"painScore\":4,\"triageAcuity\":\"urgent\"")
                + "," + pre("pc-2", pid, "Cough", "\"durationValue\":1,\"painScore\":2,\"triageAcuity\":\"routine\"")
                + "," + pre("pc-bad-unit", pid, "X", "\"durationValue\":1,\"painScore\":2,\"triageAcuity\":\"routine\"").replace("\"days\"", "\"years\"")
                + "," + pre("pc-frac", pid, "X", "\"durationValue\":1,\"painScore\":2.5,\"triageAcuity\":\"routine\"")
                + "," + pre("pc-pain", pid, "X", "\"durationValue\":1,\"painScore\":11,\"triageAcuity\":\"routine\"")
                + "," + pre("pc-ghost", "no-such-patient", "X", "\"durationValue\":1,\"painScore\":2,\"triageAcuity\":\"routine\"")
                + "," + pre("pc-other-fac", otherFacilityPid, "X", "\"durationValue\":1,\"painScore\":2,\"triageAcuity\":\"routine\"")
                + "," + pre("pc-1", pid, "Fever", "\"durationValue\":2,\"painScore\":4,\"triageAcuity\":\"urgent\"")   // repeated inside the file
                + "],\"vitals\":["
                + "{\"id\":\"v-1\",\"patientId\":\"" + pid + "\",\"preconsultId\":\"pc-1\",\"vitals\":" + vit + ",\"recordedBy\":\"Nurse N\",\"recordedAt\":\"2026-02-01T08:05:00.000Z\",\"acuity\":\"urgent\"}"
                + ",{\"id\":\"v-orphan\",\"patientId\":\"" + pid + "\",\"preconsultId\":\"deleted-visit\",\"vitals\":" + vit + ",\"recordedBy\":\"Nurse N\",\"recordedAt\":\"2026-02-01T08:05:00.000Z\",\"acuity\":\"urgent\"}"
                + ",{\"id\":\"v-neg\",\"patientId\":\"" + pid + "\",\"preconsultId\":\"pc-1\",\"vitals\":{\"heartRate\":-3},\"recordedBy\":\"N\",\"recordedAt\":\"2026-02-01T08:05:00.000Z\",\"acuity\":\"urgent\"}"
                + ",{\"id\":\"v-prec\",\"patientId\":\"" + pid + "\",\"preconsultId\":\"pc-1\",\"vitals\":{\"temperatureC\":36.123},\"recordedBy\":\"N\",\"recordedAt\":\"2026-02-01T08:05:00.000Z\",\"acuity\":\"urgent\"}"
                + "],\"encounters\":["
                + enc("e-1", pid, ",\"preconsultId\":\"pc-1\",\"followUpRequired\":true,\"followUpDate\":\"2026-03-01\",\"followUpReason\":\"review\",\"vitals\":" + vit
                        + ",\"labTests\":[{\"id\":\"l1\",\"testName\":\"Malaria RDT\",\"result\":\"Negative\",\"conductedAt\":\"2026-02-01T09:00:00.000Z\"}]"
                        + ",\"prescriptions\":[{\"medicationId\":\"inv-1\",\"medicationName\":\"Paracetamol\",\"dosage\":\"500mg\",\"frequency\":\"tds\",\"durationDays\":3,\"quantityDispensed\":9,\"instructions\":\"after food\"}]")
                + "," + enc("e-nofu", pid, ",\"followUpRequired\":true")
                + "," + enc("e-badrole", pid, ",\"followUpRequired\":false").replace("\"doctor\"", "\"porter\"")
                + "," + enc("e-neg", pid, ",\"followUpRequired\":false,\"prescriptions\":[{\"medicationId\":\"inv-1\",\"medicationName\":\"P\",\"dosage\":\"1\",\"frequency\":\"1\",\"durationDays\":-1,\"quantityDispensed\":1,\"instructions\":\"x\"}]")
                + "],\"followups\":["
                + "{\"id\":\"f-1\",\"patientId\":\"" + pid + "\",\"patientName\":\"Mig Patient\",\"patientPhone\":\"+237600000099\",\"encounterId\":\"e-1\",\"dueDate\":\"2026-03-01\",\"reason\":\"review\",\"assignedStaff\":\"Dr D\",\"status\":\"pending\",\"contactNotes\":[\"Scheduled\",\"Called once\"],\"lastContactedAt\":\"2026-02-10T10:00:00.000Z\"}"
                + ",{\"id\":\"f-bulk\",\"patientId\":\"" + pid + "\",\"patientName\":\"Mig Patient\",\"patientPhone\":\"+237600000099\",\"encounterId\":\"enc-bulk-1700000000000\",\"dueDate\":\"2026-04-01\",\"reason\":\"campaign\",\"assignedStaff\":\"Dr D\",\"status\":\"contacted\",\"contactNotes\":[]}"
                + ",{\"id\":\"f-noenc\",\"patientId\":\"" + pid + "\",\"patientName\":\"Mig Patient\",\"patientPhone\":\"+237600000099\",\"encounterId\":\"e-missing\",\"dueDate\":\"2026-04-01\",\"reason\":\"r\",\"assignedStaff\":\"D\",\"status\":\"pending\",\"contactNotes\":[]}"
                + ",{\"id\":\"f-status\",\"patientId\":\"" + pid + "\",\"patientName\":\"M\",\"patientPhone\":\"1\",\"encounterId\":\"e-1\",\"dueDate\":\"2026-04-01\",\"reason\":\"r\",\"assignedStaff\":\"D\",\"status\":\"lost\",\"contactNotes\":[]}"
                + "],\"inventory\":[{\"id\":\"ignored\"}],\"changelog\":[],\"currentUser\":{\"id\":\"u\"}}";
        return JSON.readValue(json, OutpatientMigrationService.LegacyExport.class);
    }

    private static String pre(String id, String pid, String reason, String extra) {
        return "{\"id\":\"" + id + "\",\"patientId\":\"" + pid + "\",\"patientName\":\"Mig Patient\",\"clinicNumber\":\"MC-2025-0001\",\"reasonForVisit\":\"" + reason + "\",\"symptoms\":[\"fever\"],\"durationUnit\":\"days\","
                + "\"tookPriorMedication\":false," + extra + ",\"createdAt\":\"2026-02-01T08:00:00.000Z\"}";
    }

    private static String enc(String id, String pid, String extra) {
        return "{\"id\":\"" + id + "\",\"patientId\":\"" + pid + "\",\"patientName\":\"Mig Patient\",\"clinicNumber\":\"MC-2025-0001\",\"clinicianName\":\"Dr D\",\"clinicianRole\":\"doctor\",\"date\":\"2026-02-01\","
                + "\"chiefComplaint\":\"Fever\",\"examinationNotes\":\"ok\",\"primaryDiagnosis\":\"Malaria\",\"labTests\":[],\"prescriptions\":[]" + extra + "}";
    }

    @Test
    void outpatientDryRunAndRealRunAgreeThenRerunIsIdempotentAndReconciled() throws Exception {
        String t = "ten_l1";
        String pid = patient(t, "fac_m", "Mig Patient"), other = patient(t, "fac_other", "Elsewhere");
        var export = outpatientExport(pid, other);
        var c = admin(t, "*");

        var dry = outpatient.run(c, "fac_m", export, true);
        assertThat(count(t, "select count(*) from outpatient_clinical.preconsult")).isZero();   // a dry run writes nothing
        var real = outpatient.run(c, "fac_m", export, false);
        assertThat(counts(dry)).isEqualTo(counts(real));                                          // identical counts
        assertThat(counts(real)).containsExactly("preconsults:8/2/1/5", "vitals:4/1/0/3", "encounters:4/1/0/3", "followups:4/2/0/2");
        assertThat(dry.reconciled()).isTrue();
        assertThat(real.reconciled()).isTrue();
        for (var e : real.entities()) {
            assertThat(e.checksumMatch()).isTrue();
            assertThat(e.source()).isEqualTo(e.imported() + e.skippedExisting() + e.rejected());   // nothing silently dropped
            assertThat(e.rejections()).hasSize(e.rejected());
            assertThat(e.rejections()).allSatisfy(r -> assertThat(r.reason()).isNotBlank());
        }
        String reasons = real.entities().stream().flatMap(e -> e.rejections().stream()).map(r -> r.id() + ": " + r.reason()).reduce("", (a, b) -> a + "\n" + b);
        assertThat(reasons).contains("pc-ghost: unknown patient", "pc-other-fac: patient", "another facility", "pc-frac: painScore must be a whole number", "pc-pain", "v-orphan: unknown preconsult",
                "v-neg", "v-prec: temperatureC has more than 2", "e-nofu: followUpDate is required", "e-neg", "f-noenc: unknown encounter e-missing", "f-status");

        // legacy ids and timestamps preserved; acuity is the stored legacy value (not re-scored); the bulk follow-up has no fake encounter id
        assertThat(count(t, "select count(*) from outpatient_clinical.preconsult where id = 'pc-1' and triage_acuity = 'urgent' and status = 'waiting' and created_at = '2026-02-01T08:00:00Z'")).isEqualTo(1);
        assertThat(count(t, "select count(*) from outpatient_clinical.encounter where id = 'e-1' and encounter_date = '2026-02-01' and clinician_actor_id = 'legacy-import'")).isEqualTo(1);
        assertThat(count(t, "select count(*) from outpatient_clinical.encounter_prescription where encounter_id = 'e-1' and quantity_dispensed = 9")).isEqualTo(1);
        assertThat(count(t, "select count(*) from outpatient_clinical.encounter_lab_test where encounter_id = 'e-1'")).isEqualTo(1);
        assertThat(count(t, "select count(*) from outpatient_clinical.follow_up where id = 'f-bulk' and origin = 'bulk' and encounter_id is null")).isEqualTo(1);
        assertThat(count(t, "select count(*) from outpatient_clinical.follow_up_note where follow_up_id = 'f-1'")).isEqualTo(2);
        // no side effects: importing an encounter must NOT raise the event that deducts stock
        assertThat(count(t, "select count(*) from platform.outbox_events where event_type = 'outpatient_clinical.encounter.recorded'")).isZero();
        assertThat(count(t, "select count(*) from platform.outbox_events where event_type = 'outpatient_clinical.migration.completed'")).isEqualTo(1);   // real run only
        assertThat(count(t, "select count(*) from platform.migration_run where module = 'outpatient_clinical' and not dry_run")).isEqualTo(1);   // real run audited
        assertThat(count(t, "select count(*) from platform.migration_run where module = 'outpatient_clinical' and dry_run")).isGreaterThanOrEqualTo(1);   // so is the dry run

        // second real run: everything importable is now skipped, nothing is inserted twice, the report still reconciles
        var again = outpatient.run(c, "fac_m", export, false);
        assertThat(counts(again)).containsExactly("preconsults:8/0/3/5", "vitals:4/0/1/3", "encounters:4/0/1/3", "followups:4/0/2/2");
        assertThat(again.reconciled()).isTrue();
        assertThat(count(t, "select count(*) from outpatient_clinical.preconsult")).isEqualTo(2);

        // a follow-up status change after the import does not make the re-run look unreconciled
        tx.execute(c, () -> app.update("update outpatient_clinical.follow_up set status = 'resolved' where id = 'f-1'"));
        assertThat(outpatient.run(c, "fac_m", export, false).reconciled()).isTrue();

        // tenant isolation (read and write): another tenant sees nothing and cannot import records for this tenant's patients
        assertThat(count("ten_l2", "select count(*) from outpatient_clinical.encounter")).isZero();
        assertThat(count("ten_l2", "select count(*) from platform.migration_run")).isZero();
        var foreign = outpatient.run(admin("ten_l2", "*"), "fac_m", export, false);
        assertThat(foreign.entities().stream().mapToInt(Reconciliation.EntityReport::imported).sum()).isZero();   // the patients do not exist for that tenant
        assertThat(count(t, "select count(*) from outpatient_clinical.preconsult")).isEqualTo(2);
    }

    @Test
    void outpatientRolesFacilityAndSize() throws Exception {
        var export = new OutpatientMigrationService.LegacyExport(List.of(), List.of(), List.of(), List.of());
        for (String role : new String[] {"clinician", "saas_admin", "nurse"}) {
            assertThatThrownBy(() -> outpatient.run(new TenantContext("ten_l3", Set.of("*"), "u", Set.of(role), false), "fac_m", export, true)).isInstanceOf(OutpatientException.class).hasMessageContaining("role");
        }
        assertThatThrownBy(() -> outpatient.run(admin("ten_l3", "fac_x"), "fac_m", export, true)).isInstanceOf(OutpatientException.class).hasMessageContaining("facility");
        assertThatThrownBy(() -> outpatient.run(admin("ten_l3", "*"), " ", export, true)).isInstanceOf(OutpatientException.class);
        var big = new ArrayList<OutpatientMigrationService.LegacyPreconsult>();
        for (int i = 0; i <= Reconciliation.MAX_RECORDS; i++) big.add(null);
        assertThatThrownBy(() -> outpatient.run(admin("ten_l3", "*"), "fac_m", new OutpatientMigrationService.LegacyExport(big, null, null, null), true)).isInstanceOf(OutpatientException.class).hasMessageContaining("at most");
        var empty = outpatient.run(admin("ten_l3", "*"), "fac_m", null, false);
        assertThat(empty.reconciled()).isTrue();
    }

    // ================================================== orders_medication (stock) ==================================================
    private static StockMigrationService.LegacyExport stockExport() throws Exception {
        return JSON.readValue("{\"inventory\":["
                + item("inv-1", "Paracetamol 500mg", "B-1", "tablet", 120, 20, "2027-05-01")
                + "," + item("inv-2", "Amoxicillin", "B-7", "syrup", 0, 5, "2026-12-31")
                + "," + item("inv-dup", "paracetamol 500MG", "B-1", "tablet", 5, 5, "2027-05-01")           // same name (case-insensitive) + batch as inv-1
                + "," + item("inv-frac", "Ibuprofen", "B-2", "tablet", 10.5, 5, "2027-05-01")
                + "," + item("inv-neg", "Quinine", "B-3", "tablet", -4, 5, "2027-05-01")
                + "," + item("inv-form", "Gauze", "B-4", "bandage", 4, 5, "2027-05-01")
                + "," + item("inv-date", "Zinc", "B-5", "tablet", 4, 5, "2027-13-45")
                + "],\"patients\":[]}", StockMigrationService.LegacyExport.class);
    }

    private static String item(String id, String name, String batch, String form, double qty, double min, String expiry) {
        return "{\"id\":\"" + id + "\",\"name\":\"" + name + "\",\"genericName\":\"g\",\"category\":\"analgesic\",\"form\":\"" + form + "\",\"unit\":\"tab\",\"stockQuantity\":" + qty + ",\"minThreshold\":" + min
                + ",\"batchNumber\":\"" + batch + "\",\"expiryDate\":\"" + expiry + "\"}";
    }

    @Test
    void stockImportWritesOpeningLedgerEntriesAndNeverResetsABalanceOnRerun() throws Exception {
        String t = "ten_l1";
        var c = admin(t, "*");
        var export = stockExport();
        var dry = stock.run(c, "fac_m", export, true);
        assertThat(count(t, "select count(*) from orders_medication.stock_lot")).isZero();
        // W2 (Q-C10): a real run needs a signed lot-level count; none, or an unsigned one, is refused
        assertThatThrownBy(() -> stock.run(c, "fac_m", export, false)).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(StockException.Kind.COUNT_REQUIRED));
        var stockSvc = new com.opeshealth.orders_medication.application.StockService(tx, stockRepo, new OutboxStockEvents(app), new com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys(app), java.time.Clock.systemUTC());
        var ph = new TenantContext(t, Set.of("*"), "u-pharmacist", Set.of("pharmacist"), false);
        var lead = new TenantContext(t, Set.of("*"), "u-lead", Set.of("admin"), false);
        var cnt = stockSvc.createCount(ph, "fac_m", java.time.LocalDate.now(), java.util.List.of(
                new com.opeshealth.orders_medication.application.StockService.CountLineInput("Paracetamol 500mg", "g", com.opeshealth.orders_medication.domain.StockLot.Category.ANALGESIC, com.opeshealth.orders_medication.domain.StockLot.Form.TABLET, "tab", "B-1", java.time.LocalDate.parse("2027-05-01"), "S1", 120),
                new com.opeshealth.orders_medication.application.StockService.CountLineInput("Amoxicillin", "g", com.opeshealth.orders_medication.domain.StockLot.Category.ANALGESIC, com.opeshealth.orders_medication.domain.StockLot.Form.SYRUP, "tab", "B-7", java.time.LocalDate.parse("2026-12-31"), "S2", 0)), "cnt-1");
        assertThatThrownBy(() -> stock.run(c, "fac_m", export, false, cnt.id())).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(StockException.Kind.COUNT_REQUIRED));   // draft
        stockSvc.signCount(ph, cnt.id(), com.opeshealth.orders_medication.domain.StockCount.SignerRole.PHARMACIST);
        stockSvc.signCount(lead, cnt.id(), com.opeshealth.orders_medication.domain.StockCount.SignerRole.CLINIC_LEAD);
        var real = stock.run(c, "fac_m", export, false, cnt.id());
        assertThat(counts(real)).isEqualTo(counts(dry)).containsExactly("inventory:7/2/0/5");
        assertThat(real.reconciled()).isTrue();
        var reasons = real.entities().get(0).rejections().stream().map(r -> r.id() + ": " + r.reason()).toList();
        assertThat(reasons).anySatisfy(r -> assertThat(r).contains("inv-dup", "already exists"));
        assertThat(reasons).anySatisfy(r -> assertThat(r).contains("inv-frac", "whole number"));
        assertThat(reasons).anySatisfy(r -> assertThat(r).contains("inv-neg"));
        assertThat(reasons).anySatisfy(r -> assertThat(r).contains("inv-form"));
        assertThat(reasons).anySatisfy(r -> assertThat(r).contains("inv-date", "expiryDate"));
        // projection == ledger: one opening receipt for the lot with stock, none for the empty lot
        assertThat(count(t, "select on_hand from orders_medication.stock_lot where id = 'inv-1'")).isEqualTo(120);
        assertThat(count(t, "select count(*) from orders_medication.stock_movement where lot_id = 'inv-1' and kind = 'receipt' and quantity = 120 and reason = 'legacy import opening balance' and actor = 'legacy-import'")).isEqualTo(1);
        assertThat(count(t, "select count(*) from orders_medication.stock_movement where lot_id = 'inv-2'")).isZero();
        assertThat(count(t, "select coalesce(sum(quantity),0)::int from orders_medication.stock_movement where lot_id = 'inv-1'")).isEqualTo(120);

        // a dispense after the import, then a re-run: the balance is NOT reset and the report still reconciles
        tx.execute(c, () -> stockRepo.applyMovement(t, stockRepo.findLot(t, "inv-1", false).orElseThrow(), StockMovement.Kind.DISPENSE, -20, "enc-x", "test", false, "u", java.time.Instant.now()));
        var again = stock.run(c, "fac_m", export, false, cnt.id());
        assertThat(counts(again)).containsExactly("inventory:7/0/2/5");
        assertThat(again.reconciled()).isTrue();
        assertThat(count(t, "select on_hand from orders_medication.stock_lot where id = 'inv-1'")).isEqualTo(100);

        // RLS: another tenant sees no lots; the audit row exists for this tenant only
        assertThat(count("ten_l4", "select count(*) from orders_medication.stock_lot")).isZero();
        assertThat(count(t, "select count(*) from platform.migration_run where module = 'orders_medication' and not dry_run")).isEqualTo(2);
        assertThat(count("ten_l4", "select count(*) from platform.migration_run")).isZero();
        assertThatThrownBy(() -> stock.run(new TenantContext(t, Set.of("*"), "u", Set.of("clinician"), false), "fac_m", export, true)).isInstanceOf(StockException.class);
        assertThatThrownBy(() -> stock.run(admin(t, "fac_other"), "fac_m", export, true)).isInstanceOf(StockException.class);
    }

    // ================================================== revenue_cycle (invoices, payments) ==================================================
    private static String inv(String id, String pid, String lineTotal, String subtotal, String tax, String discount, String total, String balance, String status) {
        return "{\"id\":\"" + id + "\",\"patientId\":\"" + pid + "\",\"patientName\":\"Bill Patient\",\"issuedAt\":\"" + YEAR + "-01-10T09:00:00.000Z\",\"dueDate\":\"" + YEAR + "-02-10\",\"status\":\"" + status + "\","
                + "\"lines\":[{\"id\":\"l1\",\"description\":\"Consultation\",\"quantity\":2,\"unitPrice\":5000,\"total\":" + lineTotal + ",\"category\":\"consultation\"}],"
                + "\"subtotal\":" + subtotal + ",\"tax\":" + tax + ",\"discount\":" + discount + ",\"totalAmount\":" + total + ",\"balanceDue\":" + balance + "}";
    }

    private static String pay(String id, String invoiceId, String amount, String method, String ref) {
        return "{\"id\":\"" + id + "\",\"invoiceId\":\"" + invoiceId + "\",\"amount\":" + amount + ",\"method\":\"" + method + "\",\"provider\":\"MTN\",\"reference\":\"" + ref + "\",\"timestamp\":\"" + YEAR + "-01-11T09:00:00.000Z\",\"recordedBy\":\"Cashier C\"}";
    }

    @Test
    void billingImportChecksMoneyNeverRoundsRaisesNumberingAndReportsPaymentMismatches() throws Exception {
        String t = "ten_l1";
        String pid = patient(t, "fac_b", "Bill Patient"), other = patient(t, "fac_other", "Elsewhere");
        var c = admin(t, "*");
        String n200 = "INV-" + YEAR + "-0200";
        var export = JSON.readValue("{\"invoices\":["
                + inv(n200, pid, "10000", "10000", "0", "0", "10000", "4000", "partial")
                + "," + inv("INV-" + YEAR + "-0201", pid, "10000", "10000", "1900", "400", "11500", "0", "paid")
                + "," + inv("INV-" + YEAR + "-0202", pid, "10000", "10000", "0", "0", "9999", "9999", "unpaid")                  // total != subtotal + tax - discount
                + "," + inv("INV-" + YEAR + "-0203", pid, "9000", "9000", "0", "0", "9000", "9000", "unpaid")                    // line total != qty x unit price
                + "," + inv("INV-" + YEAR + "-0204", pid, "10000", "10000", "0", "0", "10000", "10000.5", "unpaid")              // fractional XAF
                + "," + inv("INV-" + YEAR + "-0205", pid, "10000", "10000", "0", "0", "10000", "500", "paid")                    // paid but owes
                + "," + inv("INV-" + YEAR + "-0206", other, "10000", "10000", "0", "0", "10000", "10000", "unpaid")              // patient of another facility
                + "," + inv("INV-" + YEAR + "-0207", "ghost", "10000", "10000", "0", "0", "10000", "10000", "unpaid")
                + "],\"payments\":["
                + pay("PAY-" + YEAR + "-0300", n200, "6000", "cash", "")
                + "," + pay("PAY-" + YEAR + "-0301", "INV-" + YEAR + "-0201", "11000", "mobile_money", "MOMO-1")                    // 11000 != the 11500 the balance implies
                + "," + pay("PAY-" + YEAR + "-0302", n200, "100", "mobile_money", "MOMO-1")                                          // duplicate reference
                + "," + pay("PAY-" + YEAR + "-0303", "INV-missing", "100", "cash", "")
                + "," + pay("PAY-" + YEAR + "-0304", n200, "0", "cash", "")
                + "," + pay("PAY-" + YEAR + "-0305", n200, "100", "cheque", "")
                + "," + pay("PAY-" + YEAR + "-0306", n200, "100", "bank_transfer", "")                                              // non-cash needs a reference
                + "]}", BillingMigrationService.LegacyExport.class);

        var dry = billing.run(c, "fac_b", export, true);
        assertThat(count(t, "select count(*) from revenue_cycle.invoice")).isZero();
        var real = billing.run(c, "fac_b", export, false);
        assertThat(counts(real)).isEqualTo(counts(dry)).containsExactly("invoices:8/2/0/6", "payments:7/2/0/5");
        assertThat(real.reconciled()).isTrue();
        assertThat(real.warnings()).hasSize(1).first().asString().contains("INV-" + YEAR + "-0201", "11500", "11000");
        assertThat(dry.warnings()).isEqualTo(real.warnings());
        var reasons = real.entities().stream().flatMap(e -> e.rejections().stream()).map(r -> r.id() + ": " + r.reason()).toList();
        assertThat(reasons).anySatisfy(r -> assertThat(r).contains("0202", "totalAmount"));
        assertThat(reasons).anySatisfy(r -> assertThat(r).contains("0203", "line total"));
        assertThat(reasons).anySatisfy(r -> assertThat(r).contains("0204", "no fractions are rounded"));
        assertThat(reasons).anySatisfy(r -> assertThat(r).contains("0205", "paid invoice"));
        assertThat(reasons).anySatisfy(r -> assertThat(r).contains("0206", "another facility"));
        assertThat(reasons).anySatisfy(r -> assertThat(r).contains("0207", "unknown patient"));
        assertThat(reasons).anySatisfy(r -> assertThat(r).contains("0302", "reference already recorded"));
        assertThat(reasons).anySatisfy(r -> assertThat(r).contains("0303", "unknown invoice"));
        assertThat(reasons).anySatisfy(r -> assertThat(r).contains("0304"));

        // legacy numbers are the printed numbers; the stored balance is the legacy one (not adjusted); whole XAF
        assertThat(count(t, "select count(*) from revenue_cycle.invoice where id = ? and invoice_number = ? and balance_due = 4000 and status = 'partial' and created_by_actor = 'legacy-import'", n200, n200)).isEqualTo(1);
        assertThat(count(t, "select count(*) from revenue_cycle.invoice_line where invoice_id = ? and total = 10000", n200)).isEqualTo(1);
        assertThat(count(t, "select count(*) from revenue_cycle.payment where recorded_by_actor = 'legacy-import:Cashier C' and shift_id is null")).isEqualTo(2);
        assertThat(count(t, "select count(*) from platform.outbox_events where event_type like 'revenue_cycle.payment.%' or event_type = 'revenue_cycle.invoice.issued'")).isZero();   // no side-effect events

        // new documents continue after the highest imported number instead of colliding with it
        var newInvoice = billingService.createInvoice(c, new BillingService.InvoiceInput(pid, java.time.LocalDate.now().plusDays(30), null,
                List.of(new com.opeshealth.revenue_cycle.domain.Billing.Line("Lab", 1, 2500, com.opeshealth.revenue_cycle.domain.Billing.Category.LAB)), 0, 0, null), "k-new");
        assertThat(newInvoice.invoiceNumber()).isEqualTo("INV-" + YEAR + "-202");

        // re-run: nothing inserted twice; a payment made after the import (balance moves) does not break reconciliation
        billingService.recordPayment(c, new BillingService.PaymentInput(n200, 1000, com.opeshealth.revenue_cycle.domain.Billing.Method.CASH, null, null), "k-pay");
        var again = billing.run(c, "fac_b", export, false);
        assertThat(counts(again)).containsExactly("invoices:8/0/2/6", "payments:7/0/2/5");
        assertThat(again.reconciled()).isTrue();
        assertThat(count(t, "select count(*) from revenue_cycle.invoice where id like ?", "INV-" + YEAR + "-02%")).isEqualTo(2);

        // role, facility and RLS (read and write)
        assertThatThrownBy(() -> billing.run(new TenantContext(t, Set.of("*"), "u", Set.of("clinician"), false), "fac_b", export, true)).isInstanceOf(RevenueException.class);
        assertThatThrownBy(() -> billing.run(admin(t, "fac_other"), "fac_b", export, true)).isInstanceOf(RevenueException.class);
        assertThat(count("ten_l5", "select count(*) from revenue_cycle.invoice")).isZero();
        var foreign = billing.run(admin("ten_l5", "*"), "fac_b", export, false);
        assertThat(foreign.entities().stream().mapToInt(Reconciliation.EntityReport::imported).sum()).isZero();
    }

    // ================================================== HTTP ==================================================
    private static org.springframework.test.web.servlet.ResultActions send(String path, String body) throws Exception {
        return mvc.perform(post("/api/v1/" + path + "/migrations").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void migrationEndpointsAreAdminOnlyFlagGatedAndReturnTheReconciliationReport() throws Exception {
        String body = "{\"facilityId\":\"fac_h\",\"dryRun\":true,\"data\":{\"inventory\":[" + item("inv-h", "Http Drug", "H-1", "tablet", 3, 1, "2027-05-01") + "],\"invoices\":[],\"preconsults\":[],\"changelog\":[]}}";
        TenantContextHolder.set(admin("ten_l6", "*"));                       // flag OFF for this tenant => 404 on all three
        for (String m : new String[] {"outpatient-clinical", "orders-medication", "revenue-cycle"}) send(m, body).andExpect(status().isNotFound());
        TenantContextHolder.set(new TenantContext("ten_l1", Set.of("*"), "u", Set.of("clinician"), false));   // flag ON, wrong role => 403
        for (String m : new String[] {"outpatient-clinical", "orders-medication", "revenue-cycle"}) send(m, body).andExpect(status().isForbidden());
        TenantContextHolder.set(admin("ten_l1", "*"));
        send("orders-medication", body).andExpect(status().isOk()).andExpect(jsonPath("$.module").value("orders_medication")).andExpect(jsonPath("$.dryRun").value(true))
                .andExpect(jsonPath("$.reconciled").value(true)).andExpect(jsonPath("$.entities[0].imported").value(1));
        send("outpatient-clinical", body).andExpect(status().isOk()).andExpect(jsonPath("$.entities.length()").value(4));
        send("revenue-cycle", body).andExpect(status().isOk()).andExpect(jsonPath("$.entities.length()").value(2));
        send("orders-medication", "{\"dryRun\":true,\"data\":{}}").andExpect(status().isBadRequest());   // facilityId is required
    }
}
