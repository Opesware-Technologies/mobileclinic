package com.opeshealth.diagnostics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.diagnostics.application.DiagnosticsException;
import com.opeshealth.diagnostics.application.DiagnosticsException.Kind;
import com.opeshealth.diagnostics.application.LabService;
import com.opeshealth.diagnostics.application.RadiologyService;
import com.opeshealth.diagnostics.domain.LabOrder;
import com.opeshealth.diagnostics.domain.RadiologyStudy;
import com.opeshealth.diagnostics.infrastructure.JdbcDiagnosticsRepository;
import com.opeshealth.diagnostics.infrastructure.OutboxDiagnosticsEvents;
import com.opeshealth.diagnostics.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.domain.TenantContext;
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

/** Lab and radiology workflows on real PostgreSQL as the NOBYPASSRLS app role (RLS read + write), with the real patient_access API behind the directory port. */
class DiagnosticsServicesTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static LabService labs;
    private static RadiologyService radiology;
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(DiagnosticsServicesTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE dg_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_d' || g, 'D' || g FROM generate_series(1, 12) g");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("dg_login", "postgres"), "dg_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        var repo = new JdbcDiagnosticsRepository(app);
        var dir = new PatientAccessPatientDirectory(patients);
        var events = new OutboxDiagnosticsEvents(app);
        var idem = new JdbcIdempotencyKeys(app);
        labs = new LabService(tx, repo, dir, events, idem, CLOCK, LabService.DEFAULT_ACCESSION_START);
        radiology = new RadiologyService(tx, repo, dir, events, idem, CLOCK, RadiologyService.DEFAULT_STUDY_START);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false); }

    private static Patient patient(TenantContext c, String facility) {
        return patients.register(c, facility, new Patient(null, null, null, null, "Lab Patient", 30, Patient.Gender.FEMALE, "+237600000040", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    private static LabService.OrderInput order(String patientId) {
        return new LabService.OrderInput(patientId, LabOrder.Category.HEMATOLOGY, "Full Blood Count", LabOrder.SpecimenType.BLOOD, null, LabOrder.Urgency.ROUTINE, "fever", null);
    }

    private static List<LabOrder.Result> res(LabOrder.Flag f) { return List.of(new LabOrder.Result("Hb", "9.1", "g/dL", "12-16", f)); }

    private static int count(TenantContext c, String sql, Object... a) { return tx.execute(c, () -> app.queryForObject(sql, Integer.class, a)); }

    @Test
    void accessionNumbersAreSequentialPerFacilityAndYearAndStartAt81() {
        var c = ctx("ten_d1", "clinician", "f1");
        var p = patient(ctx("ten_d1", "admin", "f1"), "f1");
        var a = labs.order(c, order(p.id()), "k1");
        var b = labs.order(c, order(p.id()), "k2");
        int y = java.time.Year.now(java.time.ZoneOffset.UTC).getValue();
        assertThat(a.accessionNumber()).isEqualTo("ACC-" + y + "-081");
        assertThat(b.accessionNumber()).isEqualTo("ACC-" + y + "-082");
        assertThat(a.status()).isEqualTo(LabOrder.Status.PENDING);
        assertThat(a.specimenStatus()).isEqualTo(LabOrder.SpecimenStatus.PENDING_COLLECTION);
    }

    @Test
    void orderIsIdempotentAndRejectsKeyReuseWithDifferentRequest() {
        var c = ctx("ten_d2", "clinician", "f1");
        var p = patient(ctx("ten_d2", "admin", "f1"), "f1");
        var a = labs.order(c, order(p.id()), "same");
        var again = labs.order(c, order(p.id()), "same");
        assertThat(again.id()).isEqualTo(a.id());
        assertThat(count(c, "select count(*) from diagnostics.lab_order")).isEqualTo(1);
        var other = new LabService.OrderInput(p.id(), LabOrder.Category.SEROLOGY, "HIV", LabOrder.SpecimenType.SERUM, null, LabOrder.Urgency.URGENT, "x", null);
        assertThatThrownBy(() -> labs.order(c, other, "same")).isInstanceOf(DiagnosticsException.class).extracting(e -> ((DiagnosticsException) e).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
    }

    @Test
    void specimenWorkflowStampsFirstTimeOnlyAndResultsCompleteTheOrder() {
        var c = ctx("ten_d3", "clinician", "f1");
        var p = patient(ctx("ten_d3", "admin", "f1"), "f1");
        var o = labs.order(c, order(p.id()), "k");
        var col = labs.updateSpecimen(c, o.id(), LabOrder.SpecimenStatus.COLLECTED, "taken at ward");
        assertThat(col.collectedAt()).isNotNull();
        assertThat(col.status()).isEqualTo(LabOrder.Status.IN_PROGRESS);
        assertThat(col.notes()).hasSize(1);
        var again = labs.updateSpecimen(c, o.id(), LabOrder.SpecimenStatus.COLLECTED, null);
        assertThat(again.collectedAt()).isEqualTo(col.collectedAt());
        var done = labs.recordResults(c, o.id(), res(LabOrder.Flag.LOW), "anaemia", "Tech A");
        assertThat(done.status()).isEqualTo(LabOrder.Status.COMPLETED);
        assertThat(done.specimenStatus()).isEqualTo(LabOrder.SpecimenStatus.COMPLETED);
        assertThat(done.results()).hasSize(1);
        assertThat(done.hasCritical()).isFalse();
        assertThat(done.verifiedByActor()).isEqualTo("u-clinician");
        assertThat(done.performedBy()).isEqualTo("Tech A");
    }

    @Test
    void criticalResultRaisesAnEventAndCompletedOrdersAreFinal() {
        var c = ctx("ten_d4", "clinician", "f1");
        var p = patient(ctx("ten_d4", "admin", "f1"), "f1");
        var o = labs.order(c, order(p.id()), "k");
        var done = labs.recordResults(c, o.id(), res(LabOrder.Flag.CRITICAL), null, null);
        assertThat(done.hasCritical()).isTrue();
        assertThat(count(c, "select count(*) from platform.outbox_events where event_type = 'diagnostics.lab_result.critical'")).isEqualTo(1);
        assertThatThrownBy(() -> labs.recordResults(c, o.id(), res(LabOrder.Flag.NORMAL), null, null)).isInstanceOf(DiagnosticsException.class);
        assertThatThrownBy(() -> labs.cancel(c, o.id(), "oops")).isInstanceOf(DiagnosticsException.class);
        assertThatThrownBy(() -> labs.updateSpecimen(c, o.id(), LabOrder.SpecimenStatus.RECEIVED, null)).isInstanceOf(DiagnosticsException.class);
    }

    @Test
    void emptyResultsAreRejectedAndCancelKeepsTheReasonSeparately() {
        var c = ctx("ten_d5", "clinician", "f1");
        var p = patient(ctx("ten_d5", "admin", "f1"), "f1");
        var o = labs.order(c, order(p.id()), "k");
        assertThatThrownBy(() -> labs.recordResults(c, o.id(), List.of(), null, null)).isInstanceOf(DiagnosticsException.class).extracting(e -> ((DiagnosticsException) e).kind()).isEqualTo(Kind.INVALID);
        var x = labs.cancel(c, o.id(), "wrong patient");
        assertThat(x.status()).isEqualTo(LabOrder.Status.CANCELLED);
        assertThat(x.specimenStatus()).isEqualTo(LabOrder.SpecimenStatus.REJECTED);
        assertThat(x.cancelReason()).isEqualTo("wrong patient");
        assertThat(x.interpretation()).isNull();
    }

    @Test
    void rolesAreEnforcedOnTheServer() {
        var admin = ctx("ten_d6", "admin", "f1");
        var p = patient(admin, "f1");
        assertThatThrownBy(() -> labs.order(admin, order(p.id()), "k")).isInstanceOf(DiagnosticsException.class).extracting(e -> ((DiagnosticsException) e).kind()).isEqualTo(Kind.FORBIDDEN);
        var nurse = ctx("ten_d6", "nurse", "f1");
        assertThatThrownBy(() -> labs.list(nurse, null, null, null, null, 10)).isInstanceOf(DiagnosticsException.class).extracting(e -> ((DiagnosticsException) e).kind()).isEqualTo(Kind.FORBIDDEN);
    }

    @Test
    void tenantIsolationOnReadAndWriteAndFacilityScope() throws Exception {
        var c1 = ctx("ten_d7", "clinician", "f1", "f2");
        var p = patient(ctx("ten_d7", "admin", "f1"), "f1");
        var o = labs.order(c1, order(p.id()), "k");
        var other = ctx("ten_d8", "clinician", "f1", "f2");
        assertThat(labs.list(other, null, null, null, null, 50).items()).isEmpty();
        assertThatThrownBy(() -> labs.get(other, o.id())).isInstanceOf(DiagnosticsException.class).extracting(e -> ((DiagnosticsException) e).kind()).isEqualTo(Kind.NOT_FOUND);
        // write isolation: a row for another tenant is rejected by WITH CHECK
        assertThatThrownBy(() -> tx.execute(other, () -> app.update("insert into diagnostics.sequence_counter (tenant_id, facility_id, name, year, next_value) values ('ten_d7','f1','x',2020,1)")))
                .isInstanceOf(Exception.class);
        // facility scope: clinician limited to f2 cannot see or open an f1 order
        var f2only = ctx("ten_d7", "clinician", "f2");
        assertThat(labs.list(f2only, null, null, null, null, 50).items()).isEmpty();
        assertThatThrownBy(() -> labs.get(f2only, o.id())).isInstanceOf(DiagnosticsException.class).extracting(e -> ((DiagnosticsException) e).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
    }

    @Test
    void resultsAndNotesAreAppendOnly() {
        var c = ctx("ten_d9", "clinician", "f1");
        var p = patient(ctx("ten_d9", "admin", "f1"), "f1");
        var o = labs.order(c, order(p.id()), "k");
        labs.updateSpecimen(c, o.id(), LabOrder.SpecimenStatus.COLLECTED, "n1");
        labs.recordResults(c, o.id(), res(LabOrder.Flag.NORMAL), null, null);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("update diagnostics.lab_result set value = '1' where lab_order_id = ?", o.id()))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("delete from diagnostics.lab_order_note where lab_order_id = ?", o.id()))).isInstanceOf(Exception.class);
    }

    @Test
    void listPagesWithCursor() {
        var c = ctx("ten_d10", "clinician", "f1");
        var p = patient(ctx("ten_d10", "admin", "f1"), "f1");
        for (int i = 0; i < 5; i++) labs.order(c, order(p.id()), "k" + i);
        var first = labs.list(c, p.id(), null, null, null, 2);
        assertThat(first.items()).hasSize(2);
        assertThat(first.nextCursor()).isNotNull();
        var second = labs.list(c, p.id(), null, null, first.nextCursor(), 2);
        var third = labs.list(c, p.id(), null, null, second.nextCursor(), 2);
        assertThat(third.items()).hasSize(1);
        assertThat(third.nextCursor()).isNull();
        var ids = new java.util.HashSet<String>();
        for (var pg : List.of(first, second, third)) pg.items().forEach(x -> ids.add(x.id()));
        assertThat(ids).hasSize(5);
    }

    @Test
    void radiologyOrderAndCompletion() {
        var c = ctx("ten_d11", "clinician", "f1");
        var p = patient(ctx("ten_d11", "admin", "f1"), "f1");
        var s = radiology.order(c, p.id(), RadiologyStudy.Type.XRAY, "chest", "r1");
        int y = java.time.Year.now(java.time.ZoneOffset.UTC).getValue();
        assertThat(s.studyNumber()).isEqualTo("RAD-" + y + "-041");
        assertThat(radiology.order(c, p.id(), RadiologyStudy.Type.XRAY, "chest", "r1").id()).isEqualTo(s.id());
        var done = radiology.complete(c, s.id(), "clear", "normal");
        assertThat(done.status()).isEqualTo(RadiologyStudy.Status.COMPLETED);
        assertThat(done.findings()).isEqualTo("clear");
        assertThatThrownBy(() -> radiology.complete(c, s.id(), "again", "x")).isInstanceOf(DiagnosticsException.class);
        assertThat(radiology.list(c, p.id(), RadiologyStudy.Status.COMPLETED, null, 10).items()).hasSize(1);
    }
}
