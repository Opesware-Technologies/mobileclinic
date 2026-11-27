package com.opeshealth.patient_access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientAccessException;
import com.opeshealth.patient_access.application.PatientAccessException.Kind;
import com.opeshealth.patient_access.application.PatientRepository.AgeBracket;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.domain.Patient.Gender;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * Real PostgreSQL, connected as the NOBYPASSRLS application role (never the owner). Covers the typed patient aggregate:
 * BR-004 (clinic numbers), tenant isolation on read AND write, facility ABAC, roles, optimistic locking, search/age
 * brackets (ported from offlineSqlEngine), archive instead of hard delete, outbox events and DB constraints.
 */
class PatientServiceTest {

    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static DataSource ownerDs;
    private static PatientService svc;
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-13T10:00:00Z"), ZoneOffset.UTC);

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        ownerDs = pg.getPostgresDatabase();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(PatientServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) {
            locations.add("classpath:db/migration/" + d.getName());
        }
        Flyway.configure().dataSource(ownerDs).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = ownerDs.getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE pa_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_a','A'),('ten_b','B')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("pa_login", "postgres"), "pa_login", "x");
        app = new JdbcTemplate(ds);
        svc = new PatientService(new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app),
                new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role, String... facilities) {
        return new TenantContext(tenant, Set.of(facilities), "user-1", Set.of(role), false);
    }

    private static Patient draft(String name, int age) {
        return new Patient(null, null, null, null, name, age, Gender.FEMALE, "+237600000000", "Village X", null, "District Y",
                null, null, List.of("penicillin"), List.of("asthma"), Patient.Language.FR, null, 0);
    }

    @Test
    void coordinatesAndOptionalFieldsRoundTrip() {
        TenantContext c = ctx("ten_a", "clinician", "*");
        Patient p = svc.register(c, "fac_geo", new Patient(null, null, null, "INS-1", "Geo Patient", 40, Gender.OTHER, "+237600000002", "Village G", "Littoral",
                "District G", new Patient.Coordinates(4.051234, 9.767891), "+237611111111", List.of("latex", "peanuts"), List.of("hypertension", "diabetes"),
                Patient.Language.PIDGIN, null, 0));
        Patient got = svc.get(c, p.id());
        assertThat(got.coordinates()).isEqualTo(new Patient.Coordinates(4.051234, 9.767891));
        assertThat(got.region()).isEqualTo("Littoral");
        assertThat(got.emergencyContact()).isEqualTo("+237611111111");
        assertThat(got.gender()).isEqualTo(Gender.OTHER);
        assertThat(got.preferredLanguage()).isEqualTo(Patient.Language.PIDGIN);
        assertThat(got.knownAllergies()).containsExactly("latex", "peanuts");            // order preserved
        assertThat(got.chronicConditions()).containsExactly("hypertension", "diabetes");
        assertThat(svc.get(c, svc.register(c, "fac_geo", draft("No Geo", 20)).id()).coordinates()).isNull();
    }

    // ---- BR-004: clinic number ------------------------------------------------------------------------------------

    @Test
    void clinicNumbersFollowLegacyFormatAndNeverRepeatAfterArchive() {
        TenantContext c = ctx("ten_a", "clinician", "*");
        Patient p1 = svc.register(c, "fac_num", draft("N One", 30));
        Patient p2 = svc.register(c, "fac_num", draft("N Two", 31));
        assertThat(p1.clinicNumber()).isEqualTo("MC-2026-085");     // 'MC-2026-0' + 85, same as the TypeScript engine
        assertThat(p2.clinicNumber()).isEqualTo("MC-2026-086");
        svc.archive(c, p2.id(), "duplicate registration");           // legacy: deleting shrinks array.length -> number reused
        Patient p3 = svc.register(c, "fac_num", draft("N Three", 32));
        assertThat(p3.clinicNumber()).isEqualTo("MC-2026-087");
        assertThat(Set.of(p1.clinicNumber(), p2.clinicNumber(), p3.clinicNumber())).hasSize(3);
    }

    @Test
    void clinicNumbersAreUniqueUnderConcurrency() throws Exception {
        TenantContext c = ctx("ten_a", "clinician", "*");
        ExecutorService ex = Executors.newFixedThreadPool(8);
        List<Future<String>> fs = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            int n = i;
            Callable<String> job = () -> svc.register(c, "fac_conc", draft("Conc " + n, 20)).clinicNumber();
            fs.add(ex.submit(job));
        }
        Set<String> numbers = new HashSet<>();
        for (Future<String> f : fs) numbers.add(f.get());
        ex.shutdown();
        assertThat(numbers).hasSize(24);
    }

    @Test
    void countersAreSeparatePerFacility() {
        TenantContext c = ctx("ten_a", "clinician", "*");
        Patient a = svc.register(c, "fac_p1", draft("P1", 20));
        Patient b = svc.register(c, "fac_p2", draft("P2", 20));
        assertThat(a.clinicNumber()).isEqualTo(b.clinicNumber());   // both are the first of their facility
    }

    // ---- tenant isolation: read AND write ---------------------------------------------------------------------------

    @Test
    void otherTenantCannotReadOrListPatient() {
        Patient p = svc.register(ctx("ten_a", "admin", "*"), "fac_iso", draft("Iso Patient", 40));
        TenantContext b = ctx("ten_b", "admin", "*");
        assertThatThrownBy(() -> svc.get(b, p.id())).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.NOT_FOUND));
        assertThat(svc.list(b, "Iso Patient", AgeBracket.ALL, false, null, 50).items()).isEmpty();
    }

    @Test
    void otherTenantCannotWriteOrReparentRows() {
        Patient p = svc.register(ctx("ten_a", "admin", "*"), "fac_w", draft("Write Probe", 41));
        TenantContext b = ctx("ten_b", "admin", "*");
        // update / archive through the service: not found (RLS hides the row)
        assertThatThrownBy(() -> svc.update(b, p.id(), 1, draft("Hacked", 41))).isInstanceOf(PatientAccessException.class);
        assertThatThrownBy(() -> svc.archive(b, p.id(), "x")).isInstanceOf(PatientAccessException.class);
        // raw SQL as the app role bound to tenant B: cannot touch A's row, cannot insert a row labelled A (WITH CHECK)
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(app.getDataSource()), app);
        int updated = tx.execute(b, () -> app.update("update patient_access.patient set full_name='X' where id = ?", p.id()));
        assertThat(updated).isZero();
        assertThatThrownBy(() -> tx.execute(b, () -> app.update(
                "insert into patient_access.patient (tenant_id, id, clinic_number, full_name, age_years, gender, phone, village) "
                        + "values ('ten_a','evil','Z-1','Evil',1,'male','1','v')")))
                .isInstanceOf(Exception.class);
        assertThat(svc.get(ctx("ten_a", "admin", "*"), p.id()).fullName()).isEqualTo("Write Probe");
    }

    @Test
    void noTenantBoundMeansNoRows() {
        svc.register(ctx("ten_a", "admin", "*"), "fac_nt", draft("No Tenant", 33));
        Integer n = app.queryForObject("select count(*) from patient_access.patient", Integer.class);   // no SET LOCAL
        assertThat(n).isZero();
    }

    // ---- facility ABAC + roles -----------------------------------------------------------------------------------

    @Test
    void facilityScopeIsEnforced() {
        TenantContext all = ctx("ten_a", "admin", "*");
        Patient inA = svc.register(all, "fac_A", draft("Scope A", 22));
        Patient inB = svc.register(all, "fac_B", draft("Scope B", 22));
        TenantContext onlyA = ctx("ten_a", "clinician", "fac_A");
        assertThat(svc.get(onlyA, inA.id()).id()).isEqualTo(inA.id());
        assertThatThrownBy(() -> svc.get(onlyA, inB.id())).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FACILITY_FORBIDDEN));
        assertThatThrownBy(() -> svc.register(onlyA, "fac_B", draft("Nope", 22))).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FACILITY_FORBIDDEN));
        var names = svc.list(onlyA, "Scope", AgeBracket.ALL, false, null, 50).items().stream().map(Patient::fullName).toList();
        assertThat(names).contains("Scope A").doesNotContain("Scope B");
    }

    @Test
    void onlyAllowedRolesMayReadOrWrite() {
        TenantContext patientRole = ctx("ten_a", "patient", "*");
        assertThatThrownBy(() -> svc.register(patientRole, "fac_r", draft("R", 20))).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        assertThatThrownBy(() -> svc.list(patientRole, "", AgeBracket.ALL, false, null, 10)).isInstanceOf(PatientAccessException.class);
        TenantContext saas = ctx("ten_a", "saas_admin", "*");   // read-only
        assertThatThrownBy(() -> svc.register(saas, "fac_r", draft("R", 20))).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        assertThat(svc.list(saas, "", AgeBracket.ALL, false, null, 10)).isNotNull();
    }

    // ---- update / archive ------------------------------------------------------------------------------------------

    @Test
    void optimisticLockAndImmutableFields() {
        TenantContext c = ctx("ten_a", "clinician", "*");
        Patient p = svc.register(c, "fac_u", draft("Lock Me", 50));
        Patient changed = svc.update(c, p.id(), 1, draft("Lock Me Updated", 51));
        assertThat(changed.version()).isEqualTo(2);
        assertThat(changed.clinicNumber()).isEqualTo(p.clinicNumber());
        assertThat(changed.facilityId()).isEqualTo("fac_u");
        assertThat(changed.registeredAt()).isEqualTo(p.registeredAt());
        assertThatThrownBy(() -> svc.update(c, p.id(), 1, draft("Stale", 51))).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.VERSION_CONFLICT));
        Patient fresh = svc.get(c, p.id());
        assertThat(fresh.fullName()).isEqualTo("Lock Me Updated");
        assertThat(fresh.knownAllergies()).containsExactly("penicillin");
    }

    @Test
    void archiveKeepsTheRecordInsteadOfHardDelete() {
        TenantContext c = ctx("ten_a", "admin", "*");
        Patient p = svc.register(c, "fac_arch", draft("To Archive", 60));
        assertThatThrownBy(() -> svc.archive(c, p.id(), " ")).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        svc.archive(c, p.id(), "registered twice");
        assertThatThrownBy(() -> svc.get(c, p.id())).isInstanceOf(PatientAccessException.class);
        assertThat(svc.list(c, "To Archive", AgeBracket.ALL, false, null, 10).items()).isEmpty();
        assertThat(svc.list(c, "To Archive", AgeBracket.ALL, true, null, 10).items()).hasSize(1);
        var row = new RlsTenantScopedTransactions(new DataSourceTransactionManager(app.getDataSource()), app).execute(c, () ->
                app.queryForMap("select archived_by, archive_reason from patient_access.patient where id = ?", p.id()));
        assertThat(row.get("archived_by")).isEqualTo("user-1");
        assertThat(row.get("archive_reason")).isEqualTo("registered twice");
    }

    // ---- search + age brackets (parity with offlineSqlEngine searchPatients E:1357 / getPatientsByAgeBracket E:1371) --

    @Test
    void ageBracketBoundariesMatchTheTypeScriptEngine() {
        TenantContext c = ctx("ten_a", "clinician", "*");
        String f = "fac_age";
        svc.register(c, f, draft("Age14 Brk", 14));
        svc.register(c, f, draft("Age15 Brk", 15));
        svc.register(c, f, draft("Age64 Brk", 64));
        svc.register(c, f, draft("Age65 Brk", 65));
        assertThat(names(c, "Brk", AgeBracket.PEDIATRIC)).containsExactly("Age14 Brk");
        assertThat(names(c, "Brk", AgeBracket.ADULT)).containsExactlyInAnyOrder("Age15 Brk", "Age64 Brk");
        assertThat(names(c, "Brk", AgeBracket.GERIATRIC)).containsExactly("Age65 Brk");
        assertThat(names(c, "Brk", AgeBracket.ALL)).hasSize(4);
    }

    @Test
    void searchIsCaseInsensitiveSubstringOverTheLegacyFieldsAndEscapesWildcards() {
        TenantContext c = ctx("ten_a", "clinician", "*");
        Patient p = svc.register(c, "fac_s", new Patient(null, null, null, "INS-77123", "Zoé Search", 30, Gender.FEMALE, "+237611223344",
                "Bonabéri", null, "Deido District", null, null, List.of(), List.of(), null, null, 0));
        for (String q : new String[] {"zoé", "INS-77", "bonabéri", "deido", "611223", p.clinicNumber().toLowerCase(), p.id().substring(0, 8)}) {
            assertThat(names(c, q, AgeBracket.ALL)).as(q).contains("Zoé Search");
        }
        assertThat(names(c, "%", AgeBracket.ALL)).as("'%' must be literal, not a wildcard").isEmpty();
        assertThat(names(c, "_", AgeBracket.ALL)).as("'_' must be literal").isEmpty();
    }

    @Test
    void paginationWalksEveryPatientOnce() {
        TenantContext c = ctx("ten_a", "clinician", "*");
        for (int i = 0; i < 7; i++) svc.register(c, "fac_pg", draft("Pager " + i, 20));
        Set<String> seen = new HashSet<>();
        String cursor = null;
        int pages = 0;
        do {
            var page = svc.list(c, "Pager", AgeBracket.ALL, false, cursor, 3);
            page.items().forEach(p -> assertThat(seen.add(p.id())).isTrue());
            cursor = page.nextCursor();
            pages++;
        } while (cursor != null && pages < 10);
        assertThat(seen).hasSize(7);
        assertThat(pages).isEqualTo(3);
    }

    // ---- events + DB constraints -----------------------------------------------------------------------------------

    @Test
    void everyChangePublishesAnOutboxEventInTheSameTransaction() {
        TenantContext c = ctx("ten_a", "admin", "*");
        Patient p = svc.register(c, "fac_ev", draft("Event Patient", 35));
        svc.update(c, p.id(), 1, draft("Event Patient 2", 35));
        svc.archive(c, p.id(), "test");
        var types = new RlsTenantScopedTransactions(new DataSourceTransactionManager(app.getDataSource()), app).execute(c, () ->
                app.queryForList("select event_type from platform.outbox_events where aggregate_id = ? order by occurred_at, event_type", String.class, p.id()));
        assertThat(types).containsExactlyInAnyOrder("patient_access.patient.registered", "patient_access.patient.updated", "patient_access.patient.archived");
    }

    @Test
    void domainAndDatabaseRejectInvalidData() {
        assertThatThrownBy(() -> draft(" ", 20)).isInstanceOf(Patient.PatientValidationException.class);
        assertThatThrownBy(() -> draft("Old", 151)).isInstanceOf(Patient.PatientValidationException.class);
        assertThatThrownBy(() -> new Patient.Coordinates(91, 0)).isInstanceOf(Patient.PatientValidationException.class);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(app.getDataSource()), app);
        TenantContext c = ctx("ten_a", "admin", "*");
        String base = "insert into patient_access.patient (tenant_id, id, clinic_number, full_name, age_years, gender, phone, village%s) values ('ten_a', ?, ?, 'N', %d, '%s', '1', 'v'%s)";
        assertThatThrownBy(() -> tx.execute(c, () -> app.update(String.format(base, "", 10, "robot", ""), "bad-g", "B-1"))).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update(String.format(base, "", 200, "male", ""), "bad-a", "B-2"))).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update(String.format(base, ", latitude", 10, "male", ", 5.0"), "bad-c", "B-3"))).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> tx.execute(c, () -> {
            app.update(String.format(base, "", 10, "male", ""), "dup-1", "SAME-1");
            return app.update(String.format(base, "", 10, "male", ""), "dup-2", "SAME-1");
        })).isInstanceOf(DataIntegrityViolationException.class);
    }


    // ---- admin-editable clinic numbers ------------------------------------------------------------------------------

    @Test
    void defaultPrefixIsMcAndAdminCanChangeItForNewNumbersOnly() {
        TenantContext admin = ctx("ten_a", "admin", "*");
        Patient before = svc.register(admin, "fac_cfg1", draft("Cfg Before", 30));
        assertThat(before.clinicNumber()).startsWith("MC-");
        var cfg = svc.updateNumbering(admin, "fac_cfg1", "HDB", null);
        assertThat(cfg.prefix()).isEqualTo("HDB");
        Patient after = svc.register(admin, "fac_cfg1", draft("Cfg After", 30));
        assertThat(after.clinicNumber()).startsWith("HDB-2026-0");
        assertThat(svc.get(admin, before.id()).clinicNumber()).isEqualTo(before.clinicNumber());   // existing numbers untouched
        assertThat(svc.register(admin, "fac_cfg_other", draft("Other Fac", 30)).clinicNumber()).startsWith("MC-");   // per facility
    }

    @Test
    void numberingConfigIsAdminOnlyAndValidated() {
        assertThatThrownBy(() -> svc.updateNumbering(ctx("ten_a", "clinician", "*"), "fac_cfg2", "ABC", null))
                .isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        TenantContext admin = ctx("ten_a", "admin", "*");
        for (String bad : new String[] {"", "mc", "M C", "TOOLONGPREFIX1", "M-C", null}) {
            assertThatThrownBy(() -> svc.updateNumbering(admin, "fac_cfg2", bad, null)).as(String.valueOf(bad))
                    .isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        }
        assertThatThrownBy(() -> svc.updateNumbering(ctx("ten_a", "admin", "other_fac"), "fac_cfg2", "ABC", null))
                .isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FACILITY_FORBIDDEN));
    }

    @Test
    void startValueCanOnlyChangeBeforeTheFirstNumberIsIssued() {
        TenantContext admin = ctx("ten_a", "admin", "*");
        svc.updateNumbering(admin, "fac_cfg3", "MC", 500L);                              // allowed: nothing issued yet
        assertThat(svc.register(admin, "fac_cfg3", draft("Start 500", 30)).clinicNumber()).endsWith("-0500");
        assertThatThrownBy(() -> svc.updateNumbering(admin, "fac_cfg3", "MC", 900L))     // refused: counter exists
                .isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        svc.updateNumbering(admin, "fac_cfg3", "ZZ", null);                              // prefix still editable
        assertThat(svc.register(admin, "fac_cfg3", draft("Start 501", 30)).clinicNumber()).endsWith("-0501");
    }

    @Test
    void adminCanEditAPatientClinicNumberWithReasonHistoryAndEvent() {
        TenantContext admin = ctx("ten_a", "admin", "*");
        Patient p = svc.register(admin, "fac_edit", draft("Edit Number", 44));
        Patient changed = svc.changeClinicNumber(admin, p.id(), 1, "MC-2026-0900", "re-issued paper card");
        assertThat(changed.clinicNumber()).isEqualTo("MC-2026-0900");
        assertThat(changed.version()).isEqualTo(2);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(app.getDataSource()), app);
        var hist = tx.execute(admin, () -> app.queryForMap("select old_number, new_number, reason, changed_by from patient_access.clinic_number_history where patient_id = ?", p.id()));
        assertThat(hist).containsEntry("old_number", p.clinicNumber()).containsEntry("new_number", "MC-2026-0900")
                .containsEntry("reason", "re-issued paper card").containsEntry("changed_by", "user-1");
        var events = tx.execute(admin, () -> app.queryForList("select event_type from platform.outbox_events where aggregate_id = ?", String.class, p.id()));
        assertThat(events).contains("patient_access.patient.clinic_number_changed");
        // history is append-only for the application role
        assertThatThrownBy(() -> tx.execute(admin, () -> app.update("update patient_access.clinic_number_history set reason='x' where patient_id = ?", p.id())))
                .isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(admin, () -> app.update("delete from patient_access.clinic_number_history where patient_id = ?", p.id())))
                .isInstanceOf(Exception.class);
    }

    @Test
    void clinicNumberEditRulesAreEnforced() {
        TenantContext admin = ctx("ten_a", "admin", "*");
        Patient p = svc.register(admin, "fac_edit2", draft("Edit Rules", 44));
        Patient q = svc.register(admin, "fac_edit2", draft("Edit Rules 2", 44));
        // clinicians cannot edit
        assertThatThrownBy(() -> svc.changeClinicNumber(ctx("ten_a", "clinician", "*"), p.id(), 1, "MC-2026-0777", "r"))
                .isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        // must start with the current prefix, be well-formed, differ, and have a reason
        for (String bad : new String[] {"XX-2026-0777", "MC-", "MC-20 26", "MC-2026-0777;drop", p.clinicNumber()}) {
            assertThatThrownBy(() -> svc.changeClinicNumber(admin, p.id(), 1, bad, "r")).as(bad)
                    .isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        }
        assertThatThrownBy(() -> svc.changeClinicNumber(admin, p.id(), 1, "MC-2026-0777", " "))
                .isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        // unique per facility
        assertThatThrownBy(() -> svc.changeClinicNumber(admin, p.id(), 1, q.clinicNumber(), "dup"))
                .isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        // optimistic lock
        assertThatThrownBy(() -> svc.changeClinicNumber(admin, p.id(), 99, "MC-2026-0778", "r"))
                .isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.VERSION_CONFLICT));
        // nothing was changed by the failed attempts
        assertThat(svc.get(admin, p.id()).clinicNumber()).isEqualTo(p.clinicNumber());
    }

    @Test
    void otherTenantsCannotSeeOrEditNumberingOrHistory() {
        TenantContext a = ctx("ten_a", "admin", "*");
        TenantContext b = ctx("ten_b", "admin", "*");
        svc.updateNumbering(a, "fac_iso_cfg", "AAA", null);
        Patient p = svc.register(a, "fac_iso_cfg", draft("Iso Cfg", 40));
        svc.changeClinicNumber(a, p.id(), 1, "AAA-2026-0950", "iso");
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(app.getDataSource()), app);
        assertThat(tx.execute(b, () -> app.queryForObject("select count(*) from patient_access.clinic_number_history", Integer.class))).isZero();
        assertThat(tx.execute(b, () -> app.queryForObject("select count(*) from patient_access.numbering_config", Integer.class))).isZero();
        assertThatThrownBy(() -> svc.changeClinicNumber(b, p.id(), 2, "MC-2026-0951", "x")).isInstanceOf(PatientAccessException.class);
        // tenant B's own default is still MC
        assertThat(svc.register(b, "fac_iso_cfg", draft("B Patient", 20)).clinicNumber()).startsWith("MC-");
    }

    private static List<String> names(TenantContext c, String q, AgeBracket b) {
        return svc.list(c, q, b, false, null, 200).items().stream().map(Patient::fullName).toList();
    }

    /** Nurse audit (X5): the triage nurse finds a patient and registers a walk-in at triage, but never edits, archives or renumbers one. */
    @Test
    void aTriageNurseSearchesReadsAndRegistersButCannotEditOrArchive() {
        TenantContext nurse = ctx("ten_a", "triage_nurse", "*");
        Patient p = svc.register(nurse, "fac_nurse", draft("Walk In Nurse", 35));
        assertThat(p.clinicNumber()).isNotBlank();
        assertThat(svc.get(nurse, p.id()).fullName()).isEqualTo("Walk In Nurse");
        assertThat(svc.list(nurse, "Walk In Nurse", AgeBracket.ALL, false, null, 50).items()).extracting(Patient::id).containsExactly(p.id());
        assertThatThrownBy(() -> svc.update(nurse, p.id(), p.version(), draft("Edited", 36))).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        assertThatThrownBy(() -> svc.archive(nurse, p.id(), "duplicate")).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        assertThatThrownBy(() -> svc.ageBracketStats(nurse, false)).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        assertThat(PatientService.WRITE_ROLES).doesNotContain("triage_nurse");
        assertThat(PatientService.READ_ROLES).doesNotContain("triage_nurse");
        // pharmacy audit (X2): the pharmacist and the cashier find and read a patient, but never register, edit or archive one; the lab desk is still refused
        for (String role : java.util.List.of("pharmacist", "cashier")) {
            TenantContext desk = ctx("ten_a", role, "*");
            assertThat(svc.get(desk, p.id()).fullName()).isEqualTo("Walk In Nurse");
            assertThat(svc.list(desk, "Walk In Nurse", AgeBracket.ALL, false, null, 50).items()).extracting(Patient::id).containsExactly(p.id());
            assertThatThrownBy(() -> svc.register(desk, "fac_nurse", draft("Nope", 20))).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
            assertThatThrownBy(() -> svc.update(desk, p.id(), p.version(), draft("Edited", 36))).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
            assertThatThrownBy(() -> svc.archive(desk, p.id(), "duplicate")).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        }
        TenantContext lab = ctx("ten_a", "lab_technician", "*");
        assertThatThrownBy(() -> svc.get(lab, p.id())).isInstanceOfSatisfying(PatientAccessException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
    }
}
