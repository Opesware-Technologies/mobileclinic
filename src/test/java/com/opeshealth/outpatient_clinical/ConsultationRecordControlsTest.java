package com.opeshealth.outpatient_clinical;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.outpatient_clinical.application.ConsultationControlsService;
import com.opeshealth.outpatient_clinical.application.EncounterService;
import com.opeshealth.outpatient_clinical.application.EncounterService.EncounterInput;
import com.opeshealth.outpatient_clinical.application.FollowUpService;
import com.opeshealth.outpatient_clinical.application.OutpatientException;
import com.opeshealth.outpatient_clinical.application.OutpatientException.Kind;
import com.opeshealth.outpatient_clinical.application.TriageService;
import com.opeshealth.outpatient_clinical.application.TriageService.TriageInput;
import com.opeshealth.outpatient_clinical.domain.Encounter.ClinicianRole;
import com.opeshealth.outpatient_clinical.domain.FollowUp;
import com.opeshealth.outpatient_clinical.domain.Preconsult;
import com.opeshealth.outpatient_clinical.domain.VitalSigns;
import com.opeshealth.outpatient_clinical.infrastructure.JdbcOutpatientRepository;
import com.opeshealth.outpatient_clinical.infrastructure.JdbcW3OutpatientRepository;
import com.opeshealth.outpatient_clinical.infrastructure.OutboxOutpatientEvents;
import com.opeshealth.outpatient_clinical.infrastructure.PatientAccessPatientDirectory;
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
import java.time.LocalDate;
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

/**
 * W3 consultation record controls (D1069-D1074) on real PostgreSQL as the NOBYPASSRLS app role: gate default OFF with the old behaviour unchanged, signed immutable notes, attributable addenda with
 * a reason and a link, role limits (doctor, nurse, administrator), the nursing routes' effects, and the access log of every view, addition and correction.
 */
class ConsultationRecordControlsTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static TriageService triage;
    private static EncounterService encounters;
    private static FollowUpService followUps;
    private static ConsultationControlsService controls;
    private static W3GateService gates;
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ConsultationRecordControlsTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE cr_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_c' || g, 'C' || g FROM generate_series(1, 10) g");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("cr_login", "postgres"), "cr_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        var repo = new JdbcOutpatientRepository(app);
        var dir = new PatientAccessPatientDirectory(patients);
        var events = new OutboxOutpatientEvents(app);
        var idem = new JdbcIdempotencyKeys(app);
        gates = new W3GateService(tx, new JdbcW3GateStore(app), idem, CLOCK);
        controls = new ConsultationControlsService(tx, repo, new JdbcW3OutpatientRepository(app), idem, gates, CLOCK);
        triage = new TriageService(tx, repo, dir, events, idem, CLOCK).withGates(com.opeshealth.platform.TestGates.on(com.opeshealth.platform.domain.ClinicalGate.TRIAGE_SCORING, com.opeshealth.platform.domain.ClinicalGate.DECISION_SUPPORT_ALERTS));   // W1 gates are default OFF; the W3 controls under test need triage to run
        encounters = new EncounterService(tx, repo, dir, events, idem, CLOCK).withControls(controls);
        followUps = new FollowUpService(tx, repo, dir, events, CLOCK).withGates(gates);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String actor, String... roles) { return new TenantContext(tenant, Set.of("*"), actor, Set.of(roles), false); }

    private static void gateOn(String tenant) { gates.set(ctx(tenant, "adm", "admin"), W3Gate.CONSULTATION_RECORD_CONTROLS, true, "SIGN-3", "policy-1", 0, "g-" + tenant); }

    private static Patient patient(String tenant) {
        return patients.register(ctx(tenant, "reg", "admin"), "fac_c", new Patient(null, null, null, null, "Note Patient", 33, Patient.Gender.FEMALE, "+237600000080", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    private static EncounterInput enc(String patientId, ClinicianRole role, boolean followUp) {
        return new EncounterInput(patientId, null, "Dr. Test", role, "Fever", "Exam notes", "Malaria", null, new VitalSigns(110.0, null, 90.0, 18.0, 38.0, 97.0, null, null), List.of(), List.of(), followUp,
                followUp ? LocalDate.now().plusDays(7) : null, followUp ? "review" : null, null);
    }

    private static int count(TenantContext c, String sql, Object... a) { return tx.execute(c, () -> app.queryForObject(sql, Integer.class, a)); }

    @Test
    void withTheGateOffNothingChangesAndTheNewRoutesAreRefused() {
        String t = "ten_c1";
        var doc = ctx(t, "doc", "clinician");
        var p = patient(t);
        var rec = encounters.record(doc, enc(p.id(), ClinicianRole.NURSE, false), "k1");                  // old behaviour: a nurse-role record is accepted
        assertThat(rec.encounter().clinicianRole()).isEqualTo(ClinicianRole.NURSE);
        assertThat(count(doc, "select count(*) from outpatient_clinical.encounter_signature")).isEqualTo(1);   // every note is signed, gate or not
        encounters.get(doc, rec.encounter().id());
        assertThat(count(doc, "select count(*) from outpatient_clinical.record_access_log")).isZero();    // nothing is logged while the gate is OFF
        assertThatThrownBy(() -> controls.addAddendum(doc, rec.encounter().id(), "addendum", "why", "text", null, "a1")).isInstanceOf(W3FeatureNotEnabledException.class);
        assertThatThrownBy(() -> controls.addAddendum(ctx(t, "adm", "admin"), rec.encounter().id(), "addendum", "why", "text", null, "a1")).extracting(e -> ((OutpatientException) e).kind()).isEqualTo(Kind.FORBIDDEN);   // role before gate
    }

    @Test
    void aRecordedNoteIsSignedAndOnlyADoctorRecordsConsultations() {
        String t = "ten_c2";
        gateOn(t);
        var doc = ctx(t, "doc", "clinician", "doctor");
        var nurseLogin = ctx(t, "nur", "clinician", "nurse");
        var p = patient(t);
        assertThatThrownBy(() -> encounters.record(doc, enc(p.id(), ClinicianRole.NURSE, false), "k0")).extracting(e -> ((OutpatientException) e).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThatThrownBy(() -> encounters.record(nurseLogin, enc(p.id(), ClinicianRole.DOCTOR, false), "k0")).extracting(e -> ((OutpatientException) e).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThatThrownBy(() -> encounters.record(ctx(t, "adm", "admin"), enc(p.id(), ClinicianRole.DOCTOR, false), "k0")).extracting(e -> ((OutpatientException) e).kind()).isEqualTo(Kind.FORBIDDEN);
        var rec = encounters.record(doc, enc(p.id(), ClinicianRole.DOCTOR, false), "k1");
        var sig = controls.signature(doc, rec.encounter().id());
        assertThat(sig.signedBy()).isEqualTo("doc");
        assertThat(sig.signerRole()).contains("clinician");
        // the note itself cannot be changed by the application role
        assertThatThrownBy(() -> tx.execute(doc, () -> app.update("update outpatient_clinical.encounter set primary_diagnosis = 'x' where tenant_id = ?", t))).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(() -> tx.execute(doc, () -> app.update("delete from outpatient_clinical.encounter where tenant_id = ?", t))).isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void addendaAreAttributableTimestampedLinkedAndNeedAReason() {
        String t = "ten_c3";
        gateOn(t);
        var doc = ctx(t, "doc", "clinician", "doctor");
        var other = ctx(t, "doc2", "clinician", "doctor");
        var p = patient(t);
        var rec = encounters.record(doc, enc(p.id(), ClinicianRole.DOCTOR, false), "k1");
        String id = rec.encounter().id();
        assertThatThrownBy(() -> controls.addAddendum(doc, id, "addendum", " ", "text", null, "a0")).hasMessageContaining("reason");
        assertThatThrownBy(() -> controls.addAddendum(doc, id, "addendum", "why", "", null, "a0")).hasMessageContaining("text");
        assertThatThrownBy(() -> controls.addAddendum(doc, id, "addendum", "why", "t", "field", "a0")).hasMessageContaining("correctsField");
        var a1 = controls.addAddendum(doc, id, "addendum", "new result arrived", "Culture negative", null, "a1");
        var a2 = controls.addAddendum(other, id, "correction", "wrong side recorded", "Left, not right", "examinationNotes", "a2");
        assertThat(a1.seq()).isEqualTo(1);
        assertThat(a2.seq()).isEqualTo(2);
        assertThat(a2.author()).isEqualTo("doc2");
        assertThat(a2.encounterId()).isEqualTo(id);
        assertThat(a2.createdAt()).isNotNull();
        assertThat(controls.addAddendum(doc, id, "addendum", "new result arrived", "Culture negative", null, "a1").id()).isEqualTo(a1.id());   // idempotent replay
        assertThat(controls.addenda(doc, id)).extracting(x -> x.id()).containsExactly(a1.id(), a2.id());
        assertThat(encounters.get(doc, id).primaryDiagnosis()).isEqualTo("Malaria");                                                           // the original is untouched
        assertThatThrownBy(() -> tx.execute(doc, () -> app.update("update outpatient_clinical.encounter_addendum set body = 'x' where tenant_id = ?", t))).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(() -> controls.addAddendum(ctx(t, "n", "triage_nurse"), id, "addendum", "r", "t", null, "a9")).extracting(e -> ((OutpatientException) e).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThatThrownBy(() -> controls.addAddendum(ctx(t, "adm", "admin"), id, "addendum", "r", "t", null, "a9")).extracting(e -> ((OutpatientException) e).kind()).isEqualTo(Kind.FORBIDDEN);
    }

    @Test
    void everyViewAdditionAndCorrectionIsLoggedAndOnlyAnAdminReadsTheLog() {
        String t = "ten_c4";
        gateOn(t);
        var doc = ctx(t, "doc", "clinician", "doctor");
        var admin = ctx(t, "priv", "admin");
        var p = patient(t);
        var rec = encounters.record(doc, enc(p.id(), ClinicianRole.DOCTOR, false), "k1");
        String id = rec.encounter().id();
        encounters.get(doc, id);
        encounters.listForPatient(ctx(t, "viewer", "clinician"), p.id(), null, 10);   // feat/rbac-tightening: an admin no longer lists encounters (break-glass is one patient, never a list)
        controls.addAddendum(doc, id, "addendum", "r", "t", null, "a1");
        controls.addAddendum(doc, id, "correction", "r2", "t2", "chiefComplaint", "a2");
        var page = controls.accessLog(admin, p.id(), null, 50);
        assertThat(page.items()).extracting(a -> a.action() + ":" + a.recordType()).contains("add:encounter", "view:encounter", "view:encounter_list", "add:encounter_addendum", "correct:encounter_addendum");
        assertThat(page.items()).allMatch(a -> a.actor() != null && a.occurredAt() != null && a.patientId().equals(p.id()));
        assertThat(page.items()).anyMatch(a -> a.actor().equals("viewer") && a.recordType().equals("encounter_list"));
        assertThatThrownBy(() -> controls.accessLog(doc, p.id(), null, 50)).extracting(e -> ((OutpatientException) e).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(controls.accessLog(admin, p.id(), page.items().get(1).id() == null ? null : null, 2).nextCursor()).isNotNull();   // keyset pagination
        assertThatThrownBy(() -> tx.execute(doc, () -> app.update("delete from outpatient_clinical.record_access_log where tenant_id = ?", t))).isInstanceOf(org.springframework.dao.DataAccessException.class);
        // another tenant never sees the log
        gateOn("ten_c5");
        assertThat(controls.accessLog(ctx("ten_c5", "priv", "admin"), null, null, 50).items()).isEmpty();
    }

    @Test
    void nursesDoTriageAndNursingFollowUpsAndAdministratorsCannotChangeThem() {
        String t = "ten_c6";
        gateOn(t);
        var doc = ctx(t, "doc", "clinician", "doctor");
        var nurse = ctx(t, "nur", "triage_nurse");
        var admin = ctx(t, "adm", "admin");
        var p = patient(t);
        var in = new TriageInput(p.id(), "cough", List.of("cough"), null, 2, Preconsult.DurationUnit.DAYS, false, null, 2, new VitalSigns(120.0, null, 80.0, 16.0, 37.0, 98.0, null, null));
        assertThatThrownBy(() -> triage.record(nurse, in, "t0")).extracting(e -> ((OutpatientException) e).kind()).isEqualTo(Kind.FORBIDDEN);                   // the old triage route stays clinician-only
        assertThat(triage.record(nurse, in, "t1", ConsultationControlsService.NURSING_ROLES).preconsult().patientId()).isEqualTo(p.id());                        // the nursing route lets a nurse triage
        assertThatThrownBy(() -> triage.record(admin, in, "t2", ConsultationControlsService.NURSING_ROLES)).extracting(e -> ((OutpatientException) e).kind()).isEqualTo(Kind.FORBIDDEN);
        var rec = encounters.record(doc, enc(p.id(), ClinicianRole.DOCTOR, true), "k1");
        var fu = followUps.list(doc, null, null, 10).items().stream().filter(f -> rec.encounter().id().equals(f.encounterId())).findFirst().orElseThrow();
        assertThatThrownBy(() -> followUps.updateStatus(admin, fu.id(), FollowUp.Status.CONTACTED, "called")).extracting(e -> ((OutpatientException) e).kind()).isEqualTo(Kind.FORBIDDEN);   // admin narrowed out while the gate is ON
        assertThatThrownBy(() -> followUps.bulkAssign(admin, new FollowUpService.BulkRequest(List.of(p.id()), LocalDate.now().plusDays(3), "r", "staff", null, null))).extracting(e -> ((OutpatientException) e).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(followUps.updateStatus(nurse, fu.id(), FollowUp.Status.CONTACTED, "called", ConsultationControlsService.NURSING_ROLES).status()).isEqualTo(FollowUp.Status.CONTACTED);
        assertThatThrownBy(() -> followUps.updateStatus(nurse, fu.id(), FollowUp.Status.CONTACTED, "called")).extracting(e -> ((OutpatientException) e).kind()).isEqualTo(Kind.FORBIDDEN);
    }

    /** Nurse audit: with the consultation_record_controls gate OFF (a new hospital's default) a nurse still triages through POST /nursing/preconsults; the gate keeps guarding the rest. */
    @Test
    void withTheGateOffANurseStillTriagesThroughTheNursingRoute() throws Exception {
        String t = "ten_c7";                                                                                // gate never switched on
        var nurse = ctx(t, "nur", "triage_nurse");
        var admin = ctx(t, "adm", "admin");
        var p = patient(t);
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup(new com.opeshealth.outpatient_clinical.api.ConsultationControlsController(controls, triage, followUps,
                new com.opeshealth.platform.application.TenantFeatureFlags() {
                    public boolean aiEnabled(TenantContext c) { return false; }
                    public boolean isEnabled(TenantContext c, String flag) { return true; }
                })).setControllerAdvice(new com.opeshealth.outpatient_clinical.api.OutpatientProblemAdvice()).build();
        String body = "{\"patientId\":\"" + p.id() + "\",\"reasonForVisit\":\"cough\",\"symptoms\":[\"cough\"],\"durationValue\":2,\"durationUnit\":\"days\",\"tookPriorMedication\":false,\"painScore\":2,\"vitals\":{\"heartRate\":80}}";
        try {
            com.opeshealth.platform.application.TenantContextHolder.set(nurse);
            mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/outpatient-clinical/nursing/preconsults").contentType("application/json").header("Idempotency-Key", "nt-1").content(body))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isCreated());
            com.opeshealth.platform.application.TenantContextHolder.set(admin);                                // role first: an administrator never records triage here
            mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/outpatient-clinical/nursing/preconsults").contentType("application/json").header("Idempotency-Key", "nt-2").content(body))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
        } finally {
            com.opeshealth.platform.application.TenantContextHolder.clear();
        }
        assertThat(count(nurse, "select count(*) from outpatient_clinical.preconsult where tenant_id = ? and patient_id = ?", t, p.id())).isEqualTo(1);
        assertThat(count(nurse, "select count(*) from outpatient_clinical.record_access_log where tenant_id = ?", t)).isZero();       // no W3 record is written while the gate is OFF
        // the gate still guards everything else it guarded: addenda, signatures, the access log and the nursing follow-up route
        assertThatThrownBy(() -> controls.requireWriter(nurse, ConsultationControlsService.NURSING_ROLES)).isInstanceOf(W3FeatureNotEnabledException.class);
        assertThatThrownBy(() -> controls.requireNursingTriage(admin)).extracting(e -> ((OutpatientException) e).kind()).isEqualTo(Kind.FORBIDDEN);
        // and the clinical POST /preconsults stays clinician-only
        var in = new TriageInput(p.id(), "cough", List.of("cough"), null, 2, Preconsult.DurationUnit.DAYS, false, null, 2, new VitalSigns(120.0, null, 80.0, 16.0, 37.0, 98.0, null, null));
        assertThatThrownBy(() -> triage.record(nurse, in, "nt-3")).extracting(e -> ((OutpatientException) e).kind()).isEqualTo(Kind.FORBIDDEN);
    }
}
