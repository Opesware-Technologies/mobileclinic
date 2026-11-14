package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.diagnostics.application.LabService;
import com.opeshealth.diagnostics.application.RadiologyService;
import com.opeshealth.diagnostics.infrastructure.JdbcDiagnosticsRepository;
import com.opeshealth.diagnostics.infrastructure.OutboxDiagnosticsEvents;
import com.opeshealth.diagnostics.infrastructure.sync.DiagnosticsSyncHandlers;
import com.opeshealth.hospital_operations.application.OperationsService;
import com.opeshealth.hospital_operations.domain.Operations;
import com.opeshealth.hospital_operations.infrastructure.JdbcOperationsRepository;
import com.opeshealth.hospital_operations.infrastructure.OutboxOperationsEvents;
import com.opeshealth.hospital_operations.infrastructure.sync.OperationsSyncHandlers;
import com.opeshealth.inpatient_acute.application.InpatientService;
import com.opeshealth.inpatient_acute.domain.Inpatient;
import com.opeshealth.inpatient_acute.infrastructure.JdbcInpatientRepository;
import com.opeshealth.inpatient_acute.infrastructure.OutboxInpatientEvents;
import com.opeshealth.inpatient_acute.infrastructure.sync.InpatientSyncHandlers;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.application.EntitySyncHandler;
import com.opeshealth.platform.application.SyncService;
import com.opeshealth.platform.application.SyncService.Change;
import com.opeshealth.platform.application.SyncService.Result;
import com.opeshealth.platform.application.SyncService.Status;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.CallerTransaction;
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
import tools.jackson.databind.json.JsonMapper;

/**
 * Offline sync handlers for lab orders, radiology orders, inpatient nursing notes and resource bookings: platform SyncService + the real handlers (joined to the
 * batch transaction) on PostgreSQL as the NOBYPASSRLS role. Create-only / append-only, idempotent through the opId AND the record id, deletes refused, one bad
 * change never aborts the batch, server-owned fields ignored, tenant isolation.
 */
class DiagnosticsInpatientOperationsSyncTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static InpatientService inpatient;
    private static OperationsService operations;
    private static SyncService sync;
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(DiagnosticsInpatientOperationsSyncTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE ds_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_d' || g, 'D' || g FROM generate_series(1, 10) g");
            // module flags ON for ten_d1..ten_d9 (D160: the handlers now enforce them); ten_d10 keeps every flag OFF
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) SELECT 'ten_d' || g, f, true FROM generate_series(1, 9) g, "
                    + "unnest(array['api.diagnostics','api.inpatient_acute','api.hospital_operations']) f");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("ds_login", "postgres"), "ds_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        var idem = new JdbcIdempotencyKeys(app);
        var joined = new CallerTransaction();
        var mapper = JsonMapper.builder().build();
        var flags = new com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags(joined, app);

        var dRepo = new JdbcDiagnosticsRepository(app);
        var dDir = new com.opeshealth.diagnostics.infrastructure.PatientAccessPatientDirectory(patients);
        var dEvents = new OutboxDiagnosticsEvents(app);
        var iRepo = new JdbcInpatientRepository(app);
        var iDir = new com.opeshealth.inpatient_acute.infrastructure.PatientAccessPatientDirectory(patients);
        var iEvents = new OutboxInpatientEvents(app);
        inpatient = new InpatientService(tx, iRepo, iDir, iEvents, idem, CLOCK);
        var oRepo = new JdbcOperationsRepository(app);
        var oDir = new com.opeshealth.hospital_operations.infrastructure.PatientAccessPatientDirectory(patients);
        var oEvents = new OutboxOperationsEvents(app);
        operations = new OperationsService(tx, oRepo, oDir, oEvents, idem, CLOCK);

        List<EntitySyncHandler> handlers = new ArrayList<>();
        handlers.addAll(DiagnosticsSyncHandlers.of(new LabService(joined, dRepo, dDir, dEvents, idem, CLOCK, 81), new RadiologyService(joined, dRepo, dDir, dEvents, idem, CLOCK, 41), mapper, flags));
        handlers.addAll(InpatientSyncHandlers.of(new InpatientService(joined, iRepo, iDir, iEvents, idem, CLOCK), mapper, flags));
        handlers.addAll(OperationsSyncHandlers.of(new OperationsService(joined, oRepo, oDir, oEvents, idem, CLOCK), mapper, flags));
        sync = new SyncService(tx, app, SyncService.DEFAULT_REVIEW_ENTITIES, 100, handlers);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role) { return new TenantContext(tenant, Set.of("*"), "dev-" + role, Set.of(role), false); }

    private static String patient(String tenant) {
        return patients.register(ctx(tenant, "admin"), "fac_d", new Patient(null, null, null, null, "Sync Patient", 35, Patient.Gender.FEMALE, "+237600000081", "V", null, null, null, null, List.of(), List.of(), null, null, 0)).id();
    }

    private static Change ch(String op, String entity, String id, String action, String payload) { return new Change(op, entity, id, "fac_d", 0, action, payload); }

    private static int count(TenantContext c, String sql, Object... a) { return tx.execute(c, () -> app.queryForObject(sql, Integer.class, a)); }

    private static Status status(TenantContext c, Change ch) { return sync.push(c, List.of(ch)).get(0).status(); }

    // ---- lab orders ----------------------------------------------------------------------------------------------------
    private static String labJson(String pid, String test) {
        return "{\"patientId\":\"" + pid + "\",\"testCategory\":\"hematology\",\"testName\":\"" + test + "\",\"specimenType\":\"blood\",\"urgency\":\"routine\",\"clinicalIndication\":\"fever\","
                + "\"id\":\"client-chosen\",\"accessionNumber\":\"LAB-FORGED\",\"status\":\"completed\",\"requestedAt\":\"1999-01-01T00:00:00Z\"}";
    }

    @Test
    void labOrdersAreCreateOnlyIdempotentAndServerOwnedFieldsAreIgnored() {
        var c = ctx("ten_d1", "clinician");
        String pid = patient("ten_d1");
        Change create = ch("op-l1", "lab_order", "dev-lab-1", "UPSERT", labJson(pid, "CBC"));
        assertThat(status(c, create)).isEqualTo(Status.APPLIED);
        assertThat(status(c, create)).isEqualTo(Status.DUPLICATE);                                                          // same opId
        Result replay = sync.push(c, List.of(ch("op-l2", "lab_order", "dev-lab-1", "UPSERT", labJson(pid, "CBC")))).get(0);   // new opId, same record id and content
        assertThat(replay.status()).isIn(Status.APPLIED, Status.CONFLICT);
        assertThat(count(c, "select count(*) from diagnostics.lab_order")).isEqualTo(1);                                    // never a second order
        assertThat(count(c, "select count(*) from diagnostics.lab_order where accession_number <> 'LAB-FORGED' and status = 'pending' and id <> 'client-chosen' and requested_at > '2000-01-01'")).isEqualTo(1);
        // same record id with DIFFERENT content is refused and writes nothing
        assertThat(status(c, ch("op-l3", "lab_order", "dev-lab-1", "UPSERT", labJson(pid, "Malaria RDT")))).isIn(Status.REJECTED, Status.CONFLICT);
        assertThat(count(c, "select count(*) from diagnostics.lab_order")).isEqualTo(1);
        // refusals do not abort the batch: bad vocabulary, unknown patient, junk json, delete
        List<Result> rs = sync.push(c, List.of(
                ch("op-l4", "lab_order", "dev-lab-bad", "UPSERT", labJson(pid, "X").replace("hematology", "astrology")),
                ch("op-l5", "lab_order", "dev-lab-ghost", "UPSERT", labJson("ghost", "X")),
                ch("op-l6", "lab_order", "dev-lab-junk", "UPSERT", "{not json"),
                ch("op-l7", "lab_order", "dev-lab-del", "DELETE", "{}"),
                ch("op-l8", "lab_order", "dev-lab-2", "UPSERT", labJson(pid, "Urea"))));
        assertThat(rs.stream().map(Result::status).toList()).containsExactly(Status.REJECTED, Status.REJECTED, Status.REJECTED, Status.REJECTED, Status.APPLIED);
        assertThat(rs.get(3).detail()).contains("cannot be deleted");
        assertThat(count(c, "select count(*) from diagnostics.lab_order")).isEqualTo(2);
        assertThat(status(c, ch("op-l7b", "lab_order", "dev-lab-1", "DELETE", "{}"))).isIn(Status.REJECTED, Status.CONFLICT);   // an existing order cannot be deleted either
        assertThat(count(c, "select count(*) from diagnostics.lab_order")).isEqualTo(2);
        // role: only clinicians order; tenant isolation
        assertThat(status(ctx("ten_d1", "admin"), ch("op-l9", "lab_order", "dev-lab-3", "UPSERT", labJson(pid, "Glucose")))).isEqualTo(Status.REJECTED);
        assertThat(count(ctx("ten_d2", "clinician"), "select count(*) from diagnostics.lab_order")).isZero();
        assertThat(status(ctx("ten_d2", "clinician"), ch("op-l10", "lab_order", "dev-lab-4", "UPSERT", labJson(pid, "Glucose")))).isEqualTo(Status.REJECTED);   // the patient does not exist for that tenant
    }

    // ---- radiology -----------------------------------------------------------------------------------------------------
    @Test
    void radiologyOrdersAreCreateOnlyAndIdempotent() {
        var c = ctx("ten_d3", "clinician");
        String pid = patient("ten_d3");
        String json = "{\"patientId\":\"" + pid + "\",\"studyType\":\"xray\",\"bodyPart\":\"Chest\",\"status\":\"completed\",\"findings\":\"forged\"}";
        assertThat(status(c, ch("op-r1", "radiology_study", "dev-rad-1", "UPSERT", json))).isEqualTo(Status.APPLIED);
        assertThat(status(c, ch("op-r1", "radiology_study", "dev-rad-1", "UPSERT", json))).isEqualTo(Status.DUPLICATE);
        sync.push(c, List.of(ch("op-r2", "radiology_study", "dev-rad-1", "UPSERT", json)));
        assertThat(count(c, "select count(*) from diagnostics.radiology_study")).isEqualTo(1);
        assertThat(count(c, "select count(*) from diagnostics.radiology_study where status = 'ordered' and findings is null")).isEqualTo(1);   // cannot be completed through sync
        assertThat(status(c, ch("op-r3", "radiology_study", "dev-rad-2", "UPSERT", json.replace("xray", "pet")))).isEqualTo(Status.REJECTED);
        assertThat(status(c, ch("op-r4", "radiology_study", "dev-rad-del", "DELETE", "{}"))).isEqualTo(Status.REJECTED);
        assertThat(count(c, "select count(*) from diagnostics.radiology_study")).isEqualTo(1);
    }

    // ---- nursing notes -------------------------------------------------------------------------------------------------
    private static String admission(String tenant, String pid) {
        var admin = ctx(tenant, "admin");
        var ward = inpatient.createWard(admin, "fac_d", "Ward A", Inpatient.WardCategory.GENERAL, 2);
        var bed = inpatient.addBed(admin, ward.id(), "BED-01");
        return inpatient.admit(admin, new InpatientService.AdmitInput(pid, bed.id(), ward.id(), "Malaria", null), "adm-" + tenant).id();
    }

    @Test
    void nursingNotesAreAppendOnlyAndNeverDuplicated() {
        var c = ctx("ten_d4", "clinician");
        String pid = patient("ten_d4");
        String adm = admission("ten_d4", pid);
        String note = "{\"admissionId\":\"" + adm + "\",\"nurseName\":\"Nurse N\",\"vitals\":{\"heartRate\":80},\"observation\":\"Resting\",\"interventions\":\"Fluids\",\"id\":\"forged\",\"noted_at\":\"1999-01-01\"}";
        assertThat(status(c, ch("op-n1", "nursing_note", "dev-note-1", "UPSERT", note))).isEqualTo(Status.APPLIED);
        assertThat(status(c, ch("op-n1", "nursing_note", "dev-note-1", "UPSERT", note))).isEqualTo(Status.DUPLICATE);
        sync.push(c, List.of(ch("op-n2", "nursing_note", "dev-note-1", "UPSERT", note)));                                    // retry under a new opId: still one note
        assertThat(count(c, "select count(*) from inpatient_acute.nursing_note")).isEqualTo(1);
        assertThat(count(c, "select count(*) from inpatient_acute.nursing_note where id <> 'forged' and noted_at > '2000-01-01' and recorded_by_actor = 'dev-clinician'")).isEqualTo(1);
        // an "edit" under the same record id is refused (append-only); a new record id appends
        assertThat(status(c, ch("op-n3", "nursing_note", "dev-note-1", "UPSERT", note.replace("Resting", "Edited")))).isIn(Status.REJECTED, Status.CONFLICT);
        assertThat(count(c, "select count(*) from inpatient_acute.nursing_note where observation = 'Edited'")).isZero();
        assertThat(status(c, ch("op-n4", "nursing_note", "dev-note-2", "UPSERT", note.replace("Resting", "Second")))).isEqualTo(Status.APPLIED);
        assertThat(count(c, "select count(*) from inpatient_acute.nursing_note")).isEqualTo(2);
        // refusals: delete, no admission id, unknown admission, blank observation
        assertThat(status(c, ch("op-n5", "nursing_note", "dev-note-del", "DELETE", "{}"))).isEqualTo(Status.REJECTED);
        assertThat(status(c, ch("op-n6", "nursing_note", "dev-note-3", "UPSERT", note.replace(adm, ""))) ).isEqualTo(Status.REJECTED);
        assertThat(status(c, ch("op-n7", "nursing_note", "dev-note-4", "UPSERT", note.replace(adm, "no-such")))).isEqualTo(Status.REJECTED);
        assertThat(status(c, ch("op-n8", "nursing_note", "dev-note-5", "UPSERT", note.replace("Resting", " ")))).isEqualTo(Status.REJECTED);
        assertThat(count(c, "select count(*) from inpatient_acute.nursing_note")).isEqualTo(2);
        // tenant isolation: another tenant cannot add a note to this admission
        assertThat(status(ctx("ten_d5", "clinician"), ch("op-n9", "nursing_note", "dev-note-6", "UPSERT", note))).isEqualTo(Status.REJECTED);
        assertThat(count(ctx("ten_d5", "clinician"), "select count(*) from inpatient_acute.nursing_note")).isZero();
        // the notes table has no UPDATE/DELETE path for the app role at all
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> tx.execute(c, () -> app.update("delete from inpatient_acute.nursing_note"))).isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    // ---- bookings --------------------------------------------------------------------------------------------------------
    @Test
    void bookingsAreCreateOnlyTheServerRefusesOverlapsAndDeleteIsRefused() {
        var admin = ctx("ten_d6", "admin");
        var c = ctx("ten_d6", "clinician");
        String resource = operations.createResource(admin, new OperationsService.ResourceInput("fac_d", "Theatre 1", Operations.Category.ROOM, null, null, null), "res-1").id();
        String b1 = "{\"resourceId\":\"" + resource + "\",\"purpose\":\"Surgery\",\"startTime\":\"2030-01-01T08:00:00Z\",\"endTime\":\"2030-01-01T10:00:00Z\",\"status\":\"cancelled\",\"bookedBy\":\"forged\"}";
        assertThat(status(c, ch("op-b1", "resource_booking", "dev-book-1", "UPSERT", b1))).isEqualTo(Status.APPLIED);
        assertThat(status(c, ch("op-b1", "resource_booking", "dev-book-1", "UPSERT", b1))).isEqualTo(Status.DUPLICATE);
        sync.push(c, List.of(ch("op-b2", "resource_booking", "dev-book-1", "UPSERT", b1)));
        assertThat(count(c, "select count(*) from hospital_operations.booking")).isEqualTo(1);
        assertThat(count(c, "select count(*) from hospital_operations.booking where status = 'confirmed' and booked_by_actor <> 'forged'")).isEqualTo(1);
        // an overlapping slot offline is refused by the server with a reason; back-to-back is fine
        List<Result> rs = sync.push(c, List.of(
                ch("op-b3", "resource_booking", "dev-book-2", "UPSERT", b1.replace("08:00", "09:00").replace("10:00", "11:00")),
                ch("op-b4", "resource_booking", "dev-book-3", "UPSERT", b1.replace("08:00", "10:00").replace("10:00:00Z\",\"status", "12:00:00Z\",\"status")),
                ch("op-b5", "resource_booking", "dev-book-4", "UPSERT", b1.replace("2030-01-01T08:00:00Z", "tomorrow")),
                ch("op-b6", "resource_booking", "dev-book-del", "DELETE", "{}")));
        assertThat(rs.stream().map(Result::status).toList()).containsExactly(Status.REJECTED, Status.APPLIED, Status.REJECTED, Status.REJECTED);
        assertThat(rs.get(0).detail()).isNotBlank();
        assertThat(rs.get(3).detail()).contains("cancelled, not deleted");
        assertThat(count(c, "select count(*) from hospital_operations.booking")).isEqualTo(2);
        assertThat(count(ctx("ten_d7", "clinician"), "select count(*) from hospital_operations.booking")).isZero();
        assertThat(status(ctx("ten_d7", "clinician"), ch("op-b7", "resource_booking", "dev-book-5", "UPSERT", b1))).isEqualTo(Status.REJECTED);   // resource is not visible to that tenant
    }

    // ---- D160: module flag OFF => every old handler rejects and writes nothing (intentional behaviour change) ---------------
    @Test
    void flagOffRejectsLabRadiologyNursingNoteAndBooking() {
        var c = ctx("ten_d10", "clinician");
        String pid = patient("ten_d10");
        List<Result> rs = sync.push(c, List.of(
                ch("op-f1", "lab_order", "dev-f-lab", "UPSERT", labJson(pid, "CBC")),
                ch("op-f2", "radiology_study", "dev-f-rad", "UPSERT", "{\"patientId\":\"" + pid + "\",\"studyType\":\"xray\",\"bodyPart\":\"Chest\"}"),
                ch("op-f3", "nursing_note", "dev-f-note", "UPSERT", "{\"admissionId\":\"any\",\"nurseName\":\"N\",\"observation\":\"x\"}"),
                ch("op-f4", "resource_booking", "dev-f-book", "UPSERT", "{\"resourceId\":\"any\",\"purpose\":\"x\",\"startTime\":\"2030-01-01T08:00:00Z\",\"endTime\":\"2030-01-01T09:00:00Z\"}"),
                ch("op-f5", "lab_order", "dev-f-del", "DELETE", "{}")));
        assertThat(rs).allSatisfy(r -> {
            assertThat(r.status()).isEqualTo(Status.REJECTED);
            assertThat(r.detail()).contains("not enabled");
        });
        assertThat(count(c, "select count(*) from diagnostics.lab_order")).isZero();
        assertThat(count(c, "select count(*) from diagnostics.radiology_study")).isZero();
        assertThat(count(c, "select count(*) from platform.sync_records")).isZero();
    }
}
