package com.opeshealth.outpatient_clinical;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.outpatient_clinical.application.EncounterService;
import com.opeshealth.outpatient_clinical.application.EncounterService.EncounterInput;
import com.opeshealth.outpatient_clinical.application.FollowUpService;
import com.opeshealth.outpatient_clinical.application.OutpatientException;
import com.opeshealth.outpatient_clinical.application.OutpatientException.Kind;
import com.opeshealth.outpatient_clinical.application.TriageService;
import com.opeshealth.outpatient_clinical.application.TriageService.TriageInput;
import com.opeshealth.outpatient_clinical.domain.ClinicalDecisionSupport;
import com.opeshealth.outpatient_clinical.domain.Encounter;
import com.opeshealth.outpatient_clinical.domain.Encounter.ClinicianRole;
import com.opeshealth.outpatient_clinical.domain.FollowUp;
import com.opeshealth.outpatient_clinical.domain.Preconsult;
import com.opeshealth.outpatient_clinical.domain.TriageScoring;
import com.opeshealth.outpatient_clinical.domain.VitalSigns;
import com.opeshealth.outpatient_clinical.infrastructure.JdbcOutpatientRepository;
import com.opeshealth.outpatient_clinical.infrastructure.OutboxOutpatientEvents;
import com.opeshealth.outpatient_clinical.infrastructure.PatientAccessPatientDirectory;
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
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Outpatient triage, encounters and follow-ups on real PostgreSQL as the NOBYPASSRLS app role, with the real patient_access API behind the directory port. */
class OutpatientServicesTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static TriageService triage;
    private static TriageService triageGatesOff;
    private static EncounterService encounters;
    private static FollowUpService followUps;
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(OutpatientServicesTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE op_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_o' || g, 'O' || g FROM generate_series(1, 12) g");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_fhir1', 'F1'), ('ten_fhir2', 'F2')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("op_login", "postgres"), "op_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        var repo = new JdbcOutpatientRepository(app);
        var dir = new PatientAccessPatientDirectory(patients);
        var events = new OutboxOutpatientEvents(app);
        var idem = new JdbcIdempotencyKeys(app);
        triage = new TriageService(tx, repo, dir, events, idem, CLOCK).withGates(com.opeshealth.platform.TestGates.on(com.opeshealth.platform.domain.ClinicalGate.TRIAGE_SCORING, com.opeshealth.platform.domain.ClinicalGate.DECISION_SUPPORT_ALERTS));
        triageGatesOff = new TriageService(tx, repo, dir, events, idem, CLOCK);
        encounters = new EncounterService(tx, repo, dir, events, idem, CLOCK);
        followUps = new FollowUpService(tx, repo, dir, events, CLOCK);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false); }

    private static Patient registerPatient(TenantContext c, String facility, String name, int age) {
        return patients.register(c, facility, new Patient(null, null, null, null, name, age, Patient.Gender.FEMALE, "+237600000030", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    private static TriageInput triageIn(String patientId, String reason, int pain, VitalSigns v, String... symptoms) {
        return new TriageInput(patientId, reason, List.of(symptoms), null, 2, Preconsult.DurationUnit.DAYS, false, null, pain, v);
    }

    private static VitalSigns vit(Double sbp, Double hr, Double rr, Double temp, Double spo2, Double glu) { return new VitalSigns(sbp, null, hr, rr, temp, spo2, glu, null); }

    private static int count(TenantContext c, String sql, Object... a) { return tx.execute(c, () -> app.queryForObject(sql, Integer.class, a)); }

    private static EncounterInput enc(String patientId, String preId, boolean fu, LocalDate fuDate, List<Encounter.PrescribedItem> rx) {
        return new EncounterInput(patientId, preId, "Dr. Test", ClinicianRole.DOCTOR, "Fever", "Exam notes", "Malaria", null, vit(110.0, 90.0, 18.0, 38.0, 97.0, null),
                List.of(new Encounter.LabTest("Malaria RDT", "Positive", Instant.parse("2026-11-13T09:00:00Z"), "rapid test")), rx, fu, fuDate, null, null);
    }

    // ---- gates (W1) -----------------------------------------------------------------------------------------------------------
    @Test
    void triageAndAlertsAreRefusedWhileTheirGatesAreOff() {
        TenantContext c = ctx("ten_o1", "clinician", "*");
        Patient p = registerPatient(c, "fac_t1", "Gate Off", 40);
        var e1 = org.junit.jupiter.api.Assertions.assertThrows(com.opeshealth.platform.application.FeatureNotEnabledException.class,
                () -> triageGatesOff.record(c, triageIn(p.id(), "Fever", 3, vit(120.0, 72.0, 16.0, 36.6, 98.0, null)), "k-off-1"));
        assertThat(e1.gate()).isEqualTo(com.opeshealth.platform.domain.ClinicalGate.TRIAGE_SCORING);
        assertThat(count(c, "select count(*) from outpatient_clinical.preconsult where tenant_id = 'ten_o1' and patient_id = ?", p.id())).isZero();   // nothing was stored with a silent default
        var e2 = org.junit.jupiter.api.Assertions.assertThrows(com.opeshealth.platform.application.FeatureNotEnabledException.class,
                () -> triageGatesOff.evaluateAlerts(c, vit(100.0, null, null, null, null, null), 30));
        assertThat(e2.gate()).isEqualTo(com.opeshealth.platform.domain.ClinicalGate.DECISION_SUPPORT_ALERTS);
        // role is still checked first: a non-clinician gets FORBIDDEN, not FEATURE_NOT_ENABLED
        TenantContext cashier = ctx("ten_o1", "cashier", "*");
        org.junit.jupiter.api.Assertions.assertThrows(com.opeshealth.outpatient_clinical.application.OutpatientException.class, () -> triageGatesOff.record(cashier, triageIn(p.id(), "x", 3, null), "k-off-2"));
    }

    @Test
    void alertsAreSkippedWhenOnlyTheTriageGateIsOnAndTheAgeIsNeverAssumed() {
        TenantContext c = ctx("ten_o1", "clinician", "*");
        Patient p = registerPatient(c, "fac_t1", "Triage Only", 40);
        var triageOnly = new TriageService(tx, new JdbcOutpatientRepository(app), new PatientAccessPatientDirectory(patients), new OutboxOutpatientEvents(app), new JdbcIdempotencyKeys(app), CLOCK)
                .withGates(com.opeshealth.platform.TestGates.on(com.opeshealth.platform.domain.ClinicalGate.TRIAGE_SCORING));
        var out = triageOnly.record(c, triageIn(p.id(), "Chest pain", 9, vit(200.0, 140.0, 30.0, 39.6, 88.0, null)), "k-t-only");
        assertThat(out.alertsEnabled()).isFalse();
        assertThat(out.alerts()).isEmpty();
        assertThat(out.score().acuity()).isEqualTo(TriageScoring.Acuity.EMERGENCY);
        var noAge = org.junit.jupiter.api.Assertions.assertThrows(com.opeshealth.outpatient_clinical.application.OutpatientException.class, () -> triage.evaluateAlerts(c, vit(100.0, null, null, null, null, null), null));
        assertThat(noAge.kind()).isEqualTo(com.opeshealth.outpatient_clinical.application.OutpatientException.Kind.INVALID);
    }

    // ---- triage -------------------------------------------------------------------------------------------------------------
    @Test
    void triageComputesAcuityOnTheServerAndReturnsScoreAndAlerts() {
        TenantContext c = ctx("ten_o1", "clinician", "*");
        Patient p = registerPatient(c, "fac_t1", "Triage One", 40);
        VitalSigns v = vit(200.0, 140.0, 30.0, 39.6, 88.0, null);
        var out = triage.record(c, triageIn(p.id(), "Chest pain", 9, v, "cough", "fever"), "k-t1");
        var expected = TriageScoring.score(v.forRules(), 9);
        assertThat(out.preconsult().acuity()).isEqualTo(expected.acuity()).isEqualTo(TriageScoring.Acuity.EMERGENCY);
        assertThat(out.score()).isEqualTo(expected);
        assertThat(out.alerts()).isEqualTo(ClinicalDecisionSupport.evaluate(v.forRules(), 40));
        assertThat(out.alerts()).isNotEmpty();
        assertThat(out.preconsult().patientName()).isEqualTo("Triage One");            // snapshot from patient_access
        assertThat(out.preconsult().clinicNumber()).isEqualTo(p.clinicNumber());
        assertThat(out.preconsult().facilityId()).isEqualTo("fac_t1");
        assertThat(out.vitals().vitals()).isEqualTo(v);
        assertThat(out.preconsult().symptoms()).containsExactly("cough", "fever");
        // no vitals: TypeScript's no-vitals branch (pain >= 8 => urgent, score 4)
        var noVitals = triage.record(c, triageIn(p.id(), "Pain", 8, null), "k-t1b");
        assertThat(noVitals.preconsult().acuity()).isEqualTo(TriageScoring.Acuity.URGENT);
        assertThat(noVitals.vitals()).isNull();
        // an EMPTY vitals object still takes the scoring path (JavaScript object truthiness): pain 8 => score 2 => urgent via score, not the no-vitals branch
        var emptyVitals = triage.record(c, triageIn(p.id(), "Pain", 8, VitalSigns.none()), "k-t1c");
        assertThat(emptyVitals.score().score()).isEqualTo(2);
        assertThat(emptyVitals.score().triggers()).containsExactly("Intense Pain: 8/10");
    }

    @Test
    void triageRetriesWithTheSameKeyReturnTheOriginalAndDifferentBodiesConflict() {
        TenantContext c = ctx("ten_o2", "clinician", "*");
        Patient p = registerPatient(c, "fac_t2", "Idem Triage", 30);
        var in = triageIn(p.id(), "Headache", 3, vit(120.0, 72.0, 16.0, 36.6, 98.0, 100.0));
        var first = triage.record(c, in, "same-key");
        var retry = triage.record(c, in, "same-key");
        assertThat(retry.preconsult().id()).isEqualTo(first.preconsult().id());
        assertThat(count(c, "select count(*) from outpatient_clinical.preconsult where patient_id = ?", p.id())).isEqualTo(1);
        assertThat(count(c, "select count(*) from outpatient_clinical.triage_vitals where patient_id = ?", p.id())).isEqualTo(1);
        assertThatThrownBy(() -> triage.record(c, triageIn(p.id(), "Different", 3, null), "same-key"))
                .isInstanceOfSatisfying(OutpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT));
    }

    @Test
    void triageValidatesInputAndEnforcesPatientFacilityAndRole() {
        TenantContext c = ctx("ten_o3", "clinician", "*");
        Patient p = registerPatient(c, "fac_t3", "Valid Triage", 30);
        for (TriageInput bad : List.of(triageIn(p.id(), " ", 3, null), triageIn(p.id(), "x", 11, null), triageIn(p.id(), "x", -1, null),
                triageIn(p.id(), "x", 3, null, " "))) {
            assertThatThrownBy(() -> triage.record(c, bad, null)).as(bad.toString()).isInstanceOf(Exception.class).satisfiesAnyOf(
                    e -> assertThat(e).isInstanceOfSatisfying(OutpatientException.class, x -> assertThat(x.kind()).isEqualTo(Kind.INVALID)),
                    e -> assertThat(e).isInstanceOf(com.opeshealth.outpatient_clinical.domain.ClinicalValidationException.class));
        }
        assertThatThrownBy(() -> new VitalSigns(-5.0, null, null, null, null, null, null, null)).isInstanceOf(com.opeshealth.outpatient_clinical.domain.ClinicalValidationException.class);   // validated on construction
        assertThatThrownBy(() -> triage.record(c, triageIn("no-such-patient", "x", 3, null), null)).isInstanceOfSatisfying(OutpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.NOT_FOUND));
        assertThatThrownBy(() -> triage.record(ctx("ten_o3", "clinician", "fac_other"), triageIn(p.id(), "x", 3, null), null))
                .isInstanceOfSatisfying(OutpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FACILITY_FORBIDDEN));
        for (String role : List.of("admin", "patient", "saas_admin")) {
            assertThatThrownBy(() -> triage.record(ctx("ten_o3", role, "*"), triageIn(p.id(), "x", 3, null), null)).as(role)
                    .isInstanceOfSatisfying(OutpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        }
        assertThat(triage.queue(ctx("ten_o3", "clinician", "*"), "", null, 10)).isNotNull();
        assertThatThrownBy(() -> triage.queue(ctx("ten_o3", "admin", "*"), "", null, 10))   // feat/rbac-tightening: an admin never lists triage notes
                .isInstanceOf(com.opeshealth.platform.application.access.ClinicalAccessDeniedException.class);
        assertThatThrownBy(() -> triage.queue(ctx("ten_o3", "patient", "*"), "", null, 10)).isInstanceOf(OutpatientException.class);
        assertThat(count(c, "select count(*) from outpatient_clinical.preconsult")).isZero();                // nothing was written by any rejected call
    }

    @Test
    void queueIsNewestFirstSearchableAndPaged() {
        TenantContext c = ctx("ten_o4", "clinician", "*");
        Patient a = registerPatient(c, "fac_q", "Queue Alpha", 30);
        Patient b = registerPatient(c, "fac_q", "Queue Beta", 30);
        triage.record(c, triageIn(a.id(), "Fever and rash", 2, null, "rash"), "q1");
        triage.record(c, triageIn(b.id(), "Cough", 2, vit(120.0, 72.0, 16.0, 36.6, 98.0, 100.0), "dry cough"), "q2");
        triage.record(c, triageIn(a.id(), "Back pain", 6, null), "q3");
        var all = triage.queue(c, "", null, 50).items();
        assertThat(all).extracting(e -> e.preconsult().reasonForVisit()).containsExactly("Back pain", "Cough", "Fever and rash");   // newest first
        assertThat(all.get(1).latestVitals()).isPresent();
        assertThat(all.get(0).latestVitals()).isEmpty();
        assertThat(triage.queue(c, "alpha", null, 50).items()).hasSize(2);                       // patient name
        assertThat(triage.queue(c, "RASH", null, 50).items()).hasSize(1);                        // symptom, case-insensitive
        assertThat(triage.queue(c, "cough", null, 50).items()).hasSize(1);                       // reason or symptom
        assertThat(triage.queue(c, a.clinicNumber(), null, 50).items()).hasSizeGreaterThanOrEqualTo(2);
        assertThat(triage.queue(c, "%", null, 50).items()).as("wildcards are literal").isEmpty();
        Set<String> seen = new HashSet<>();
        String cursor = null;
        int pages = 0;
        do {
            var page = triage.queue(c, "", cursor, 2);
            page.items().forEach(e -> assertThat(seen.add(e.preconsult().id())).isTrue());
            cursor = page.nextCursor();
            pages++;
        } while (cursor != null && pages < 5);
        assertThat(seen).hasSize(3);
        assertThat(pages).isEqualTo(2);
    }

    @Test
    void tenantsAndRawSqlAreIsolatedOnReadAndWrite() {
        TenantContext a = ctx("ten_o5", "clinician", "*");
        TenantContext b = ctx("ten_o6", "clinician", "*");
        Patient p = registerPatient(a, "fac_iso", "Iso Clinical", 30);
        var out = triage.record(a, triageIn(p.id(), "Iso", 3, null), "iso-1");
        assertThat(triage.queue(b, "", null, 50).items()).isEmpty();
        assertThatThrownBy(() -> triage.record(b, triageIn(p.id(), "Cross tenant", 3, null), null)).isInstanceOfSatisfying(OutpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.NOT_FOUND));
        assertThat(tx.execute(b, () -> app.update("update outpatient_clinical.preconsult set status = 'completed', closed_by_encounter_id = 'x' where id = ?", out.preconsult().id()))).isZero();
        assertThatThrownBy(() -> tx.execute(b, () -> app.update("insert into outpatient_clinical.preconsult (tenant_id, id, patient_id, patient_name, clinic_number, reason_for_visit, duration_value, duration_unit, "
                + "took_prior_medication, pain_score, triage_acuity, created_by) values ('ten_o5','evil','p','n','c','r',1,'days',false,1,'routine','x')"))).isInstanceOf(Exception.class);
        assertThat(app.queryForObject("select count(*) from outpatient_clinical.preconsult", Integer.class)).as("no tenant bound").isZero();
    }

    // ---- encounters ---------------------------------------------------------------------------------------------------------
    @Test
    void anEncounterRecordsPrescriptionsAndLabsClosesTheVisitCreatesTheFollowUpAndPublishesEvents() {
        TenantContext c = ctx("ten_o7", "clinician", "*");
        Patient p = registerPatient(c, "fac_e1", "Encounter One", 35);
        Patient other = registerPatient(c, "fac_e1", "Encounter Other", 35);
        var visit = triage.record(c, triageIn(p.id(), "Fever", 4, vit(110.0, 90.0, 18.0, 38.0, 97.0, null), "fever"), "e1-v").preconsult();
        var otherVisit = triage.record(c, triageIn(other.id(), "Other visit", 2, null), "e1-o").preconsult();
        var rx = List.of(new Encounter.PrescribedItem("inv-act", "Artemether-Lumefantrine", "4 tablets", "2 times a day (BD)", 3, 24, "with food"),
                new Encounter.PrescribedItem("inv-para", "Paracetamol 500mg", "1 tablet", "3 times a day (TDS)", 3, 9, "after meals"));
        var rec = encounters.record(c, enc(p.id(), visit.id(), true, LocalDate.now().plusDays(7), rx), "e1-enc");
        Encounter e = rec.encounter();
        assertThat(e.prescriptions()).hasSize(2);
        assertThat(e.labTests().get(0).result()).isEqualTo("Positive");
        assertThat(e.patientName()).isEqualTo("Encounter One");
        assertThat(e.clinicianActorId()).isEqualTo("u-clinician");
        assertThat(e.date()).isEqualTo(LocalDate.now(java.time.ZoneOffset.UTC));
        assertThat(encounters.get(c, e.id())).isEqualTo(e);
        // the patient's waiting visit is completed (kept), the other patient's is untouched
        assertThat(rec.closedVisits()).isEqualTo(1);
        assertThat(count(c, "select count(*) from outpatient_clinical.preconsult where id = ? and status = 'completed' and closed_by_encounter_id = ?", visit.id(), e.id())).isEqualTo(1);
        assertThat(triage.queue(c, "", null, 50).items()).extracting(x -> x.preconsult().id()).containsExactly(otherVisit.id());
        // follow-up from the encounter, with the TypeScript defaults
        FollowUp fu = rec.followUp();
        assertThat(fu.status()).isEqualTo(FollowUp.Status.PENDING);
        assertThat(fu.reason()).isEqualTo("Routine clinical follow-up");
        assertThat(fu.assignedStaff()).isEqualTo("Dr. Test");
        assertThat(fu.encounterId()).isEqualTo(e.id());
        assertThat(fu.origin()).isEqualTo(FollowUp.Origin.ENCOUNTER);
        assertThat(fu.patientPhone()).isEqualTo("+237600000030");
        assertThat(followUps.get(c, fu.id()).notes()).extracting(FollowUp.Note::text).containsExactly("Scheduled during encounter");
        // events: the stock module will consume the prescribed items
        String payload = tx.execute(c, () -> app.queryForObject("select payload::text from platform.outbox_events where event_type = 'outpatient_clinical.encounter.recorded' and aggregate_id = ?", String.class, e.id()));
        assertThat(payload).contains("\"medicationId\": \"inv-act\"").contains("\"quantity\": 24").contains("\"medicationId\": \"inv-para\"");
        assertThat(count(c, "select count(*) from platform.outbox_events where event_type = 'outpatient_clinical.follow_up.created' and aggregate_id = ?", fu.id())).isEqualTo(1);
        // a clinical record is immutable for the application role
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("update outpatient_clinical.encounter set primary_diagnosis = 'x' where id = ?", e.id()))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("delete from outpatient_clinical.encounter_prescription where encounter_id = ?", e.id()))).isInstanceOf(Exception.class);
    }

    @Test
    void encounterRetriesAreIdempotentAndValidationRejectsBadInput() {
        TenantContext c = ctx("ten_o8", "clinician", "*");
        Patient p = registerPatient(c, "fac_e2", "Encounter Two", 35);
        Patient q = registerPatient(c, "fac_e2", "Encounter Three", 35);
        var in = enc(p.id(), null, true, LocalDate.now().plusDays(3), List.of());
        var first = encounters.record(c, in, "enc-key");
        assertThat(encounters.record(c, in, "enc-key").encounter().id()).isEqualTo(first.encounter().id());
        // D521: the same key replayed by a clinician without fac_e2 is refused, not answered with the stored encounter
        assertThatThrownBy(() -> encounters.record(ctx("ten_o8", "clinician", "fac_other"), in, "enc-key")).isInstanceOfSatisfying(OutpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FACILITY_FORBIDDEN));
        assertThat(count(c, "select count(*) from outpatient_clinical.encounter where patient_id = ?", p.id())).isEqualTo(1);
        assertThat(count(c, "select count(*) from outpatient_clinical.follow_up where patient_id = ?", p.id())).isEqualTo(1);
        assertThatThrownBy(() -> encounters.record(c, enc(p.id(), null, false, null, List.of()), "enc-key")).isInstanceOfSatisfying(OutpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT));
        // a requested follow-up without a date is rejected (TypeScript silently dropped it)
        assertThatThrownBy(() -> encounters.record(c, enc(q.id(), null, true, null, List.of()), null)).isInstanceOfSatisfying(OutpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        assertThatThrownBy(() -> encounters.record(c, enc(q.id(), "no-such-visit", false, null, List.of()), null)).isInstanceOfSatisfying(OutpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        var visitOfP = triage.record(c, triageIn(p.id(), "x", 1, null), "enc-v").preconsult();
        assertThatThrownBy(() -> encounters.record(c, enc(q.id(), visitOfP.id(), false, null, List.of()), null)).isInstanceOfSatisfying(OutpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        assertThatThrownBy(() -> encounters.record(c, enc(q.id(), null, false, null, List.of(new Encounter.PrescribedItem("bad id!", "X", "1", "1", 1, 1, "i"))), null)).isInstanceOf(Exception.class);
        // the role in the encounter must agree with a doctor/nurse token role
        TenantContext nurse = new TenantContext("ten_o8", Set.of("*"), "nurse-1", Set.of("clinician", "nurse"), false);
        assertThatThrownBy(() -> encounters.record(nurse, enc(q.id(), null, false, null, List.of()), null)).isInstanceOfSatisfying(OutpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        assertThat(count(c, "select count(*) from outpatient_clinical.encounter where patient_id = ?", q.id())).as("rejected calls wrote nothing").isZero();
        assertThat(count(c, "select count(*) from outpatient_clinical.preconsult where patient_id = ? and status = 'waiting'", p.id())).isEqualTo(1);
    }

    @Test
    void encounterReadsAreFacilityScopedAndPaged() {
        TenantContext all = ctx("ten_o9", "clinician", "*");
        Patient p = registerPatient(all, "fac_e3", "Scoped Encounter", 35);
        for (int i = 0; i < 3; i++) encounters.record(all, enc(p.id(), null, false, null, List.of()), "se-" + i);
        assertThat(encounters.listForPatient(all, p.id(), null, 2).items()).hasSize(2);
        assertThat(encounters.listForPatient(all, p.id(), null, 2).nextCursor()).isNotNull();
        TenantContext elsewhere = ctx("ten_o9", "clinician", "fac_other");
        assertThatThrownBy(() -> encounters.listForPatient(elsewhere, p.id(), null, 10)).isInstanceOfSatisfying(OutpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FACILITY_FORBIDDEN));
        var id = encounters.listForPatient(all, p.id(), null, 10).items().get(0).id();
        assertThatThrownBy(() -> encounters.get(elsewhere, id)).isInstanceOfSatisfying(OutpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FACILITY_FORBIDDEN));
    }

    // ---- follow-ups ---------------------------------------------------------------------------------------------------------
    @Test
    void followUpStatusMovesFreelyStampsLastContactAndKeepsStructuredNotes() {
        TenantContext c = ctx("ten_o10", "clinician", "*");
        Patient p = registerPatient(c, "fac_f1", "Follow Me", 35);
        FollowUp fu = encounters.record(c, enc(p.id(), null, true, LocalDate.now().plusDays(5), List.of()), "f1").followUp();
        assertThat(fu.lastContactedAt()).isNull();
        var contacted = followUps.updateStatus(c, fu.id(), FollowUp.Status.CONTACTED, "phoned, no answer");
        assertThat(contacted.status()).isEqualTo(FollowUp.Status.CONTACTED);
        assertThat(contacted.lastContactedAt()).isNotNull();
        assertThat(contacted.notes()).extracting(FollowUp.Note::text).containsExactly("Scheduled during encounter", "phoned, no answer");
        assertThat(contacted.notes().get(1).notedBy()).isEqualTo("u-clinician");
        assertThat(contacted.version()).isEqualTo(2);
        // any transition is allowed, including back to pending (as in TypeScript)
        assertThat(followUps.updateStatus(c, fu.id(), FollowUp.Status.RESOLVED, null).status()).isEqualTo(FollowUp.Status.RESOLVED);
        assertThat(followUps.updateStatus(c, fu.id(), FollowUp.Status.PENDING, "reopened").status()).isEqualTo(FollowUp.Status.PENDING);
        assertThat(followUps.list(c, FollowUp.Status.PENDING, null, 50).items()).extracting(FollowUp::id).contains(fu.id());
        assertThat(followUps.list(c, FollowUp.Status.RESOLVED, null, 50).items()).extracting(FollowUp::id).doesNotContain(fu.id());
        assertThatThrownBy(() -> followUps.updateStatus(ctx("ten_o10", "patient", "*"), fu.id(), FollowUp.Status.RESOLVED, null)).isInstanceOfSatisfying(OutpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        assertThatThrownBy(() -> followUps.updateStatus(ctx("ten_o10", "clinician", "fac_other"), fu.id(), FollowUp.Status.RESOLVED, null)).isInstanceOfSatisfying(OutpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FACILITY_FORBIDDEN));
    }

    @Test
    void bulkAssignCreatesOneFollowUpPerKnownPatientWithCampaignText() {
        TenantContext admin = ctx("ten_o11", "admin", "*");
        Patient a = registerPatient(admin, "fac_b1", "Bulk A", 35);
        Patient b = registerPatient(admin, "fac_b1", "Bulk B", 35);
        var created = followUps.bulkAssign(admin, new FollowUpService.BulkRequest(List.of(a.id(), b.id(), a.id(), "unknown-patient"), LocalDate.now().plusDays(14), "Vaccination recall", "Nurse Joy", " Spring Campaign ", "bring the card"));
        assertThat(created).hasSize(2);                                                            // duplicates once, unknown skipped
        assertThat(created).allSatisfy(f -> {
            assertThat(f.reason()).isEqualTo("[Group: Spring Campaign] Vaccination recall");
            assertThat(f.origin()).isEqualTo(FollowUp.Origin.BULK);
            assertThat(f.encounterId()).isNull();
            assertThat(f.status()).isEqualTo(FollowUp.Status.PENDING);
            assertThat(f.notes()).extracting(FollowUp.Note::text).containsExactly("Assigned via Bulk Action (Campaign: Spring Campaign)", "Initial Note: bring the card");
        });
        assertThat(followUps.bulkAssign(admin, new FollowUpService.BulkRequest(List.of(a.id()), LocalDate.now(), "No group", "Joy", null, null)).get(0).reason()).isEqualTo("No group");
        assertThat(followUps.bulkAssign(admin, new FollowUpService.BulkRequest(List.of(), LocalDate.now(), "x", "y", null, null))).isEmpty();
        List<String> many = new ArrayList<>();
        for (int i = 0; i <= FollowUpService.MAX_BULK; i++) many.add("p" + i);
        assertThatThrownBy(() -> followUps.bulkAssign(admin, new FollowUpService.BulkRequest(many, LocalDate.now(), "x", "y", null, null))).isInstanceOfSatisfying(OutpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        assertThatThrownBy(() -> followUps.bulkAssign(admin, new FollowUpService.BulkRequest(List.of(a.id()), null, "x", "y", null, null))).isInstanceOf(OutpatientException.class);
        // an inaccessible patient aborts the whole batch and nothing is created
        TenantContext scoped = ctx("ten_o11", "admin", "fac_other");
        int before = count(admin, "select count(*) from outpatient_clinical.follow_up");
        assertThatThrownBy(() -> followUps.bulkAssign(scoped, new FollowUpService.BulkRequest(List.of(a.id()), LocalDate.now(), "x", "y", null, null))).isInstanceOfSatisfying(OutpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FACILITY_FORBIDDEN));
        assertThat(count(admin, "select count(*) from outpatient_clinical.follow_up")).isEqualTo(before);
    }

    @Test
    void databaseConstraintsRejectInconsistentRows() {
        TenantContext c = ctx("ten_o12", "clinician", "*");
        String bad1 = "insert into outpatient_clinical.follow_up (tenant_id, id, patient_id, patient_name, patient_phone, encounter_id, origin, due_date, reason, assigned_staff, status) values ('ten_o12','b1','p','n','1',null,'encounter','2027-01-01','r','s','pending')";
        String bad2 = "insert into outpatient_clinical.follow_up (tenant_id, id, patient_id, patient_name, patient_phone, encounter_id, origin, due_date, reason, assigned_staff, status) values ('ten_o12','b2','p','n','1','e','bulk','2027-01-01','r','s','pending')";
        String bad3 = "insert into outpatient_clinical.follow_up (tenant_id, id, patient_id, patient_name, patient_phone, encounter_id, origin, due_date, reason, assigned_staff, status) values ('ten_o12','b3','p','n','1',null,'bulk','2027-01-01','r','s','done')";
        for (String sql : List.of(bad1, bad2, bad3)) assertThatThrownBy(() -> tx.execute(c, () -> app.update(sql))).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        String bad4 = "insert into outpatient_clinical.preconsult (tenant_id, id, patient_id, patient_name, clinic_number, reason_for_visit, duration_value, duration_unit, took_prior_medication, pain_score, triage_acuity, status, created_by) "
                + "values ('ten_o12','b4','p','n','c','r',1,'days',false,1,'routine','completed','x')";   // completed without the closing encounter
        assertThatThrownBy(() -> tx.execute(c, () -> app.update(bad4))).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    // ---- FHIR bundle export (D592) ------------------------------------------------------------------------------------------------
    @Test
    @SuppressWarnings("unchecked")
    void fhirBundleIsReadOnlyFacilityScopedAndNeedsExactlyOneSubject() {
        TenantContext c = ctx("ten_fhir1", "clinician", "fac_fh1");
        Patient p = registerPatient(c, "fac_fh1", "Fhir Synthetic", 40);
        var rec = encounters.record(c, enc(p.id(), null, false, null, List.of()), "fhir-enc-1");
        var bundle = encounters.fhirBundle(c, rec.encounter().id(), null);
        assertThat(bundle.get("resourceType")).isEqualTo("Bundle");
        assertThat(bundle.get("id")).isEqualTo("bundle-" + rec.encounter().id());
        var entries = (List<Map<String, Object>>) bundle.get("entry");
        assertThat(entries).extracting(e -> ((Map<String, Object>) e.get("resource")).get("resourceType")).containsExactly("Patient", "Encounter", "Condition");
        var patientOnly = encounters.fhirBundle(c, null, p.id());
        assertThat((List<?>) patientOnly.get("entry")).hasSize(1);
        assertThat((String) patientOnly.get("id")).startsWith("bundle-export-");
        // exactly one subject; unknown ids are 404 (no demo fallback to the first record)
        assertThatThrownBy(() -> encounters.fhirBundle(c, null, null)).isInstanceOfSatisfying(OutpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        assertThatThrownBy(() -> encounters.fhirBundle(c, rec.encounter().id(), p.id())).isInstanceOfSatisfying(OutpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        assertThatThrownBy(() -> encounters.fhirBundle(c, "nope", null)).isInstanceOfSatisfying(OutpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.NOT_FOUND));
        assertThatThrownBy(() -> encounters.fhirBundle(c, null, "nope")).isInstanceOfSatisfying(OutpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.NOT_FOUND));
        // facility scope and roles
        assertThatThrownBy(() -> encounters.fhirBundle(ctx("ten_fhir1", "clinician", "fac_other"), rec.encounter().id(), null)).isInstanceOfSatisfying(OutpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FACILITY_FORBIDDEN));
        assertThatThrownBy(() -> encounters.fhirBundle(ctx("ten_fhir1", "clinician", "fac_other"), null, p.id())).isInstanceOfSatisfying(OutpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FACILITY_FORBIDDEN));
        assertThatThrownBy(() -> encounters.fhirBundle(ctx("ten_fhir1", "patient", "*"), rec.encounter().id(), null)).isInstanceOfSatisfying(OutpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        // tenant isolation
        assertThatThrownBy(() -> encounters.fhirBundle(ctx("ten_fhir2", "clinician", "*"), rec.encounter().id(), null)).isInstanceOfSatisfying(OutpatientException.class, e -> assertThat(e.kind()).isEqualTo(Kind.NOT_FOUND));
        // read-only: no outbox event for the export
        assertThat(count(c, "select count(*) from platform.outbox_events where event_type like '%fhir%'")).isZero();
    }
}
