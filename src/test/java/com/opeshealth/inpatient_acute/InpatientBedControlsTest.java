package com.opeshealth.inpatient_acute;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.inpatient_acute.application.InpatientControlsService;
import com.opeshealth.inpatient_acute.application.InpatientException;
import com.opeshealth.inpatient_acute.application.InpatientException.Kind;
import com.opeshealth.inpatient_acute.application.InpatientService;
import com.opeshealth.inpatient_acute.application.InpatientService.AdmitInput;
import com.opeshealth.inpatient_acute.domain.Inpatient.*;
import com.opeshealth.inpatient_acute.infrastructure.JdbcInpatientRepository;
import com.opeshealth.inpatient_acute.infrastructure.JdbcW3InpatientRepository;
import com.opeshealth.inpatient_acute.infrastructure.OutboxInpatientEvents;
import com.opeshealth.inpatient_acute.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.application.W3FeatureNotEnabledException;
import com.opeshealth.platform.application.W3GateService;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.domain.W3Gate;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcW3GateStore;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * W3 inpatient bed controls (D1062-D1068) on real PostgreSQL as the NOBYPASSRLS app role: gate default OFF with the old behaviour unchanged, one active admission per patient (also under
 * concurrency), one patient per bed, capacity, signed census, atomic transfers on the same admission, reservations that expire, structured signed discharge, role limits.
 */
class InpatientBedControlsTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static InpatientService svc;
    private static InpatientControlsService ctl;
    private static W3GateService gates;
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(InpatientBedControlsTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE bc_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_b' || g, 'B' || g FROM generate_series(1, 14) g");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("bc_login", "postgres"), "bc_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        var idem = new JdbcIdempotencyKeys(app);
        gates = new W3GateService(tx, new JdbcW3GateStore(app), idem, CLOCK);
        var repo = new JdbcInpatientRepository(app);
        var dir = new PatientAccessPatientDirectory(patients);
        var events = new OutboxInpatientEvents(app);
        ctl = new InpatientControlsService(tx, repo, new JdbcW3InpatientRepository(app), dir, events, idem, gates, CLOCK);
        svc = new InpatientService(tx, repo, dir, events, idem, CLOCK).withControls(ctl);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false); }
    private static TenantContext as(String tenant, String actor, String role) { return new TenantContext(tenant, Set.of("f1"), actor, Set.of(role), false); }

    private static void gateOn(String tenant) {
        var a = ctx(tenant, "admin", "*");
        gates.set(a, W3Gate.INPATIENT_BED_CONTROLS, true, "SIGN-2", "policy-1", 0, "g-" + tenant);
    }

    private static Patient patient(String tenant) {
        return patients.register(ctx(tenant, "admin", "f1"), "f1", new Patient(null, null, null, null, "Bed Patient", 40, Patient.Gender.MALE, "+237600000070", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    private static Ward ward(String tenant, int capacity, String... labels) {
        var admin = ctx(tenant, "admin", "f1");
        Ward w = svc.createWard(admin, "f1", "Ward " + labels[0], WardCategory.GENERAL, capacity);
        for (String l : labels) svc.addBed(admin, w.id(), l);
        return w;
    }

    private static List<Bed> beds(String tenant, Ward w) { return svc.beds(ctx(tenant, "clinician", "f1"), w.id(), null, null, 50).items(); }

    private static void signCensus(String tenant) { ctl.signCensus(ctx(tenant, "admin", "f1"), "f1", "CENSUS-2026-11", "c-" + tenant + System.nanoTime()); }

    private static AdmitInput admit(Patient p, Bed b) { return new AdmitInput(p.id(), b.id(), null, "Dx", null); }

    @Test
    void withTheGateOffTheOldBehaviourIsUnchangedAndNewRoutesAreRefused() {
        String t = "ten_b1";
        assertThat(gates.list(ctx(t, "admin", "*"))).allMatch(s -> !s.enabled());
        var w = ward(t, 0, "A1");                                   // capacity 0 and no census: still admits, exactly as before
        var c = ctx(t, "clinician", "f1");
        var p = patient(t);
        var a = svc.admit(c, admit(p, beds(t, w).get(0)), "k1");
        assertThat(a.status()).isEqualTo(AdmissionStatus.ADMITTED);
        assertThat(svc.discharge(c, a.id(), "ok").status()).isEqualTo(AdmissionStatus.DISCHARGED);
        assertThatThrownBy(() -> ctl.transfer(c, a.id(), "x", "r", 1, "k")).isInstanceOf(W3FeatureNotEnabledException.class);
        assertThatThrownBy(() -> ctl.census(c, "f1")).isInstanceOf(W3FeatureNotEnabledException.class);
        assertThatThrownBy(() -> ctl.transfer(ctx(t, "cashier", "f1"), a.id(), "x", "r", 1, "k")).extracting(e -> ((InpatientException) e).kind()).isEqualTo(Kind.FORBIDDEN);   // role before gate
    }

    @Test
    void admissionNeedsASignedCurrentCensusAndRecordedCapacity() {
        String t = "ten_b2";
        gateOn(t);
        var w0 = ward(t, 0, "Z1");
        var c = ctx(t, "clinician", "f1");
        var p = patient(t);
        assertThatThrownBy(() -> svc.admit(c, admit(p, beds(t, w0).get(0)), "k0")).extracting(e -> ((InpatientException) e).kind()).isEqualTo(Kind.NOT_CONFIGURED);   // no census yet
        assertThatThrownBy(() -> ctl.signCensus(ctx(t, "admin", "f1"), "f1", "REF", "s0")).hasMessageContaining("no recorded capacity");               // capacity 0 cannot be signed
        var w = ward(t, 2, "B1", "B2");
        assertThatThrownBy(() -> ctl.signCensus(ctx(t, "admin", "f1"), "f1", "REF", "s1")).hasMessageContaining("Ward");                                   // the capacity-0 ward still blocks
        // administrator cannot admit, a nurse cannot admit
        assertThatThrownBy(() -> svc.admit(ctx(t, "admin", "f1"), admit(p, beds(t, w).get(0)), "k1")).extracting(e -> ((InpatientException) e).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThatThrownBy(() -> svc.admit(ctx(t, "triage_nurse", "f1"), admit(p, beds(t, w).get(0)), "k1")).extracting(e -> ((InpatientException) e).kind()).isEqualTo(Kind.FORBIDDEN);
    }

    @Test
    void oneActiveAdmissionPerPatientOnePatientPerBedAndWardCapacity() {
        String t = "ten_b3";
        gateOn(t);
        var w = ward(t, 2, "C1", "C2");
        signCensus(t);
        var c = ctx(t, "clinician", "f1");
        var bs = beds(t, w);
        var p1 = patient(t);
        var p2 = patient(t);
        var p3 = patient(t);
        var a1 = svc.admit(c, admit(p1, bs.get(0)), "k1");
        assertThatThrownBy(() -> svc.admit(c, admit(p1, bs.get(1)), "k2")).hasMessageContaining("already has an active admission");   // second admission of the same patient
        assertThatThrownBy(() -> svc.admit(c, admit(p2, bs.get(0)), "k3")).isInstanceOf(InpatientException.class);                     // bed already taken
        svc.admit(c, admit(p2, bs.get(1)), "k4");
        // a third bed cannot even be added above the capacity
        assertThatThrownBy(() -> svc.addBed(ctx(t, "admin", "f1"), w.id(), "C3")).hasMessageContaining("capacity");
        assertThat(ctl.census(c, "f1").wards()).singleElement().satisfies(x -> { assertThat(x.occupied()).isEqualTo(2); assertThat(x.beds()).isEqualTo(2); });
        // adding a bed in another ward changes the census: it must be signed again
        var w2 = ward(t, 1, "D1");
        assertThatThrownBy(() -> svc.admit(c, admit(p3, beds(t, w2).get(0)), "k5")).hasMessageContaining("sign it again");
        signCensus(t);
        svc.admit(c, admit(p3, beds(t, w2).get(0)), "k6");
        assertThat(a1.status()).isEqualTo(AdmissionStatus.ADMITTED);
        // facility policy: raise the limit to 2 and the same patient may hold two active admissions; past admissions never block readmission
        assertThat(ctl.admissionPolicy(c, "f1")).isEqualTo(1);
        ctl.setAdmissionPolicy(ctx(t, "admin", "f1"), "f1", 2);
        assertThat(ctl.admissionPolicy(c, "f1")).isEqualTo(2);
    }

    @Test
    void concurrentAdmissionsOfOnePatientCreateExactlyOne() throws Exception {
        String t = "ten_b4";
        gateOn(t);
        var w = ward(t, 4, "E1", "E2", "E3", "E4");
        signCensus(t);
        var p = patient(t);
        var bs = beds(t, w);
        var pool = Executors.newFixedThreadPool(4);
        var go = new CountDownLatch(1);
        List<java.util.concurrent.Future<Boolean>> fs = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            int n = i;
            Callable<Boolean> job = () -> { go.await(); try { svc.admit(ctx(t, "clinician", "f1"), admit(p, bs.get(n)), "kc" + n); return true; } catch (InpatientException e) { return false; } };
            fs.add(pool.submit(job));
        }
        go.countDown();
        int ok = 0;
        for (var f : fs) if (f.get()) ok++;
        pool.shutdown();
        assertThat(ok).isEqualTo(1);
        assertThat(tx.execute(ctx(t, "clinician", "f1"), () -> app.queryForObject("select count(*) from inpatient_acute.admission where patient_id = ? and status = 'admitted'", Integer.class, p.id()))).isEqualTo(1);
    }

    @Test
    void aTransferIsAtomicAndKeepsTheSameAdmission() {
        String t = "ten_b5";
        gateOn(t);
        var w = ward(t, 3, "F1", "F2", "F3");
        signCensus(t);
        var c = ctx(t, "clinician", "f1");
        var nurse = ctx(t, "triage_nurse", "f1");
        var bs = beds(t, w);
        var p = patient(t);
        var q = patient(t);
        var a = svc.admit(c, admit(p, bs.get(0)), "k1");
        svc.admit(c, admit(q, bs.get(1)), "k2");
        assertThatThrownBy(() -> ctl.transfer(nurse, a.id(), bs.get(1).id(), "move", a.version(), "t0")).hasMessageContaining("not available");   // occupied target: nothing changes
        assertThat(svc.getAdmission(c, a.id()).bedId()).isEqualTo(bs.get(0).id());
        assertThat(beds(t, w).stream().filter(b -> b.id().equals(bs.get(0).id())).findFirst().orElseThrow().status()).isEqualTo(BedStatus.OCCUPIED);
        assertThatThrownBy(() -> ctl.transfer(nurse, a.id(), bs.get(2).id(), "move", a.version() + 4, "t1")).extracting(e -> ((InpatientException) e).kind()).isEqualTo(Kind.PRECONDITION_FAILED);
        assertThatThrownBy(() -> ctl.transfer(ctx(t, "admin", "f1"), a.id(), bs.get(2).id(), "move", a.version(), "t1")).extracting(e -> ((InpatientException) e).kind()).isEqualTo(Kind.FORBIDDEN);
        var moved = ctl.transfer(nurse, a.id(), bs.get(2).id(), "isolation need", a.version(), "t2");
        assertThat(moved.id()).isEqualTo(a.id());
        assertThat(moved.bedId()).isEqualTo(bs.get(2).id());
        var now = beds(t, w);
        assertThat(now.stream().filter(b -> b.id().equals(bs.get(0).id())).findFirst().orElseThrow().status()).isEqualTo(BedStatus.CLEANING);
        assertThat(now.stream().filter(b -> b.id().equals(bs.get(2).id())).findFirst().orElseThrow().currentAdmissionId()).isEqualTo(a.id());
        assertThat(ctl.transfer(nurse, a.id(), bs.get(2).id(), "isolation need", a.version(), "t2").id()).isEqualTo(a.id());   // idempotent replay
        assertThat(ctl.transfers(c, a.id())).singleElement().satisfies(x -> { assertThat(x.fromBedId()).isEqualTo(bs.get(0).id()); assertThat(x.reason()).isEqualTo("isolation need"); });
        assertThat(tx.execute(c, () -> app.queryForObject("select count(*) from inpatient_acute.admission where patient_id = ?", Integer.class, p.id()))).isEqualTo(1);   // no second admission
    }

    @Test
    void reservationsAlwaysExpireAndOnlyTheirPatientCanTakeTheBed() throws Exception {
        String t = "ten_b6";
        gateOn(t);
        var w = ward(t, 3, "G1", "G2", "G3");
        signCensus(t);
        var c = ctx(t, "clinician", "f1");
        var bs = beds(t, w);
        var p = patient(t);
        var q = patient(t);
        assertThatThrownBy(() -> ctl.reserve(c, bs.get(0).id(), p.id(), null, null, "r0")).hasMessageContaining("expires");
        assertThatThrownBy(() -> ctl.reserve(c, bs.get(0).id(), p.id(), Instant.now().minusSeconds(5), null, "r0")).hasMessageContaining("future");
        var r = ctl.reserve(c, bs.get(0).id(), p.id(), Instant.now().plusSeconds(3600), "awaiting transfer", "r1");
        assertThat(beds(t, w).get(0).status()).isEqualTo(BedStatus.RESERVED);
        assertThatThrownBy(() -> svc.admit(c, admit(q, bs.get(0)), "k1")).hasMessageContaining("reserved for another patient");
        assertThatThrownBy(() -> svc.markBedClean(c, bs.get(0).id())).hasMessageContaining("reserved");
        var a = svc.admit(c, admit(p, bs.get(0)), "k2");                                       // the reserved patient takes it: the reservation is consumed
        assertThat(a.bedId()).isEqualTo(bs.get(0).id());
        assertThat(ctl.reservations(c, false)).anyMatch(x -> x.id().equals(r.id()) && x.status().equals("consumed"));
        // lapsed reservation: expires lazily when the bed is touched, and through the sweep
        var r2 = ctl.reserve(c, bs.get(1).id(), q.id(), Instant.now().plusMillis(400), null, "r2");
        Thread.sleep(700);
        assertThat(ctl.expireLapsed(c)).isEqualTo(1);
        assertThat(ctl.reservations(c, false)).anyMatch(x -> x.id().equals(r2.id()) && x.status().equals("expired"));
        assertThat(beds(t, w).get(1).status()).isEqualTo(BedStatus.AVAILABLE);
        var r3 = ctl.reserve(c, bs.get(2).id(), q.id(), Instant.now().plusMillis(400), null, "r3");
        Thread.sleep(700);
        var other = patient(t);
        svc.admit(c, admit(other, bs.get(2)), "k3");                                            // lazy expiry on touch, then the bed is free for anyone
        assertThat(ctl.reservations(c, false)).anyMatch(x -> x.id().equals(r3.id()) && x.status().equals("expired"));
        var cancelMe = ctl.reserve(c, bs.get(1).id(), q.id(), Instant.now().plusSeconds(600), null, "r4");
        assertThat(ctl.cancelReservation(c, cancelMe.id(), cancelMe.version()).status()).isEqualTo("cancelled");
        assertThat(beds(t, w).get(1).status()).isEqualTo(BedStatus.AVAILABLE);
    }

    @Test
    void dischargeNeedsEverySectionAndAClinicianSignature() {
        String t = "ten_b7";
        gateOn(t);
        var w = ward(t, 1, "H1");
        signCensus(t);
        var c = ctx(t, "clinician", "f1");
        var p = patient(t);
        var a = svc.admit(c, admit(p, beds(t, w).get(0)), "k1");
        assertThatThrownBy(() -> svc.discharge(c, a.id(), "free text")).hasMessageContaining("structured-discharge");
        var full = new InpatientControlsService.DischargeInput("Dx final", "course text", "reconciled", "none", "stable", "clinic in 7 days", "none", "none", true);
        assertThatThrownBy(() -> ctl.discharge(c, a.id(), new InpatientControlsService.DischargeInput("Dx final", "course", " ", "none", "stable", "f", "none", "none", true), a.version(), "d0")).hasMessageContaining("medicationReconciliation");
        assertThatThrownBy(() -> ctl.discharge(c, a.id(), new InpatientControlsService.DischargeInput("Dx final", "course", "r", "none", "stable", "f", "none", "none", false), a.version(), "d0")).hasMessageContaining("signed");
        assertThatThrownBy(() -> ctl.discharge(ctx(t, "admin", "f1"), a.id(), full, a.version(), "d0")).extracting(e -> ((InpatientException) e).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThatThrownBy(() -> ctl.discharge(c, a.id(), full, a.version() + 2, "d1")).extracting(e -> ((InpatientException) e).kind()).isEqualTo(Kind.PRECONDITION_FAILED);
        var done = ctl.discharge(c, a.id(), full, a.version(), "d2");
        assertThat(done.status()).isEqualTo(AdmissionStatus.DISCHARGED);
        assertThat(ctl.dischargeSummary(c, a.id()).signedBy()).isEqualTo("u-clinician");
        assertThat(ctl.discharge(c, a.id(), full, a.version(), "d2").id()).isEqualTo(a.id());   // idempotent replay
        assertThat(beds(t, w).get(0).status()).isEqualTo(BedStatus.CLEANING);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("update inpatient_acute.discharge_summary set course = 'x' where tenant_id = ?", t))).isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void otherTenantsNeverSeeTheCensusOrReservations() {
        String t = "ten_b8";
        gateOn(t);
        gateOn("ten_b9");
        ward(t, 1, "J1");
        signCensus(t);
        var other = ctx("ten_b9", "clinician", "f1");
        assertThat(ctl.census(other, "f1").signed()).isFalse();
        assertThat(ctl.reservations(other, false)).isEmpty();
    }
}
