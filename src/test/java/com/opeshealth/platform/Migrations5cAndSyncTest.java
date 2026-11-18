package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.governance.api.GovernanceProblemAdvice;
import com.opeshealth.governance.application.FormService;
import com.opeshealth.governance.application.GovernanceException;
import com.opeshealth.governance.application.GovernanceMigrationService;
import com.opeshealth.governance.application.GovernanceService;
import com.opeshealth.governance.domain.Forms.Field;
import com.opeshealth.governance.domain.Forms.FieldType;
import com.opeshealth.governance.infrastructure.JdbcGovernanceRepository;
import com.opeshealth.governance.infrastructure.OutboxGovernanceEvents;
import com.opeshealth.governance.infrastructure.sync.GovernanceSyncHandlers;
import com.opeshealth.hospital_operations.api.OperationsProblemAdvice;
import com.opeshealth.hospital_operations.application.OperationsException;
import com.opeshealth.hospital_operations.application.OperationsMigrationService;
import com.opeshealth.hospital_operations.application.OperationsService;
import com.opeshealth.hospital_operations.domain.Operations;
import com.opeshealth.hospital_operations.infrastructure.JdbcOperationsRepository;
import com.opeshealth.hospital_operations.infrastructure.OutboxOperationsEvents;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.patient_engagement.api.EngagementProblemAdvice;
import com.opeshealth.patient_engagement.application.EngagementMigrationService;
import com.opeshealth.patient_engagement.application.EngagementService;
import com.opeshealth.patient_engagement.infrastructure.JdbcEngagementRepository;
import com.opeshealth.patient_engagement.infrastructure.OutboxEngagementEvents;
import com.opeshealth.patient_engagement.infrastructure.sync.EngagementSyncHandlers;
import com.opeshealth.platform.application.EntitySyncHandler;
import com.opeshealth.platform.application.SyncService;
import com.opeshealth.platform.application.SyncService.Change;
import com.opeshealth.platform.application.SyncService.Result;
import com.opeshealth.platform.application.SyncService.Status;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.CallerTransaction;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcMigrationRuns;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.revenue_cycle.api.RevenueProblemAdvice;
import com.opeshealth.revenue_cycle.application.BillingMigrationService;
import com.opeshealth.revenue_cycle.application.CashMigrationService;
import com.opeshealth.revenue_cycle.application.CashService;
import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.revenue_cycle.domain.Cash;
import com.opeshealth.revenue_cycle.infrastructure.JdbcCashRepository;
import com.opeshealth.revenue_cycle.infrastructure.JdbcRevenueRepository;
import com.opeshealth.revenue_cycle.infrastructure.OutboxRevenueEvents;
import com.opeshealth.specialties.infrastructure.JdbcSpecialtiesRepository;
import com.opeshealth.specialties.infrastructure.OutboxSpecialtiesEvents;
import com.opeshealth.specialties.infrastructure.sync.SpecialtiesSyncHandlers;
import com.opeshealth.workforce.api.WorkforceProblemAdvice;
import com.opeshealth.workforce.application.WorkforceException;
import com.opeshealth.workforce.application.WorkforceMigrationService;
import com.opeshealth.workforce.domain.CameroonPayroll;
import com.opeshealth.workforce.infrastructure.JdbcWorkforceRepository;
import com.opeshealth.workforce.infrastructure.OutboxWorkforceEvents;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDate;
import java.time.Year;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Pass 5C: legacy-export importers for the revenue_cycle cash entities (conventions, letters of guarantee with a rebuilt consumption ledger, closed shifts),
 * hospital_operations, workforce (staff + recomputed draft payslips), governance (terminology, versioned forms, rules, change requests) and patient_engagement
 * (templates, SMS log never "delivered"), plus the offline sync handlers for governance form submissions, chat messages and specialties enrolments. Real
 * PostgreSQL as the NOBYPASSRLS role: counts, rejection reasons, dry run == real run, idempotent re-runs, reconciliation checksums, counters, RLS, roles, HTTP.
 */
