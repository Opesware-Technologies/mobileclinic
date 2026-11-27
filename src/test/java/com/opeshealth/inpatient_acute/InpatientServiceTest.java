package com.opeshealth.inpatient_acute;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.inpatient_acute.application.InpatientException;
import com.opeshealth.inpatient_acute.application.InpatientException.Kind;
import com.opeshealth.inpatient_acute.application.InpatientService;
import com.opeshealth.inpatient_acute.application.InpatientService.AdmitInput;
import com.opeshealth.inpatient_acute.application.InpatientService.NoteInput;
import com.opeshealth.inpatient_acute.domain.Inpatient.*;
import com.opeshealth.inpatient_acute.infrastructure.JdbcInpatientRepository;
import com.opeshealth.inpatient_acute.infrastructure.OutboxInpatientEvents;
import com.opeshealth.inpatient_acute.infrastructure.PatientAccessPatientDirectory;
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

/** Ward/bed/admission workflow on real PostgreSQL as the NOBYPASSRLS app role (RLS read + write). */
class InpatientServiceTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static InpatientService svc;
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(InpatientServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE ip_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_i' || g, 'I' || g FROM generate_series(1, 12) g");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("ip_login", "postgres"), "ip_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        svc = new InpatientService(tx, new JdbcInpatientRepository(app), new PatientAccessPatientDirectory(patients), new OutboxInpatientEvents(app), new JdbcIdempotencyKeys(app), CLOCK);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false); }

    private static Patient patient(String tenant, String facility) {
        return patients.register(ctx(tenant, "admin", facility), facility, new Patient(null, null, null, null, "Ward Patient", 50, Patient.Gender.MALE, "+237600000060", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    private record Setup(Ward ward, Bed bed, Patient patient) {}

    private static Setup setup(String tenant) {
        var admin = ctx(tenant, "admin", "f1");
        Ward w = svc.createWard(admin, "f1", "General", WardCategory.GENERAL, 4);
        Bed b = svc.addBed(admin, w.id(), "BED-01");
        return new Setup(w, b, patient(tenant, "f1"));
    }

    private static int count(TenantContext c, String sql, Object... a) { return tx.execute(c, () -> app.queryForObject(sql, Integer.class, a)); }

    @Test
    void admitOccupiesTheBedAndDischargeMovesItToCleaningThenAvailable() {
        var s = setup("ten_i1");
        var c = ctx("ten_i1", "clinician", "f1");
        var a = svc.admit(c, new AdmitInput(s.patient().id(), s.bed().id(), s.ward().id(), "Malaria", null), "k1");
        assertThat(a.status()).isEqualTo(AdmissionStatus.ADMITTED);
        assertThat(a.admittedBy()).isEqualTo("u-clinician");
        assertThat(svc.beds(c, s.ward().id(), BedStatus.OCCUPIED, null, 10).items()).singleElement().satisfies(b -> assertThat(b.currentAdmissionId()).isEqualTo(a.id()));
        var d = svc.discharge(c, a.id(), "Recovered, review in 1 week");
        assertThat(d.status()).isEqualTo(AdmissionStatus.DISCHARGED);
        assertThat(d.dischargedAt()).isNotNull();
        assertThat(svc.beds(c, null, BedStatus.CLEANING, null, 10).items()).hasSize(1);
        var clean = svc.markBedClean(c, s.bed().id());
        assertThat(clean.status()).isEqualTo(BedStatus.AVAILABLE);
        assertThat(clean.currentAdmissionId()).isNull();
    }

    @Test
    void aBedCannotBeDoubleBookedAndAnOccupiedBedCannotBeMarkedClean() {
        var s = setup("ten_i2");
        var c = ctx("ten_i2", "clinician", "f1");
        svc.admit(c, new AdmitInput(s.patient().id(), s.bed().id(), null, "Dx", null), "k1");
        var p2 = patient("ten_i2", "f1");
        assertThatThrownBy(() -> svc.admit(c, new AdmitInput(p2.id(), s.bed().id(), null, "Dx2", null), "k2")).isInstanceOf(InpatientException.class).extracting(e -> ((InpatientException) e).kind()).isEqualTo(Kind.INVALID);
        assertThatThrownBy(() -> svc.markBedClean(c, s.bed().id())).isInstanceOf(InpatientException.class);
        assertThat(count(c, "select count(*) from inpatient_acute.admission where status = 'admitted'")).isEqualTo(1);
    }

    @Test
    void admissionIsIdempotentAndValidatesWardAndDiagnosis() {
        var s = setup("ten_i3");
        var c = ctx("ten_i3", "clinician", "f1");
        var a = svc.admit(c, new AdmitInput(s.patient().id(), s.bed().id(), s.ward().id(), "Dx", null), "same");
        assertThat(svc.admit(c, new AdmitInput(s.patient().id(), s.bed().id(), s.ward().id(), "Dx", null), "same").id()).isEqualTo(a.id());
        assertThatThrownBy(() -> svc.admit(c, new AdmitInput(s.patient().id(), s.bed().id(), s.ward().id(), "Other", null), "same")).extracting(e -> ((InpatientException) e).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        svc.discharge(c, a.id(), "ok");
        svc.markBedClean(c, s.bed().id());
        assertThatThrownBy(() -> svc.admit(c, new AdmitInput(s.patient().id(), s.bed().id(), "other-ward", "Dx", null), "k9")).extracting(e -> ((InpatientException) e).kind()).isEqualTo(Kind.INVALID);
        assertThatThrownBy(() -> svc.admit(c, new AdmitInput(s.patient().id(), s.bed().id(), null, " ", null), "k10")).extracting(e -> ((InpatientException) e).kind()).isEqualTo(Kind.INVALID);
    }

    @Test
    void dischargeNeedsASummaryAndOnlyAnAdmittedPatient() {
        var s = setup("ten_i4");
        var c = ctx("ten_i4", "clinician", "f1");
        var a = svc.admit(c, new AdmitInput(s.patient().id(), s.bed().id(), null, "Dx", null), "k");
        assertThatThrownBy(() -> svc.discharge(c, a.id(), " ")).extracting(e -> ((InpatientException) e).kind()).isEqualTo(Kind.INVALID);
        svc.discharge(c, a.id(), "done");
        assertThatThrownBy(() -> svc.discharge(c, a.id(), "again")).extracting(e -> ((InpatientException) e).kind()).isEqualTo(Kind.INVALID);
    }

    @Test
    void nursingNotesAreAppendOnlyAndPaged() {
        var s = setup("ten_i5");
        var c = ctx("ten_i5", "clinician", "f1");
        var a = svc.admit(c, new AdmitInput(s.patient().id(), s.bed().id(), null, "Dx", null), "k");
        for (int i = 0; i < 3; i++) svc.addNote(c, new NoteInput(a.id(), "Nurse N", i == 0 ? "{\"heartRate\":88}" : null, "obs " + i, "iv fluids"));
        var p1 = svc.notes(c, a.id(), null, 2);
        assertThat(p1.items()).hasSize(2);
        assertThat(p1.nextCursor()).isNotNull();
        assertThat(svc.notes(c, a.id(), p1.nextCursor(), 2).items()).hasSize(1);
        assertThatThrownBy(() -> svc.addNote(c, new NoteInput(a.id(), null, null, " ", null))).extracting(e -> ((InpatientException) e).kind()).isEqualTo(Kind.INVALID);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("update inpatient_acute.nursing_note set observation = 'x'"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("delete from inpatient_acute.nursing_note"))).isInstanceOf(Exception.class);
    }

    @Test
    void rolesTenantIsolationAndFacilityScope() {
        var s = setup("ten_i6");
        var clin = ctx("ten_i6", "clinician", "f1");
        assertThatThrownBy(() -> svc.createWard(clin, "f1", "X", WardCategory.ICU, 1)).extracting(e -> ((InpatientException) e).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThatThrownBy(() -> svc.admit(ctx("ten_i6", "nurse", "f1"), new AdmitInput(s.patient().id(), s.bed().id(), null, "Dx", null), "k")).extracting(e -> ((InpatientException) e).kind()).isEqualTo(Kind.FORBIDDEN);
        var a = svc.admit(clin, new AdmitInput(s.patient().id(), s.bed().id(), null, "Dx", null), "k");
        var other = ctx("ten_i7", "clinician", "f1");
        assertThat(svc.admissions(other, null, null, null, 10).items()).isEmpty();
        assertThat(svc.beds(other, null, null, null, 10).items()).isEmpty();
        assertThatThrownBy(() -> svc.getAdmission(other, a.id())).extracting(e -> ((InpatientException) e).kind()).isEqualTo(Kind.NOT_FOUND);
        var f2 = ctx("ten_i6", "clinician", "f2");
        assertThat(svc.admissions(f2, null, null, null, 10).items()).isEmpty();
        assertThatThrownBy(() -> svc.getAdmission(f2, a.id())).extracting(e -> ((InpatientException) e).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThatThrownBy(() -> tx.execute(other, () -> app.update("insert into inpatient_acute.ward (tenant_id, id, name, category, capacity) values ('ten_i6','w','n','icu',1)"))).isInstanceOf(Exception.class);
    }

    /** Nurse audit (X1): the triage nurse reads the ward and records the bedside round as itself, but never admits, discharges or cleans a bed. */
    @Test
    void aTriageNurseReadsTheWardAndRecordsTheRoundButCannotAdmitDischargeOrCleanABed() {
        var s = setup("ten_i10");
        var clin = ctx("ten_i10", "clinician", "f1");
        var nurse = ctx("ten_i10", "triage_nurse", "f1");
        assertThatThrownBy(() -> svc.admit(nurse, new AdmitInput(s.patient().id(), s.bed().id(), null, "Dx", null), "kn")).extracting(e -> ((InpatientException) e).kind()).isEqualTo(Kind.FORBIDDEN);
        var a = svc.admit(clin, new AdmitInput(s.patient().id(), s.bed().id(), null, "Dx", null), "k");
        assertThat(svc.wards(nurse, null, 10).items()).extracting(Ward::id).containsExactly(s.ward().id());
        assertThat(svc.beds(nurse, s.ward().id(), null, null, 10).items()).extracting(Bed::id).containsExactly(s.bed().id());
        assertThat(svc.admissions(nurse, null, null, null, 10).items()).extracting(Admission::id).containsExactly(a.id());
        assertThat(svc.getAdmission(nurse, a.id()).id()).isEqualTo(a.id());
        // the author is the signed-in actor, whatever display label the body carries
        var labelled = svc.addNote(nurse, new NoteInput(a.id(), "Someone Else", "{\"heartRate\":88}", "Comfortable", "Fluids"));
        assertThat(labelled.recordedByActor()).isEqualTo("u-triage_nurse");
        assertThat(labelled.nurseName()).isEqualTo("Someone Else");
        var unlabelled = svc.addNote(nurse, new NoteInput(a.id(), " ", null, "Sleeping", null));
        assertThat(unlabelled.recordedByActor()).isEqualTo("u-triage_nurse");
        assertThat(unlabelled.nurseName()).isEqualTo("u-triage_nurse");
        assertThat(svc.notes(nurse, a.id(), null, 10).items()).extracting(NursingNote::recordedByActor).containsOnly("u-triage_nurse").hasSize(2);
        assertThatThrownBy(() -> svc.discharge(nurse, a.id(), "Recovered")).extracting(e -> ((InpatientException) e).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThatThrownBy(() -> svc.createWard(nurse, "f1", "X", WardCategory.ICU, 1)).extracting(e -> ((InpatientException) e).kind()).isEqualTo(Kind.FORBIDDEN);
        svc.discharge(clin, a.id(), "Recovered");
        assertThatThrownBy(() -> svc.markBedClean(nurse, s.bed().id())).extracting(e -> ((InpatientException) e).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(svc.markBedClean(clin, s.bed().id()).status()).isEqualTo(BedStatus.AVAILABLE);
        // the role lists themselves: widened for the nurse only where the audit asked
        assertThat(InpatientService.WARD_READ_ROLES).containsAll(InpatientService.READ_ROLES).contains("triage_nurse");
        // feat/rbac-tightening: nursing notes are clinical content, an admin reads them only via break-glass and never writes them
        assertThat(InpatientService.NOTE_WRITE_ROLES).contains("clinician", "triage_nurse", "ward_nurse").doesNotContain("admin");
        assertThat(InpatientService.NOTE_READ_ROLES).contains("clinician", "triage_nurse", "ward_nurse").doesNotContain("admin");
        assertThat(InpatientService.WORK_ROLES).doesNotContain("triage_nurse");
        assertThat(InpatientService.READ_ROLES).doesNotContain("triage_nurse");
    }
}
