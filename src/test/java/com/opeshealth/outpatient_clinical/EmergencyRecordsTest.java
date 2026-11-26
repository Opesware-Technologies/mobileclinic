package com.opeshealth.outpatient_clinical;

import static com.opeshealth.ClinicalRecordsDb.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.ClinicalRecordsDb;
import com.opeshealth.outpatient_clinical.api.emergency.EmergencyFormRecordsController;
import com.opeshealth.outpatient_clinical.api.emergency.EmergencyVisitsController;
import com.opeshealth.outpatient_clinical.application.emergency.EmergencyRecords;
import com.opeshealth.outpatient_clinical.infrastructure.OutboxOutpatientEvents;
import com.opeshealth.outpatient_clinical.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.records.ClinicalRecordException;
import com.opeshealth.platform.application.records.ClinicalRecordException.Kind;
import com.opeshealth.platform.application.records.ClinicalRecordService;
import com.opeshealth.platform.application.records.ClinicalRecordService.CreateInput;
import com.opeshealth.platform.application.records.ClinicalRecord;
import com.opeshealth.platform.application.records.ClinicalRecordService.TransitionInput;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** Module 20 emergency department visits and forms (D517) on real PostgreSQL as the NOBYPASSRLS app role. Triage scoring is module 5's, not re-done here. */
class EmergencyRecordsTest {
    private static ClinicalRecordsDb db;
    private static ClinicalRecordService forms;
    private static ClinicalRecordService visits;
    private static MockMvc mvc;
    private static final List<String> AUDIT = new ArrayList<>();

    @BeforeAll
    static void start() throws Exception {
        db = new ClinicalRecordsDb("ten_ed", "api.emergency");
        var dir = new PatientAccessPatientDirectory(db.patients);
        var ev = new OutboxOutpatientEvents(db.app);
        forms = db.service(EmergencyRecords.FORM_RECORDS, dir::find, ev::publish);
        visits = db.service(EmergencyRecords.VISITS, dir::find, ev::publish).withAudit((ctx, f, action, id, details) -> AUDIT.add(action + ":" + id));
        mvc = ClinicalRecordsDb.mvc(new EmergencyFormRecordsController(forms, db.flags), new EmergencyVisitsController(visits, db.flags));
    }