class Migrations5cAndSyncTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static CashMigrationService cashMig;
    private static CashService cash;
    private static OperationsMigrationService opsMig;
    private static OperationsService ops;
    private static WorkforceMigrationService workMig;
    private static GovernanceMigrationService govMig;
    private static GovernanceService gov;
    private static FormService forms;
    private static EngagementMigrationService engMig;
    private static SyncService sync;
    private static MockMvc mvc;
    private static final JsonMapper JSON = JsonMapper.builder().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
    private static final int Y = Year.now().getValue();
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(Migrations5cAndSyncTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE m5_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_m' || g, 'M' || g FROM generate_series(1, 30) g");
            // D210: the governance/engagement/specialties sync handlers enforce their module flag; ON for the sync tenants m13..m18, ten_m30 keeps them OFF
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) SELECT 'ten_m' || g, f, true FROM generate_series(13, 18) g, "
                    + "unnest(ARRAY['api.governance','api.patient_engagement','api.specialties']) f ON CONFLICT DO NOTHING");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) SELECT 'ten_m1', f, true FROM unnest(ARRAY['api.revenue_cycle','api.hospital_operations','api.workforce','api.governance','api.patient_engagement']) f");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("m5_login", "postgres"), "m5_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        var idem = new JdbcIdempotencyKeys(app);
        var runs = new JdbcMigrationRuns(app);
        var joined = new CallerTransaction();
        var syncFlags = new com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags(joined, app);
        var mapper = JsonMapper.builder().build();
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);

        var cRepo = new JdbcCashRepository(app);
        var rDir = new com.opeshealth.revenue_cycle.infrastructure.PatientAccessPatientDirectory(patients);
        var rEvents = new OutboxRevenueEvents(app);
        cashMig = new CashMigrationService(tx, cRepo, rDir, rEvents, runs, CLOCK);
        cash = new CashService(tx, cRepo, rDir, rEvents, idem, CLOCK);
        var billing = new BillingMigrationService(tx, new JdbcRevenueRepository(app), rDir, rEvents, runs, CLOCK);

        var oRepo = new JdbcOperationsRepository(app);
        var oDir = new com.opeshealth.hospital_operations.infrastructure.PatientAccessPatientDirectory(patients);
        var oEvents = new OutboxOperationsEvents(app);
        opsMig = new OperationsMigrationService(tx, oRepo, oDir, oEvents, runs, CLOCK);
        ops = new OperationsService(tx, oRepo, oDir, oEvents, idem, CLOCK);

        var wRepo = new JdbcWorkforceRepository(app);
        workMig = new WorkforceMigrationService(tx, wRepo, new OutboxWorkforceEvents(app), runs, CLOCK).withPayrollParameters(com.opeshealth.workforce.PayrollFixtures.port());

        var gRepo = new JdbcGovernanceRepository(app);
        var gDir = new com.opeshealth.governance.infrastructure.PatientAccessPatientDirectory(patients);
        var gEvents = new OutboxGovernanceEvents(app);
        govMig = new GovernanceMigrationService(tx, gRepo, gEvents, runs, CLOCK);
        gov = new GovernanceService(tx, gRepo, gEvents, idem, CLOCK);
        forms = new FormService(tx, gRepo, gDir, gEvents, idem, CLOCK);

        var eRepo = new JdbcEngagementRepository(app);
        var eDir = new com.opeshealth.patient_engagement.infrastructure.PatientAccessPatientDirectory(patients);
        var eEvents = new OutboxEngagementEvents(app);
        engMig = new EngagementMigrationService(tx, eRepo, eDir, eEvents, runs, CLOCK);

        var sRepo = new JdbcSpecialtiesRepository(app);
        var sDir = new com.opeshealth.specialties.infrastructure.PatientAccessPatientDirectory(patients);
        var sEvents = new OutboxSpecialtiesEvents(app);

        List<EntitySyncHandler> handlers = new ArrayList<>();
        handlers.addAll(GovernanceSyncHandlers.of(new FormService(joined, gRepo, gDir, gEvents, idem, CLOCK), mapper, syncFlags));
        handlers.addAll(EngagementSyncHandlers.of(new EngagementService(joined, eRepo, eDir, eEvents, idem, CLOCK), mapper, syncFlags));
        handlers.addAll(SpecialtiesSyncHandlers.of(new com.opeshealth.specialties.application.ProgramsService(joined, sRepo, sDir, sEvents, idem, CLOCK), mapper, syncFlags));
        sync = new SyncService(tx, app, SyncService.DEFAULT_REVIEW_ENTITIES, 100, handlers);

        mvc = MockMvcBuilders.standaloneSetup(new com.opeshealth.revenue_cycle.api.MigrationController(billing, flags),
                        new com.opeshealth.revenue_cycle.api.CashMigrationController(cashMig, flags),
                        new com.opeshealth.hospital_operations.api.MigrationController(opsMig, flags),
                        new com.opeshealth.workforce.api.MigrationController(workMig, flags),
                        new com.opeshealth.governance.api.MigrationController(govMig, flags),
                        new com.opeshealth.patient_engagement.api.MigrationController(engMig, flags))
                .setControllerAdvice(new RevenueProblemAdvice(), new OperationsProblemAdvice(), new WorkforceProblemAdvice(), new GovernanceProblemAdvice(), new EngagementProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    // ---- helpers ----------------------------------------------------------------------------------------------------------
    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac.length == 0 ? new String[] {"*"} : fac), "dev-" + role, Set.of(role), false); }

    private static TenantContext admin(String tenant, String... fac) { return ctx(tenant, "admin", fac); }

    private static String patient(String tenant, String facility, String name) {
        return patients.register(admin(tenant), facility, new Patient(null, null, null, null, name, 40, Patient.Gender.FEMALE, "+237600000055", "V", null, null, null, null, List.of(), List.of(), null, null, 0)).id();
    }

    private static int count(String tenant, String sql, Object... args) { return tx.execute(admin(tenant), () -> app.queryForObject(sql, Integer.class, args)); }

    private static Reconciliation.EntityReport ent(Reconciliation.Report r, String name) { return r.entities().stream().filter(e -> e.entity().equals(name)).findFirst().orElseThrow(); }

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

    private static void assertRejected(Reconciliation.Report r, String idPart, String reasonPart) {
        assertThat(reasons(r)).anySatisfy(s -> assertThat(s).contains(idPart, reasonPart));
    }

    /** Builds an object with insertion order from alternating key/value arguments; a null value is kept (JSON null). */
    private static Map<String, Object> o(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private static <T> T export(Object map, Class<T> type) { return JSON.readValue(JSON.writeValueAsString(map), type); }

    private static int auditRows(String tenant, String module) { return count(tenant, "select count(*) from platform.migration_run where module = ?", module); }

    // ================================================== cash: conventions, letters of guarantee, shifts ==================================================
    private static Map<String, Object> conv(String id, String code, String type, Object discount) {
        return o("id", id, "conventionCode", code, "payerName", "Payer " + id, "payerType", type, "negotiatedDiscountPct", discount, "defaultCoPayPct", 20, "annualCeilingPerBeneficiaryXaf", 500000,
                "claimSubmissionChannel", "API_REST", "paymentTermsDays", 30, "validFrom", Y + "-01-01", "validUntil", Y + "-12-31", "status", "active", "contactPerson", "Contact", "contactPhone", "+237600000001");
    }

    private static Map<String, Object> letter(String id, String pec, String pid, String convId, Object ceiling, Object consumed, String status, List<String> services) {
        return o("id", id, "pecNumber", pec, "patientId", pid, "patientName", "Cash Patient", "payerName", "Payer", "conventionId", convId, "coveragePct", 80, "ceilingAmountXaf", ceiling, "consumedAmountXaf", consumed,
                "coveredServices", services, "issuedAt", Y + "-01-05", "expiresAt", Y + "-12-31", "authorizedBy", "Dr A", "status", status);
    }

    private static Map<String, Object> shift(String id, String code, String status, Object cashIn, Object counted, Object variance, String signOff) {
        return o("id", id, "shiftCode", code, "cashierId", "c-77", "cashierName", "Cashier C", "deskName", "Desk 1", "openedAt", Y + "-01-05T07:00:00.000Z", "closedAt", status.equals("open") ? null : Y + "-01-05T15:00:00.000Z",
                "status", status, "openingFloatXaf", 10000, "cashCollectedXaf", cashIn, "mtnMomoCollectedXaf", 2000, "orangeMoneyCollectedXaf", 0, "insurancePecVouchersXaf", 0, "refundsDisbursedXaf", 0,
                "expectedClosingCashXaf", 10000 + ((Number) cashIn).intValue(), "countedPhysicalCashXaf", counted, "varianceXaf", variance, "supervisorSignOff", signOff);
    }

    @Test
    void cashImportRebuildsTheConsumptionLedgerRejectsOpenShiftsAndRaisesCounters() {
        String t = "ten_m2";
        String pid = patient(t, "fac_c", "Cash Patient"), other = patient(t, "fac_other", "Elsewhere");
        var c = admin(t);
        var svc = List.of("consultation", "laboratory");
        var data = o("conventions", List.of(
                        conv("conv-1", "CONV-CMR-" + Y + "-07", "national_social_security", 10),
                        conv("conv-2", "CONV-CMR-" + Y + "-08", "mutuelle_de_sante", 5),
                        conv("conv-bad", "CONV-X-1", "private_insurer", 150),
                        conv("conv-dup", "CONV-CMR-" + Y + "-07", "private_insurer", 10),
                        conv("conv-frac", "CONV-X-2", "private_insurer", 10.5)),
                "letters", List.of(
                        letter("let-1", "PEC-CM-" + Y + "-8850", pid, "conv-1", 100000, 30000, "active", svc),
                        letter("let-2", "PEC-CM-" + Y + "-8851", pid, "conv-2", 50000, 50000, "exhausted", svc),
                        letter("let-exh", "PEC-CM-" + Y + "-8852", pid, "conv-1", 50000, 100, "exhausted", svc),
                        letter("let-over", "PEC-CM-" + Y + "-8853", pid, "conv-1", 50000, 60000, "active", svc),
                        letter("let-noconv", "PEC-CM-" + Y + "-8854", pid, "nope", 50000, 0, "active", svc),
                        letter("let-full", "PEC-CM-" + Y + "-8855", pid, "conv-1", 1000, 1000, "active", svc),
                        letter("let-other", "PEC-CM-" + Y + "-8856", other, "conv-1", 1000, 0, "active", svc),
                        letter("let-dupnum", "PEC-CM-" + Y + "-8850", pid, "conv-1", 1000, 0, "active", svc),
                        letter("let-nosvc", "PEC-CM-" + Y + "-8857", pid, "conv-1", 1000, 0, "active", List.of())),
                "shifts", List.of(
                        shift("shift-1", "CSH-" + Y + "0105-03", "closed_balanced", 150000, 160000, 0, "Sup S"),
                        shift("shift-2", "CSH-" + Y + "0105-04", "closed_variance", 5000, 14000, -1000, "Sup S"),
                        shift("shift-open", "CSH-" + Y + "0105-05", "open", 0, null, null, null),
                        shift("shift-badvar", "CSH-" + Y + "0105-06", "closed_variance", 5000, 15000, 500, "Sup S"),
                        shift("shift-badstatus", "CSH-" + Y + "0105-07", "closed_balanced", 5000, 14000, -1000, "Sup S"),
                        shift("shift-nosign", "CSH-" + Y + "0105-08", "closed_balanced", 5000, 15000, 0, null)));
        var ex = export(data, CashMigrationService.LegacyExport.class);

        var dry = cashMig.run(c, "fac_c", ex, true);
        assertThat(count(t, "select count(*) from revenue_cycle.payer_convention")).isZero();
        var real = cashMig.run(c, "fac_c", ex, false);
        assertThat(counts(real)).isEqualTo(counts(dry)).containsExactly("payerConventions:5/2/0/3", "lettersOfGuarantee:9/2/0/7", "cashierShifts:6/2/0/4");
        assertReconciled(dry);
        assertReconciled(real);
        assertRejected(real, "conv-bad", "between 0 and 100");
        assertRejected(real, "conv-dup", "convention code already used");
        assertRejected(real, "conv-frac", "no fractions are rounded");
        assertRejected(real, "let-exh", "exhausted letter must have consumed = ceiling");
        assertRejected(real, "let-over", "exceeds the ceiling");
        assertRejected(real, "let-noconv", "unknown convention");
        assertRejected(real, "let-full", "cannot have reached its ceiling");
        assertRejected(real, "let-other", "another facility");
        assertRejected(real, "let-dupnum", "PEC number already used");
        assertRejected(real, "let-nosvc", "covered service");
        assertRejected(real, "shift-open", "open shifts are not imported");
        assertRejected(real, "shift-badvar", "varianceXaf 500");
        assertRejected(real, "shift-badstatus", "does not match the variance");
        assertRejected(real, "shift-nosign", "supervisorSignOff is required");

        // letters: the consumed total is rebuilt as ONE ledger entry, so ledger == consumed; exhausted stays exhausted
        assertThat(count(t, "select count(*) from revenue_cycle.pec_consumption where pec_id = 'let-1' and amount_xaf = 30000 and reference = 'legacy-import' and consumed_by_actor = 'legacy-import'")).isEqualTo(1);
        assertThat(count(t, "select count(*) from revenue_cycle.pec_consumption")).isEqualTo(2);
        assertThat(count(t, "select count(*) from revenue_cycle.letter_of_guarantee l where consumed_amount_xaf = (select coalesce(sum(amount_xaf), 0) from revenue_cycle.pec_consumption p where p.pec_id = l.id)")).isEqualTo(2);
        assertThat(count(t, "select count(*) from revenue_cycle.letter_of_guarantee where id = 'let-2' and status = 'exhausted' and consumed_amount_xaf = ceiling_amount_xaf")).isEqualTo(1);
        // shifts: closed only; the variance is the recomputed one; imported shifts never block a cashier from opening a new one
        assertThat(count(t, "select count(*) from revenue_cycle.cashier_shift where status = 'open'")).isZero();
        assertThat(count(t, "select count(*) from revenue_cycle.cashier_shift where id = 'shift-2' and variance_xaf = -1000 and status = 'closed_variance' and cashier_actor = 'legacy:c-77' and facility_id = 'fac_c'")).isEqualTo(1);
        assertThat(count(t, "select count(*) from revenue_cycle.cashier_shift where id = 'shift-1' and expected_closing_cash_xaf = 160000 and variance_xaf = 0")).isEqualTo(1);
        assertThat(cash.openShift(c, new CashService.ShiftInput("fac_c", "Real Cashier", "Desk 2", 1000, null), "k-open").status()).isEqualTo(Cash.ShiftStatus.OPEN);
        // counters continue after the highest imported numbers
        var next = cash.registerConvention(c, new CashService.ConventionInput("New Payer", Cash.PayerType.PRIVATE_INSURER, 0, 0, 0, Cash.Channel.PORTAL, 0, LocalDate.now(), LocalDate.now().plusDays(10), null, null, null), "k-conv");
        assertThat(next.code()).isEqualTo("CONV-CMR-" + Y + "-09");
        var pec = cash.issueLetter(c, new CashService.LetterInput(pid, "conv-1", 50, 1000, List.of(Cash.Service.PHARMACY), LocalDate.now(), LocalDate.now().plusDays(10), null, null), "k-pec");
        assertThat(pec.pecNumber()).isEqualTo("PEC-CM-" + Y + "-8852");
        assertThat(count(t, "select next_value from revenue_cycle.sequence_counter where name = 'shift-" + Y + "0105' and facility_id = 'fac_c'")).isEqualTo(5);
        // consumption through the normal path still works on an imported letter and the ledger keeps adding up
        cash.consume(c, "let-1", 1000, "after import");
        assertThat(count(t, "select count(*) from revenue_cycle.letter_of_guarantee l where consumed_amount_xaf = (select coalesce(sum(amount_xaf), 0) from revenue_cycle.pec_consumption p where p.pec_id = l.id) and id = 'let-1'")).isEqualTo(1);

        // idempotent re-run: skipped, never overwritten, still reconciled
        var again = cashMig.run(c, "fac_c", ex, false);
        assertThat(counts(again)).containsExactly("payerConventions:5/0/2/3", "lettersOfGuarantee:9/0/2/7", "cashierShifts:6/0/2/4");
        assertReconciled(again);
        assertThat(count(t, "select count(*) from revenue_cycle.pec_consumption where reference = 'legacy-import'")).isEqualTo(2);
        assertThat(auditRows(t, "revenue_cycle_cash")).isEqualTo(3);          // dry, real, re-run: every run leaves an audit row

        // role, facility, RLS read and write isolation
        assertThatThrownBy(() -> cashMig.run(ctx(t, "clinician"), "fac_c", ex, true)).isInstanceOf(RevenueException.class);
        assertThatThrownBy(() -> cashMig.run(admin(t, "fac_other"), "fac_c", ex, true)).isInstanceOf(RevenueException.class);
        assertThat(count("ten_m3", "select count(*) from revenue_cycle.payer_convention")).isZero();
        var foreign = cashMig.run(admin("ten_m3"), "fac_c", ex, false);          // patients/conventions are not visible to another tenant
        assertThat(ent(foreign, "lettersOfGuarantee").imported()).isZero();
        assertThat(ent(foreign, "cashierShifts").imported()).isEqualTo(2);        // shifts need no patient: they land in the OTHER tenant only
        assertThat(count(t, "select count(*) from revenue_cycle.cashier_shift where tenant_id = 'ten_m3'")).isZero();
    }

    // ================================================== hospital_operations: resources and bookings ==================================================
    @Test
    void operationsImportRejectsOverlapsInvertedTimesAndKeepsCancelledHistory() {
        String t = "ten_m4";
        String pid = patient(t, "fac_o", "Ops Patient");
        var c = admin(t);
        var existingRes = ops.createResource(c, new OperationsService.ResourceInput("fac_o", "Scanner", Operations.Category.EQUIPMENT, null, null, null), "r-scan");
        ops.book(c, new OperationsService.BookingInput(existingRes.id(), "Existing", null, java.time.Instant.parse("2031-01-01T08:00:00Z"), java.time.Instant.parse("2031-01-01T10:00:00Z")), "b-exist");
        Map<String, Object> d = o("resources", List.of(
                        o("id", "res-1", "name", "Theatre 1", "category", "room", "description", "Main", "status", "available", "location", "Block A"),
                        o("id", "res-2", "name", "Ambulance", "category", "vehicle", "description", "", "status", "maintenance", "location", "Yard"),
                        o("id", "res-3", "name", "theatre 1", "category", "room", "description", "", "status", "available", "location", ""),
                        o("id", "res-4", "name", "Boat", "category", "boat", "description", "", "status", "available", "location", "")),
                "bookings", List.of(
                        o("id", "bk-1", "resourceId", "res-1", "purpose", "Surgery", "patientId", pid, "startTime", "2030-01-01T08:00:00.000Z", "endTime", "2030-01-01T10:00:00.000Z", "bookedBy", "Dr A", "status", "confirmed"),
                        o("id", "bk-2", "resourceId", "res-1", "purpose", "Clash", "startTime", "2030-01-01T09:00:00.000Z", "endTime", "2030-01-01T11:00:00.000Z", "bookedBy", "Dr B", "status", "confirmed"),
                        o("id", "bk-3", "resourceId", "res-1", "purpose", "Back to back", "startTime", "2030-01-01T10:00:00.000Z", "endTime", "2030-01-01T12:00:00.000Z", "bookedBy", "Dr B", "status", "confirmed"),
                        o("id", "bk-4", "resourceId", "res-1", "purpose", "Was cancelled", "startTime", "2030-01-01T08:30:00.000Z", "endTime", "2030-01-01T09:30:00.000Z", "bookedBy", "Dr C", "status", "cancelled"),
                        o("id", "bk-5", "resourceId", "res-1", "purpose", "Inverted", "startTime", "2030-02-01T10:00:00.000Z", "endTime", "2030-02-01T08:00:00.000Z", "bookedBy", "Dr C", "status", "confirmed"),
                        o("id", "bk-6", "resourceId", "res-missing", "purpose", "No resource", "startTime", "2030-03-01T08:00:00.000Z", "endTime", "2030-03-01T09:00:00.000Z", "bookedBy", "Dr C", "status", "confirmed"),
                        o("id", "bk-7", "resourceId", "res-1", "purpose", "Ghost", "patientId", "ghost", "startTime", "2030-04-01T08:00:00.000Z", "endTime", "2030-04-01T09:00:00.000Z", "bookedBy", "Dr C", "status", "confirmed"),
                        o("id", "bk-8", "resourceId", "res-2", "purpose", "History on a resource now in maintenance", "startTime", "2030-05-01T08:00:00.000Z", "endTime", "2030-05-01T09:00:00.000Z", "bookedBy", "Dr C", "status", "confirmed"),
                        o("id", "bk-9", "resourceId", "res-1", "purpose", "Pending", "startTime", "2030-06-01T08:00:00.000Z", "endTime", "2030-06-01T09:00:00.000Z", "bookedBy", "Dr C", "status", "pending"),
                        o("id", "bk-10", "resourceId", existingRes.id(), "purpose", "Clashes with a booking already in the system", "startTime", "2031-01-01T09:00:00.000Z", "endTime", "2031-01-01T11:00:00.000Z", "bookedBy", "Dr C", "status", "confirmed")));
        var ex = export(d, OperationsMigrationService.LegacyExport.class);

        var dry = opsMig.run(c, "fac_o", ex, true);
        assertThat(count(t, "select count(*) from hospital_operations.resource")).isEqualTo(1);   // only the pre-existing one
        var real = opsMig.run(c, "fac_o", ex, false);
        assertThat(counts(real)).isEqualTo(counts(dry)).containsExactly("resources:4/2/0/2", "resourceBookings:10/5/0/5");
        assertReconciled(dry);
        assertReconciled(real);
        assertRejected(real, "res-3", "name already exists");
        assertRejected(real, "res-4", "invalid value 'BOAT' for Category");
        assertRejected(real, "bk-2", "overlaps booking bk-1");
        assertRejected(real, "bk-5", "end time must be after");
        assertRejected(real, "bk-6", "unknown resource");
        assertRejected(real, "bk-7", "unknown patient");
        assertRejected(real, "bk-10", "overlaps existing booking");
        // the DB-level guarantee still holds: no two active bookings of a resource share time
        assertThat(count(t, "select count(*) from hospital_operations.booking a join hospital_operations.booking b on a.tenant_id = b.tenant_id and a.resource_id = b.resource_id and a.id < b.id "
                + "where a.status <> 'cancelled' and b.status <> 'cancelled' and a.start_time < b.end_time and b.start_time < a.end_time")).isZero();
        assertThat(count(t, "select count(*) from hospital_operations.booking where id = 'bk-4' and status = 'cancelled' and cancel_reason = ?", OperationsMigrationService.LEGACY_CANCEL_REASON)).isEqualTo(1);
        assertThat(count(t, "select count(*) from hospital_operations.booking where id = 'bk-1' and booked_by_actor = 'legacy-import:Dr A' and patient_id = ?", pid)).isEqualTo(1);
        assertThat(count(t, "select count(*) from hospital_operations.resource where id = 'res-2' and status = 'maintenance'")).isEqualTo(1);

        var again = opsMig.run(c, "fac_o", ex, false);
        assertThat(counts(again)).containsExactly("resources:4/0/2/2", "resourceBookings:10/0/5/5");
        assertReconciled(again);
        assertThat(auditRows(t, "hospital_operations")).isEqualTo(3);
        assertThatThrownBy(() -> opsMig.run(ctx(t, "clinician"), "fac_o", ex, true)).isInstanceOf(OperationsException.class);
        assertThatThrownBy(() -> opsMig.run(admin(t, "fac_x"), "fac_o", ex, true)).isInstanceOf(OperationsException.class);
        assertThat(count("ten_m5", "select count(*) from hospital_operations.resource")).isZero();
        var otherTenant = opsMig.run(admin("ten_m5"), "fac_o", ex, false);          // another tenant gets its own copy; the patient and the pre-existing resource are invisible to it
        assertThat(ent(otherTenant, "resourceBookings").imported()).isEqualTo(4);
        assertRejected(otherTenant, "bk-1", "unknown patient");
        assertRejected(otherTenant, "bk-10", "unknown resource");
        assertThat(count(t, "select count(*) from hospital_operations.booking")).isEqualTo(6);   // 5 imported + 1 pre-existing: untouched
    }

    // ================================================== workforce: staff + recomputed payslips ==================================================
    private static Map<String, Object> emp(String id, String number, String role, String sys, String email) {
        return o("id", id, "employeeNumber", number, "fullName", "Staff " + id, "role", role, "systemAppRole", sys, "department", "Clinical OPD", "contractType", "Permanent (CDI)", "onmcLicenseNumber", "ONMC-" + id,
                "licenseExpiryDate", "2030-01-01", "hireDate", "2020-01-01", "phone", "+237600000" + id.length(), "email", email, "status", "active", "emergencyContact", "Kin", "lastAppraisalScore", 80,
                "annualLeaveDaysRemaining", 10, "assignedWard", "Ward A");
    }

    private static Map<String, Object> slip(String id, String number, String empId, String empNo, String period, double base, String status, boolean dipe, double netDelta) {
        var r = CameroonPayroll.calculate(com.opeshealth.workforce.PayrollFixtures.ported(), base, 20000, 15000, 30000);
        return o("id", id, "payslipNumber", number, "employeeId", empId, "employeeNumber", empNo, "periodMonth", period, "baseSalaryXaf", base, "onCallAllowanceXaf", 20000, "clinicalRiskAllowanceXaf", 15000,
                "transportHousingAllowanceXaf", 30000, "grossSalaryXaf", r.grossSalaryXaf(), "cnpsPvidEmployeeXaf", r.cnpsPvidEmployeeXaf(), "irppTaxXaf", r.irppTaxXaf(), "cacSurtaxXaf", r.cacSurtaxXaf(),
                "creditFoncierEmployeeXaf", r.creditFoncierEmployeeXaf(), "ravTaxXaf", r.ravTaxXaf(), "tdlTaxXaf", r.tdlTaxXaf(), "totalEmployeeDeductionsXaf", r.totalEmployeeDeductionsXaf(),
                "cnpsFamilyAllowanceEmployerXaf", r.cnpsFamilyAllowanceEmployerXaf(), "cnpsPvidEmployerXaf", r.cnpsPvidEmployerXaf(), "cnpsWorkInjuryEmployerXaf", r.cnpsWorkInjuryEmployerXaf(),
                "totalEmployerCnpsXaf", r.totalEmployerCnpsXaf(), "netPayableXaf", r.netPayableXaf() + netDelta, "paymentMethod", "Bank transfer", "dipeDeclared", dipe, "status", status, "generatedAt", Y + "-03-31T10:00:00.000Z");
    }

    @Test
    void workforceImportRecomputesPayrollRejectsMismatchesAndNeverFabricatesApprovals() {
        String t = "ten_m6";
        var c = admin(t);
        String n7 = "EMP-" + Y + "-007";
        Map<String, Object> d = o("staffEmployees", List.of(
                        emp("emp-1", n7, "Senior Clinician", "clinician", "a@example.org"),
                        emp("emp-2", "EMP-" + Y + "-008", "Lab Scientist", "admin", "b@example.org"),
                        emp("emp-noemail", "EMP-" + Y + "-009", "Lab Scientist", "clinician", ""),
                        emp("emp-role", "EMP-" + Y + "-010", "Porter", "clinician", "c@example.org"),
                        emp("emp-dup", n7, "Lab Scientist", "clinician", "d@example.org"),
                        emp("emp-sys", "EMP-" + Y + "-011", "Lab Scientist", "patient", "e@example.org")),
                "payrollSlips", List.of(
                        slip("p-1", "PAIE-CM-" + Y + "-03-005", "emp-1", n7, Y + "-03", 400000, "draft", false, 0),
                        slip("p-net", "PAIE-CM-" + Y + "-03-006", "emp-2", "EMP-" + Y + "-008", Y + "-03", 400000, "draft", false, 1),         // net off by 1 XAF
                        slip("p-approved", "PAIE-CM-" + Y + "-03-007", "emp-2", "EMP-" + Y + "-008", Y + "-03", 400000, "approved", false, 0),
                        slip("p-dup", "PAIE-CM-" + Y + "-03-008", "emp-1", n7, Y + "-03", 400000, "draft", false, 0),                              // second slip for emp-1 / March
                        slip("p-empno", "PAIE-CM-" + Y + "-03-009", "emp-2", "EMP-OTHER", Y + "-03", 400000, "draft", false, 0),
                        slip("p-ghost", "PAIE-CM-" + Y + "-03-010", "emp-ghost", n7, Y + "-03", 400000, "draft", false, 0),
                        slip("p-frac", "PAIE-CM-" + Y + "-03-011", "emp-2", "EMP-" + Y + "-008", Y + "-03", 400000.5, "draft", false, 0),
                        slip("p-dipe", "PAIE-CM-" + Y + "-03-012", "emp-2", "EMP-" + Y + "-008", Y + "-03", 400000, "draft", true, 0)));
        var ex = export(d, WorkforceMigrationService.LegacyExport.class);

        var dry = workMig.run(c, "fac_w", ex, true);
        assertThat(count(t, "select count(*) from workforce.staff_employee")).isZero();
        var real = workMig.run(c, "fac_w", ex, false);
        assertThat(counts(real)).isEqualTo(counts(dry)).containsExactly("staffEmployees:6/2/0/4", "payrollSlips:8/1/0/7");
        assertReconciled(dry);
        assertReconciled(real);
        assertRejected(real, "emp-noemail", "email is required");
        assertRejected(real, "emp-role", "unknown role");
        assertRejected(real, "emp-dup", "employee number already used");
        assertRejected(real, "emp-sys", "emp-sys");
        assertRejected(real, "p-net", "netPayableXaf");
        assertRejected(real, "p-approved", "no approver or payment date");
        assertRejected(real, "p-dup", "already exists for this employee and month");
        assertRejected(real, "p-empno", "does not match the employee");
        assertRejected(real, "p-ghost", "unknown employee");
        assertRejected(real, "p-frac", "no fractions are rounded");
        assertRejected(real, "p-dipe", "DIPE");
        // the imported slip is a draft with the statutory figures of the ported rule; no invented approver, payment date or CNPS matricule
        var r = CameroonPayroll.calculate(com.opeshealth.workforce.PayrollFixtures.ported(), 400000, 20000, 15000, 30000);
        assertThat(count(t, "select count(*) from workforce.payslip where id = 'p-1' and status = 'draft' and approved_by_actor is null and paid_at is null and cnps_matricule is null and net_payable_xaf = ? and gross_salary_xaf = ?",
                (long) r.netPayableXaf(), (long) r.grossSalaryXaf())).isEqualTo(1);
        assertThat(count(t, "select count(*) from workforce.staff_employee where id = 'emp-1' and facility_id = 'fac_w' and cnps_matricule is null and created_by_actor = 'legacy-import'")).isEqualTo(1);
        // counters continue after the imported numbers
        assertThat(count(t, "select next_value from workforce.sequence_counter where name = 'employee' and scope = ?", String.valueOf(Y))).isEqualTo(9);
        assertThat(count(t, "select next_value from workforce.sequence_counter where name = 'payslip' and scope = ?", Y + "-03")).isEqualTo(6);

        var again = workMig.run(c, "fac_w", ex, false);
        assertThat(counts(again)).containsExactly("staffEmployees:6/0/2/4", "payrollSlips:8/0/1/7");
        assertReconciled(again);
        assertThat(auditRows(t, "workforce")).isEqualTo(3);
        assertThatThrownBy(() -> workMig.run(ctx(t, "clinician"), "fac_w", ex, true)).isInstanceOf(WorkforceException.class);
        assertThatThrownBy(() -> workMig.run(ctx(t, "saas_admin"), "fac_w", ex, true)).isInstanceOf(WorkforceException.class);
        assertThat(count("ten_m7", "select count(*) from workforce.staff_employee")).isZero();
        assertThat(ent(workMig.run(admin("ten_m7"), "fac_w", ex, false), "payrollSlips").imported()).isEqualTo(1);   // own tenant gets its own copy; the first tenant is untouched
        assertThat(count(t, "select count(*) from workforce.payslip")).isEqualTo(1);
    }

    // ================================================== governance ==================================================
    private static Map<String, Object> ffield(String key, String type, boolean required, List<String> options) {
        return o("id", "fld-" + key, "key", key, "labelEn", key + " en", "labelFr", key + " fr", "type", type, "required", required, "options", options);
    }

    private static Map<String, Object> form(String id, String code, int version, String status, List<Map<String, Object>> fields) {
        return o("id", id, "formCode", code, "blueprintSection", "sec-1", "moduleNumber", 7, "titleEn", "Title " + code, "titleFr", "Titre " + code, "version", version, "versionLabel", "v" + version + ".0", "status", status,
                "updatedAt", "2026-0" + version + "-01T00:00:00.000Z", "updatedBy", "Admin A", "changelogNote", "change " + version, "fields", fields);
    }

    @Test
    void governanceImportKeepsAllFormVersionsAndNeverImportsAnApprovedChangeRequest() {
        String t = "ten_m8";
        var c = admin(t);
        List<Map<String, Object>> fs = List.of(ffield("name", "text", true, null), ffield("age", "number", false, null));
        Map<String, Object> d = o("terminologyConcepts", List.of(
                        o("id", "term-1", "domain", "diagnosis", "primaryCode", "A00", "primarySystem", "ICD-10", "displayEn", "Cholera", "displayFr", "Cholera", "minsanteCategory", "Infectious", "status", "active",
                                "mappings", List.of(o("system", "SNOMED-CT", "code", "63650001", "display", "Cholera", "equivalence", "exact"))),
                        o("id", "term-2", "domain", "diagnosis", "primaryCode", "A00", "primarySystem", "ICD-10", "displayEn", "Dup", "displayFr", "Dup", "minsanteCategory", "Infectious", "status", "active", "mappings", List.of()),
                        o("id", "term-3", "domain", "laboratory", "primaryCode", "718-7", "primarySystem", "LOINC", "displayEn", "Hb", "displayFr", "Hb", "minsanteCategory", "Lab", "status", "deprecated", "mappings", List.of()),
                        o("id", "term-4", "domain", "laboratory", "primaryCode", "X", "primarySystem", "FOO", "displayEn", "x", "displayFr", "x", "minsanteCategory", "Lab", "status", "active", "mappings", List.of())),
                "formTemplates", List.of(
                        form("form-1", "FRM-A", 1, "published", fs), form("form-1", "FRM-A", 2, "published", fs), form("form-1", "FRM-A", 3, "archived", fs),
                        form("form-2", "FRM-A", 1, "published", fs),                                                              // same code, other id
                        form("form-3", "FRM-B", 1, "published", fs), form("form-3", "FRM-B", 1, "published", fs),                  // version twice
                        form("form-4", "FRM-C", 1, "published", List.of(ffield("pick", "select", true, List.of())))),              // select without options
                "workflowRules", List.of(
                        o("id", "rule-1", "ruleCode", "R-1", "nameEn", "Rule", "nameFr", "Regle", "moduleNumber", 3, "triggerEvent", "x", "conditionExpression", "a > b", "actionType", "alert", "actionTarget", "ops",
                                "isEnabled", true, "lastTriggeredAt", "2026-01-01T00:00:00.000Z", "triggerCount", 12),
                        o("id", "rule-2", "ruleCode", "R-1", "nameEn", "Dup", "nameFr", "Dup", "moduleNumber", 3, "triggerEvent", "x", "conditionExpression", "a", "actionType", "alert", "actionTarget", "ops", "isEnabled", true, "triggerCount", 0),
                        o("id", "rule-3", "ruleCode", "R-3", "nameEn", "NoFlag", "nameFr", "NoFlag", "moduleNumber", 3, "triggerEvent", "x", "conditionExpression", "a", "actionType", "alert", "actionTarget", "ops", "triggerCount", 0)),
                "changeRequests", List.of(
                        o("id", "cr-1", "crNumber", "CR-" + Y + "-WAVE-012", "title", "Deployed in legacy", "waveOrPhase", "Wave 1", "modulesAffected", List.of(1, 2), "additiveOnlyVerified", true, "backupSnapshotId", "snap", "featureFlagKey", "ff",
                                "pilotTenantId", "ten_x", "rollbackPlan", "Revert", "status", "approved_deployed", "requestedBy", "Alice", "approvedBy", "Alice", "deployedAt", "2026-01-01T00:00:00.000Z"),
                        o("id", "cr-2", "crNumber", "CR-" + Y + "-WAVE-013", "title", "Pending", "waveOrPhase", "Wave 1", "modulesAffected", List.of(3), "additiveOnlyVerified", false, "rollbackPlan", "Revert", "status", "pending_approval", "requestedBy", "Bob"),
                        o("id", "cr-3", "crNumber", "CR-" + Y + "-WAVE-012", "title", "Dup number", "waveOrPhase", "Wave 1", "modulesAffected", List.of(), "additiveOnlyVerified", false, "rollbackPlan", "Revert", "status", "draft", "requestedBy", "Bob"),
                        o("id", "cr-4", "crNumber", "CR-" + Y + "-WAVE-014", "title", "No plan", "waveOrPhase", "Wave 1", "modulesAffected", List.of(), "additiveOnlyVerified", false, "rollbackPlan", "", "status", "draft", "requestedBy", "Bob")));
        var ex = export(d, GovernanceMigrationService.LegacyExport.class);

        var dry = govMig.run(c, ex, true);
        assertThat(count(t, "select count(*) from governance.form_template")).isZero();
        var real = govMig.run(c, ex, false);
        assertThat(counts(real)).isEqualTo(counts(dry)).containsExactly("terminologyConcepts:4/2/0/2", "formTemplates:7/3/0/4", "workflowRules:3/1/0/2", "changeRequests:4/2/0/2");
        assertThat(real.warnings()).isEqualTo(dry.warnings()).hasSize(1).first().asString().contains("cr-1", "approved_deployed", "draft");
        assertReconciled(dry);
        assertReconciled(real);
        assertRejected(real, "term-2", "already exists in the system");
        assertRejected(real, "term-4", "term-4");
        assertRejected(real, "form-2", "form with this code already exists");
        assertRejected(real, "form-3", "appears twice");
        assertRejected(real, "form-4", "select field needs options");
        assertRejected(real, "rule-2", "code already exists");
        assertRejected(real, "rule-3", "isEnabled is required");
        assertRejected(real, "cr-3", "number already used");
        assertRejected(real, "cr-4", "rollback plan is required");
        // ALL versions of a form are kept under their legacy numbers; the head is the highest and takes ITS status
        assertThat(count(t, "select count(*) from governance.form_template_version where form_id = 'form-1'")).isEqualTo(3);
        assertThat(count(t, "select count(*) from governance.form_template where id = 'form-1' and current_version = 3 and status = 'archived'")).isEqualTo(1);
        assertThat(count(t, "select count(*) from governance.form_template where id in ('form-2', 'form-3', 'form-4')")).isZero();
        // change requests never carry an invented approval or deployment
        assertThat(count(t, "select count(*) from governance.change_request where id = 'cr-1' and status = 'draft' and approved_by_actor is null and deployed_at is null and requested_by_actor = 'legacy:Alice'")).isEqualTo(1);
        assertThat(count(t, "select count(*) from governance.change_request where id = 'cr-2' and status = 'pending_approval'")).isEqualTo(1);
        // the numbering counter continues after the highest imported number
        var next = gov.requestChange(c, new GovernanceService.ChangeInput("New", "Wave 2", List.of(1), false, null, null, null, "Revert", false), "k-cr");
        assertThat(next.crNumber()).isEqualTo("CR-" + Y + "-WAVE-014");
        // a deprecated concept stays deprecated; mappings survive
        assertThat(count(t, "select count(*) from governance.terminology_concept where id = 'term-3' and status = 'deprecated'")).isEqualTo(1);
        assertThat(count(t, "select count(*) from governance.terminology_concept where id = 'term-1' and jsonb_array_length(mappings) = 1")).isEqualTo(1);

        var again = govMig.run(c, ex, false);
        assertThat(counts(again)).containsExactly("terminologyConcepts:4/0/2/2", "formTemplates:7/0/3/4", "workflowRules:3/0/1/2", "changeRequests:4/0/2/2");
        assertReconciled(again);
        assertThat(auditRows(t, "governance")).isEqualTo(3);
        assertThatThrownBy(() -> govMig.run(ctx(t, "clinician"), ex, true)).isInstanceOf(GovernanceException.class);
        assertThat(count("ten_m9", "select count(*) from governance.terminology_concept")).isZero();
        assertThat(ent(govMig.run(admin("ten_m9"), ex, false), "formTemplates").imported()).isEqualTo(3);
        assertThat(count(t, "select count(*) from governance.form_template_version")).isEqualTo(3);   // the other tenant's copy did not touch this one
    }

    // ================================================== patient_engagement ==================================================
    private static Map<String, Object> tpl(String id, String code, List<String> channels, String bodyFr) {
        return o("id", id, "templateCode", code, "category", "Appointments", "nameEn", "Reminder", "nameFr", "Rappel", "channels", channels, "subjectEn", "S", "subjectFr", "S", "bodyEn", "Hello {{patientName}}", "bodyFr", bodyFr,
                "variables", List.of("patientName"), "isVerifiedBilingual", true, "isActive", true);
    }

    private static Map<String, Object> sms(String id, String pid, String type, String status) {
        return o("id", id, "patientId", pid, "phone", "+237600000055", "message", "Rappel " + id, "type", type, "status", status, "timestamp", Y + "-02-01T08:00:00.000Z");
    }

    @Test
    void engagementImportNeverMarksAnImportedMessageAsDelivered() {
        String t = "ten_m10";
        String pid = patient(t, "fac_e", "Eng Patient"), other = patient(t, "fac_other", "Elsewhere");
        var c = admin(t);
        Map<String, Object> d = o("notificationTemplates", List.of(
                        tpl("tpl-1", "APPT_X", List.of("sms", "whatsapp"), "Bonjour {{patientName}}"),
                        tpl("tpl-2", "APPT_X", List.of("sms"), "Bonjour"),
                        tpl("tpl-3", "APPT_Y", List.of("pigeon"), "Bonjour"),
                        tpl("tpl-4", "APPT_Z", List.of("sms"), "")),
                "smsLogs", List.of(
                        sms("sms-1", pid, "appointment_reminder", "delivered"), sms("sms-2", pid, "lab_ready", "sent"), sms("sms-3", pid, "medication_alert", "failed"),
                        sms("sms-4", other, "lab_ready", "delivered"), sms("sms-5", pid, "spam", "sent"), sms("sms-6", pid, "lab_ready", "bogus")));
        var ex = export(d, EngagementMigrationService.LegacyExport.class);
        var dry = engMig.run(c, "fac_e", ex, true);
        assertThat(count(t, "select count(*) from patient_engagement.sms_log")).isZero();
        var real = engMig.run(c, "fac_e", ex, false);
        assertThat(counts(real)).isEqualTo(counts(dry)).containsExactly("notificationTemplates:4/1/0/3", "smsLogs:6/3/0/3");
        assertReconciled(dry);
        assertReconciled(real);
        assertRejected(real, "tpl-2", "code already exists");
        assertRejected(real, "tpl-3", "tpl-3");
        assertRejected(real, "tpl-4", "French body is required");
        assertRejected(real, "sms-4", "another facility");
        assertRejected(real, "sms-5", "sms-5");
        assertRejected(real, "sms-6", "invalid status");
        // the legacy engine logged "delivered" without sending anything: nothing imported is delivered or sent; only a legacy failure stays failed
        assertThat(count(t, "select count(*) from patient_engagement.sms_log where status in ('delivered', 'sent')")).isZero();
        assertThat(count(t, "select count(*) from patient_engagement.sms_log where id in ('sms-1', 'sms-2') and status = 'queued' and created_by_actor = 'legacy-import' and channel = 'sms' and template_code is null and facility_id = 'fac_e'")).isEqualTo(2);
        assertThat(count(t, "select count(*) from patient_engagement.sms_log where id = 'sms-3' and status = 'failed'")).isEqualTo(1);
        var again = engMig.run(c, "fac_e", ex, false);
        assertThat(counts(again)).containsExactly("notificationTemplates:4/0/1/3", "smsLogs:6/0/3/3");
        assertReconciled(again);
        assertThat(auditRows(t, "patient_engagement")).isEqualTo(3);
        assertThatThrownBy(() -> engMig.run(ctx(t, "clinician"), "fac_e", ex, true)).isInstanceOf(com.opeshealth.patient_engagement.application.EngagementException.class);
        assertThat(count("ten_m11", "select count(*) from patient_engagement.notification_template")).isZero();
        assertThat(ent(engMig.run(admin("ten_m11"), "fac_e", ex, false), "smsLogs").imported()).isZero();
    }

    // ================================================== HTTP ==================================================
    private static ResultActions send(String path, String body) throws Exception {
        return mvc.perform(post("/api/v1/" + path).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void migrationEndpointsAreAdminOnlyFlagGatedAndReturnTheReconciliationReport() throws Exception {
        String withFacility = "{\"facilityId\":\"fac_h\",\"dryRun\":true,\"data\":{}}";
        String noFacility = "{\"dryRun\":true,\"data\":{}}";
        String[] facilityPaths = {"revenue-cycle/migrations/cash", "hospital-operations/migrations", "workforce/migrations", "patient-engagement/migrations"};
        TenantContextHolder.set(admin("ten_m12"));                          // flag OFF for this tenant => 404
        for (String p : facilityPaths) send(p, withFacility).andExpect(status().isNotFound());
        send("governance/migrations", noFacility).andExpect(status().isNotFound());
        TenantContextHolder.set(ctx("ten_m1", "clinician"));                // flag ON, wrong role => 403
        for (String p : facilityPaths) send(p, withFacility).andExpect(status().isForbidden());
        send("governance/migrations", noFacility).andExpect(status().isForbidden());
        TenantContextHolder.set(admin("ten_m1"));
        for (String p : facilityPaths) send(p, withFacility).andExpect(status().isOk()).andExpect(jsonPath("$.dryRun").value(true)).andExpect(jsonPath("$.reconciled").value(true));
        send("governance/migrations", noFacility).andExpect(status().isOk()).andExpect(jsonPath("$.module").value("governance")).andExpect(jsonPath("$.entities.length()").value(4));
        send("workforce/migrations", noFacility).andExpect(status().isBadRequest());     // facilityId is required where records are facility-scoped
        send("revenue-cycle/migrations/cash", noFacility).andExpect(status().isBadRequest());
    }

    // ================================================== offline sync ==================================================
    private static Change ch(String op, String entity, String id, String action, String payload) { return new Change(op, entity, id, "fac_s", 0, action, payload); }

    private static Status st(TenantContext c, Change ch) { return sync.push(c, List.of(ch)).get(0).status(); }

    private static String registerForm(String tenant, String code) {
        var fields = List.of(new Field("i-name", "name", "name en", "name fr", FieldType.TEXT, true, null, null, null, null), new Field("i-age", "age", "age en", "age fr", FieldType.NUMBER, false, null, null, null, null));
        return forms.create(admin(tenant), new FormService.FormInput(code, "sec-1", 7, "Title", "Titre", fields, null), "form-" + code).template().id();
    }

    @Test
    void formSubmissionsSyncCreateOnlySealedAndNeverDeleted() {
        String t = "ten_m13";
        var c = ctx(t, "clinician");
        String pid = patient(t, "fac_s", "Sync Patient");
        String formId = registerForm(t, "SYNC-FRM");
        String json = "{\"formId\":\"" + formId + "\",\"patientId\":\"" + pid + "\",\"values\":{\"name\":\"Ada\",\"age\":30},\"verificationHash\":\"forged\",\"id\":\"forged\",\"submittedAt\":\"1999-01-01T00:00:00Z\"}";
        assertThat(st(c, ch("op-f1", "form_submission", "dev-sub-1", "UPSERT", json))).isEqualTo(Status.APPLIED);
        assertThat(st(c, ch("op-f1", "form_submission", "dev-sub-1", "UPSERT", json))).isEqualTo(Status.DUPLICATE);
        sync.push(c, List.of(ch("op-f2", "form_submission", "dev-sub-1", "UPSERT", json)));                         // same record, new opId: still one submission
        assertThat(count(t, "select count(*) from governance.form_submission")).isEqualTo(1);
        // sealed on the server: the seal is the server hash, not the client's; the client cannot pick the id or the time; the submitter is the authenticated actor
        assertThat(count(t, "select count(*) from governance.form_submission where verification_hash like 'SHA256-%' and verification_hash <> 'forged' and id <> 'forged' and submitted_at > '2000-01-01' and submitted_by_actor = 'dev-clinician' and locked_version = 1")).isEqualTo(1);
        // refusals never abort the batch: an unknown field, an unknown patient, an unknown form, junk, a delete, a missing form id
        List<Result> rs = sync.push(c, List.of(
                ch("op-f3", "form_submission", "dev-sub-2", "UPSERT", json.replace("\"age\":30", "\"shoeSize\":44")),
                ch("op-f4", "form_submission", "dev-sub-3", "UPSERT", json.replace(pid, "ghost")),
                ch("op-f5", "form_submission", "dev-sub-4", "UPSERT", json.replace(formId, "no-such-form")),
                ch("op-f6", "form_submission", "dev-sub-5", "UPSERT", "{not json"),
                ch("op-f7", "form_submission", "dev-sub-6", "DELETE", "{}"),
                ch("op-f8", "form_submission", "dev-sub-7", "UPSERT", "{\"patientId\":\"" + pid + "\",\"values\":{}}"),
                ch("op-f9", "form_submission", "dev-sub-8", "UPSERT", json.replace("Ada", "Bob"))));
        assertThat(rs.stream().map(Result::status).toList()).containsExactly(Status.REJECTED, Status.REJECTED, Status.REJECTED, Status.REJECTED, Status.REJECTED, Status.REJECTED, Status.APPLIED);
        assertThat(rs.get(0).detail()).contains("unknown field");
        assertThat(rs.get(4).detail()).contains("cannot be deleted");
        assertThat(count(t, "select count(*) from governance.form_submission")).isEqualTo(2);
        assertThat(st(c, ch("op-f10", "form_submission", "dev-sub-1", "DELETE", "{}"))).isIn(Status.REJECTED, Status.CONFLICT);      // an existing submission cannot be deleted either
        assertThat(count(t, "select count(*) from governance.form_submission")).isEqualTo(2);
        // the submission table has no UPDATE/DELETE path for the app role
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("delete from governance.form_submission"))).isInstanceOf(org.springframework.dao.DataAccessException.class);
        // roles and tenant isolation
        assertThat(st(ctx(t, "saas_admin"), ch("op-f11", "form_submission", "dev-sub-9", "UPSERT", json))).isEqualTo(Status.REJECTED);
        assertThat(st(ctx("ten_m14", "clinician"), ch("op-f12", "form_submission", "dev-sub-10", "UPSERT", json))).isEqualTo(Status.REJECTED);
        assertThat(count("ten_m14", "select count(*) from governance.form_submission")).isZero();
    }

    @Test
    void chatMessagesSyncAppendOnlyWithServerOwnedSenderAndTime() {
        String t = "ten_m15";
        var c = ctx(t, "clinician");
        String msg = "{\"channelId\":\"ward-a\",\"text\":\"Bed 3 needs review\",\"senderName\":\"Nurse N\",\"senderId\":\"forged\",\"facilityId\":\"fac_forged\",\"timestamp\":\"1999-01-01T00:00:00Z\",\"id\":\"forged\"}";
        assertThat(st(c, ch("op-c1", "chat_message", "dev-msg-1", "UPSERT", msg))).isEqualTo(Status.APPLIED);
        assertThat(st(c, ch("op-c1", "chat_message", "dev-msg-1", "UPSERT", msg))).isEqualTo(Status.DUPLICATE);
        sync.push(c, List.of(ch("op-c2", "chat_message", "dev-msg-1", "UPSERT", msg)));                              // retry under a new opId: still one message
        assertThat(count(t, "select count(*) from patient_engagement.chat_message")).isEqualTo(1);
        assertThat(count(t, "select count(*) from patient_engagement.chat_message where sender_actor = 'dev-clinician' and facility_id = 'fac_s' and id <> 'forged' and sent_at > '2000-01-01' and channel_id = 'ward-a'")).isEqualTo(1);
        // an edit under the same record id is refused (append-only); a new record id appends; delete, blank text and non-staff roles are refused
        assertThat(st(c, ch("op-c3", "chat_message", "dev-msg-1", "UPSERT", msg.replace("Bed 3", "Edited")))).isIn(Status.REJECTED, Status.CONFLICT);
        assertThat(count(t, "select count(*) from patient_engagement.chat_message where body like 'Edited%'")).isZero();
        List<Result> rs = sync.push(c, List.of(
                ch("op-c4", "chat_message", "dev-msg-2", "UPSERT", msg.replace("Bed 3", "Second")),
                ch("op-c5", "chat_message", "dev-msg-3", "DELETE", "{}"),
                ch("op-c6", "chat_message", "dev-msg-4", "UPSERT", msg.replace("Bed 3 needs review", " ")),
                ch("op-c7", "chat_message", "dev-msg-5", "UPSERT", "{oops")));
        assertThat(rs.stream().map(Result::status).toList()).containsExactly(Status.APPLIED, Status.REJECTED, Status.REJECTED, Status.REJECTED);
        assertThat(rs.get(1).detail()).contains("append-only");
        assertThat(st(ctx(t, "patient"), ch("op-c8", "chat_message", "dev-msg-6", "UPSERT", msg))).isEqualTo(Status.REJECTED);
        assertThat(count(t, "select count(*) from patient_engagement.chat_message")).isEqualTo(2);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("delete from patient_engagement.chat_message"))).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(count("ten_m16", "select count(*) from patient_engagement.chat_message")).isZero();
    }

    @Test
    void programmeEnrolmentsSyncCreateOnlyAndDeleteIsRefused() {
        String t = "ten_m17";
        var c = ctx(t, "clinician");
        String pid = patient(t, "fac_s", "Prog Patient");
        String preg = "{\"patientId\":\"" + pid + "\",\"expectedDeliveryDate\":\"2030-01-01\",\"gravidity\":2,\"parity\":1,\"status\":\"active\",\"riskFactors\":[\"anaemia\"],\"id\":\"forged\",\"enrolledAt\":\"1999-01-01T00:00:00Z\"}";
        assertThat(st(c, ch("op-p1", "pregnancy_record", "dev-preg-1", "UPSERT", preg))).isEqualTo(Status.APPLIED);
        assertThat(st(c, ch("op-p1", "pregnancy_record", "dev-preg-1", "UPSERT", preg))).isEqualTo(Status.DUPLICATE);
        sync.push(c, List.of(ch("op-p2", "pregnancy_record", "dev-preg-1", "UPSERT", preg)));
        assertThat(count(t, "select count(*) from specialties.pregnancy_record")).isEqualTo(1);
        assertThat(count(t, "select count(*) from specialties.pregnancy_record where id <> 'forged' and enrolled_at > '2000-01-01' and enrolled_by_actor = 'dev-clinician'")).isEqualTo(1);
        List<Result> rs = sync.push(c, List.of(
                ch("op-p3", "pregnancy_record", "dev-preg-2", "UPSERT", preg.replace("2030-01-01", "next week")),
                ch("op-p4", "pregnancy_record", "dev-preg-3", "UPSERT", preg.replace("\"active\"", "\"pending\"")),
                ch("op-p5", "pregnancy_record", "dev-preg-4", "UPSERT", preg.replace("\"gravidity\":2", "\"gravidity\":-2")),
                ch("op-p6", "pregnancy_record", "dev-preg-5", "UPSERT", preg.replace(pid, "ghost")),
                ch("op-p7", "pregnancy_record", "dev-preg-6", "DELETE", "{}")));
        assertThat(rs.stream().map(Result::status).toList()).containsOnly(Status.REJECTED);
        assertThat(rs.get(4).detail()).contains("cannot be deleted");
        assertThat(st(c, ch("op-p8", "pregnancy_record", "dev-preg-1", "DELETE", "{}"))).isIn(Status.REJECTED, Status.CONFLICT);
        assertThat(count(t, "select count(*) from specialties.pregnancy_record")).isEqualTo(1);
        String hiv = "{\"patientId\":\"" + pid + "\",\"enrollmentDate\":\"2026-01-01\",\"artStartDate\":\"2026-02-01\",\"regimen\":\"TDF/3TC/DTG\",\"latestViralLoad\":40,\"latestCd4\":500,\"status\":\"active\"}";
        // W4 (D1108): HIV enrolment is online-only, so sync refuses it outright (even a valid create) and nothing is written
        assertThat(sync.push(c, List.of(ch("op-h1", "hiv_program_record", "dev-hiv-1", "UPSERT", hiv))).get(0).detail()).contains("online-only");
        assertThat(st(c, ch("op-h2", "hiv_program_record", "dev-hiv-2", "UPSERT", hiv.replace("TDF/3TC/DTG", " ")))).isEqualTo(Status.REJECTED);
        assertThat(st(c, ch("op-h3", "hiv_program_record", "dev-hiv-3", "UPSERT", hiv.replace("\"latestCd4\":500", "\"latestCd4\":-1")))).isEqualTo(Status.REJECTED);
        assertThat(st(c, ch("op-h4", "hiv_program_record", "dev-hiv-4", "DELETE", "{}"))).isEqualTo(Status.REJECTED);
        assertThat(count(t, "select count(*) from specialties.hiv_program_record")).isZero();
        // only clinicians enrol; another tenant cannot enrol this tenant's patient; there is no delete path for the app role
        assertThat(st(ctx(t, "admin"), ch("op-h5", "hiv_program_record", "dev-hiv-5", "UPSERT", hiv))).isEqualTo(Status.REJECTED);
        assertThat(st(ctx("ten_m18", "clinician"), ch("op-h6", "hiv_program_record", "dev-hiv-6", "UPSERT", hiv))).isEqualTo(Status.REJECTED);
        assertThat(count("ten_m18", "select count(*) from specialties.hiv_program_record")).isZero();
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("delete from specialties.hiv_program_record"))).isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    // ---- D210: module flag OFF => the #73 sync handlers reject and write nothing (intentional behaviour change) ----------
    @Test
    void syncWithModuleFlagOffIsRejectedForSubmissionsChatAndProgrammes() {
        String t = "ten_m30";
        var c = ctx(t, "clinician");
        List<Result> rs = sync.push(c, List.of(
                ch("op-off1", "form_submission", "dev-off-1", "UPSERT", "{\"formId\":\"any\",\"patientId\":\"any\",\"values\":{}}"),
                ch("op-off2", "chat_message", "dev-off-2", "UPSERT", "{\"channelId\":\"general\",\"text\":\"x\",\"senderName\":\"N\"}"),
                ch("op-off3", "pregnancy_record", "dev-off-3", "UPSERT", "{\"patientId\":\"any\",\"expectedDeliveryDate\":\"2030-01-01\",\"gravidity\":1,\"parity\":0,\"status\":\"active\"}"),
                ch("op-off4", "hiv_program_record", "dev-off-4", "UPSERT", "{}"),
                ch("op-off5", "chat_message", "dev-off-5", "DELETE", "{}")));
        assertThat(rs).allSatisfy(r -> assertThat(r.status()).isEqualTo(Status.REJECTED));
        // hiv_program_record is refused as online-only (D1108) before the module flag is even consulted; every other entity is refused by the flag
        assertThat(rs.stream().filter(r -> !r.opId().equals("op-off4"))).allSatisfy(r -> assertThat(r.detail()).contains("not enabled"));
        assertThat(rs.stream().filter(r -> r.opId().equals("op-off4")).findFirst().orElseThrow().detail()).contains("online-only");
        assertThat(tx.execute(c, () -> app.queryForObject("select count(*) from platform.sync_records", Integer.class))).isZero();
        assertThat(tx.execute(c, () -> app.queryForObject("select count(*) from patient_engagement.chat_message", Integer.class))).isZero();
    }
}