    @AfterAll
    static void stop() throws Exception { db.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static Kind kind(Runnable r) {
        try { r.run(); } catch (ClinicalRecordException e) { return e.kind(); }
        throw new AssertionError("no ClinicalRecordException");
    }

    @Test
    void visitRunsArrivalToDispositionWithTheRecordedTime() {
        var c = ctx("ten_ed2", "clinician", "f1");
        var p = db.patient("ten_ed2", "f1", "Unidentified Synthetic");
        var v = visits.create(c, new CreateInput("emergency_visit", p.id(), null, null, null, json("{\"arrivalMode\":\"as reported\"}"), null), "v1");
        assertThat(v.status()).isEqualTo("arrival");
        assertThat(AUDIT).contains("CREATE_ENCOUNTER:" + v.id());
        assertThat(visits.create(c, new CreateInput("emergency_visit", p.id(), null, null, null, json("{\"arrivalMode\":\"as reported\"}"), null), "v1").id()).isEqualTo(v.id());
        assertThat(kind(() -> visits.transition(c, v.id(), 1, new TransitionInput("treatment", null, null)))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> visits.transition(c, v.id(), 1, new TransitionInput("triage", "admit", null)))).isEqualTo(Kind.INVALID);       // outcome only at disposition
        long ver = v.version();
        for (String s : List.of("triage", "bay", "treatment")) ver = visits.transition(c, v.id(), ver, new TransitionInput(s, null, null)).version();
        long fv = ver;
        assertThat(kind(() -> visits.transition(c, v.id(), fv, new TransitionInput("disposition", "home_auto", null)))).isEqualTo(Kind.INVALID);
        Instant when = Instant.parse("2026-11-14T10:15:30Z");
        var d = visits.transition(c, v.id(), fv, new TransitionInput("disposition", "death", when));
        assertThat(d.outcome()).isEqualTo("death");
        assertThat(d.outcomeAt()).isEqualTo(when);
        assertThat(visits.get(c, v.id()).outcomeAt()).isEqualTo(when);
        String payload = db.tx.execute(c, () -> db.app.queryForObject("select payload::text from platform.outbox_events where event_type = 'outpatient_clinical.emergency_visit.transitioned' and payload->>'status' = 'disposition'", String.class));
        assertThat(payload).contains("death").doesNotContain("as reported");
        assertThat(kind(() -> visits.create(ctx("ten_ed2", "admin", "*"), new CreateInput("emergency_visit", p.id(), null, null, null, null, null), "v2"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(kind(() -> forms.create(c, new CreateInput("triage_acuity_assessment", p.id(), null, null, null, null, null), "t1"))).isEqualTo(Kind.INVALID);   // triage is module 5
    }

    @Test
    void codeRecordsAreTenantAndFacilityIsolated() {
        var c = ctx("ten_ed3", "clinician", "f1");
        var p = db.patient("ten_ed3", "f1", "Code Synthetic");
        var r = forms.create(c, new CreateInput("code_blue_cpr_record", p.id(), null, null, null, json("{\"events\":[\"as charted\"]}"), null), "c1");
        var other = ctx("ten_ed4", "clinician", "*");
        assertThat(forms.list(other, null, null, null, null, 10).items()).isEmpty();
        assertThat(kind(() -> forms.get(other, r.id()))).isEqualTo(Kind.NOT_FOUND);
        assertThat(kind(() -> forms.get(ctx("ten_ed3", "clinician", "f2"), r.id()))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(forms.list(c, "code_blue_cpr_record", p.id(), null, null, 10).items()).hasSize(1);
        assertThat(kind(() -> forms.list(c, null, null, "arrival", null, 10))).isEqualTo(Kind.INVALID);                                        // forms have no status
        assertThatThrownBy(() -> db.tx.execute(other, () -> db.app.update("insert into outpatient_clinical.emergency_visit (tenant_id, id, patient_id, kind, status, recorded_by_actor, recorded_at, updated_by_actor, updated_at) values ('ten_ed3','x','p','emergency_visit','arrival','a',now(),'a',now())"))).isInstanceOf(Exception.class);
        assertThat(db.tx.execute(other, () -> db.app.update("update outpatient_clinical.emergency_form_record set notes = 'x'"))).isZero();
        assertThatThrownBy(() -> db.tx.execute(c, () -> db.app.update("delete from outpatient_clinical.emergency_form_record"))).isInstanceOf(Exception.class);
    }

    @Test
    void httpFlagRoleAndPaging() throws Exception {
        String base = "/api/v1/outpatient-clinical/emergency/visits";
        var p = db.patient("ten_ed1", "f1", "Http ED");
        as("ten_ed1", "admin", "*");
        mvc.perform(jsonPost(base, "[]", "k0")).andExpect(status().isForbidden());
        as("ten_ed1", "clinician", "*");
        for (int i = 0; i < 3; i++) mvc.perform(jsonPost(base, "{\"kind\":\"emergency_visit\",\"patientId\":\"" + p.id() + "\"}", "k" + i)).andExpect(status().isCreated());
        var page = body(mvc.perform(get(base).param("limit", "2")).andExpect(status().isOk()));
        assertThat(page.get("items")).hasSize(2);
        var rest = body(mvc.perform(get(base).param("limit", "2").param("cursor", page.get("nextCursor").asString())).andExpect(status().isOk()));
        assertThat(rest.get("items")).hasSize(1);
        String id = rest.get("items").get(0).get("id").asString();
        mvc.perform(post(base + "/" + id + "/transition").header("If-Match", "1").contentType(MediaType.APPLICATION_JSON).content("{\"to\":\"triage\",\"outcomeAt\":\"yesterday\"}")).andExpect(status().isBadRequest());
        mvc.perform(post(base + "/" + id + "/transition").header("If-Match", "1").contentType(MediaType.APPLICATION_JSON).content("{\"to\":\"triage\"}")).andExpect(status().isOk());
        mvc.perform(get(base).param("status", "triage")).andExpect(status().isOk());
        as("ten_ed5", "clinician", "*");
        mvc.perform(get(base)).andExpect(status().isNotFound());
        mvc.perform(jsonPost("/api/v1/outpatient-clinical/emergency/form-records", "{}", "x")).andExpect(status().isNotFound());
    }

    /** Nurse audit: the triage nurse reads the ED tracking board (list and one visit) but never opens or moves a visit, and the ED forms stay closed to it. */
    @Test
    void aTriageNurseReadsTheEdBoardButCannotOpenOrMoveAVisit() {
        var c = ctx("ten_ed6", "clinician", "f1");
        var nurse = ctx("ten_ed6", "triage_nurse", "f1");
        var p = db.patient("ten_ed6", "f1", "Synthetic ED Patient");
        var v = visits.create(c, new CreateInput("emergency_visit", p.id(), null, null, null, null, null), "nv1");
        assertThat(visits.list(nurse, null, null, null, null, 10).items()).extracting(ClinicalRecord::id).containsExactly(v.id());
        assertThat(visits.get(nurse, v.id()).status()).isEqualTo("arrival");
        assertThat(kind(() -> visits.create(nurse, new CreateInput("emergency_visit", p.id(), null, null, null, null, null), "nv2"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(kind(() -> visits.transition(nurse, v.id(), v.version(), new TransitionInput("triage", null, null)))).isEqualTo(Kind.FORBIDDEN);
        assertThat(kind(() -> forms.list(nurse, null, null, null, null, 10))).isEqualTo(Kind.FORBIDDEN);
        assertThat(visits.get(c, v.id()).status()).isEqualTo("arrival");
    }
}
