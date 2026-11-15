package com.opeshealth.inpatient_acute;

import static com.opeshealth.ClinicalRecordsDb.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.ClinicalRecordsDb;
import com.opeshealth.inpatient_acute.api.theatre.TheatreCasesController;
import com.opeshealth.inpatient_acute.api.theatre.TheatreFormRecordsController;
import com.opeshealth.inpatient_acute.application.theatre.TheatreRecords;
import com.opeshealth.inpatient_acute.infrastructure.OutboxInpatientEvents;
import com.opeshealth.inpatient_acute.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.records.ClinicalRecordException;
import com.opeshealth.platform.application.records.ClinicalRecordException.Kind;
import com.opeshealth.platform.application.records.ClinicalRecordService;
import com.opeshealth.platform.application.records.ClinicalRecordService.CreateInput;
import com.opeshealth.platform.application.records.ClinicalRecordService.TransitionInput;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** Module 22 theatre cases and forms (D516) on real PostgreSQL as the NOBYPASSRLS app role. */
class TheatreRecordsTest {
    private static ClinicalRecordsDb db;
    private static ClinicalRecordService forms;
    private static ClinicalRecordService cases;
    private static MockMvc mvc;
    private static final List<String> AUDIT = new ArrayList<>();

    @BeforeAll
    static void start() throws Exception {
        db = new ClinicalRecordsDb("ten_th", "api.theatre");
        var dir = new PatientAccessPatientDirectory(db.patients);
        var ev = new OutboxInpatientEvents(db.app);
        forms = db.service(TheatreRecords.FORM_RECORDS, dir::find, ev::publish);
        cases = db.service(TheatreRecords.CASES, dir::find, ev::publish).withAudit((ctx, f, action, id, details) -> AUDIT.add(action + ":" + id));
        mvc = ClinicalRecordsDb.mvc(new TheatreFormRecordsController(forms, db.flags), new TheatreCasesController(cases, db.flags));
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
    void caseMovesForwardOneStepAtATimeAndEndsWithWardOrHome() {
        var c = ctx("ten_th2", "clinician", "f1");
        var p = db.patient("ten_th2", "f1", "Surgical Synthetic");
        var k = cases.create(c, new CreateInput("theatre_case", p.id(), null, null, null, json("{\"procedure\":\"as booked\"}"), null), "c1");
        assertThat(k.status()).isEqualTo("booked");
        assertThat(AUDIT).contains("BOOK_RESOURCE:" + k.id());
        assertThat(kind(() -> cases.transition(c, k.id(), 1, new TransitionInput("operation", null, null)))).isEqualTo(Kind.INVALID);            // no skipping
        var v = k.version();
        for (String s : List.of("pre_op", "safety_checklist", "operation", "pacu")) v = cases.transition(c, k.id(), v, new TransitionInput(s, null, null)).version();
        long fv = v;
        assertThat(kind(() -> cases.transition(c, k.id(), fv, new TransitionInput("transferred", null, null)))).isEqualTo(Kind.INVALID);          // outcome required
        assertThat(kind(() -> cases.transition(c, k.id(), fv, new TransitionInput("transferred", "icu_auto", null)))).isEqualTo(Kind.INVALID);    // only listed outcomes
        assertThat(kind(() -> cases.transition(c, k.id(), fv - 1, new TransitionInput("transferred", "home", null)))).isEqualTo(Kind.VERSION_CONFLICT);
        var done = cases.transition(c, k.id(), fv, new TransitionInput("transferred", "home", null));
        assertThat(done.outcome()).isEqualTo("home");
        assertThat(done.outcomeAt()).isNotNull();
        assertThat(kind(() -> cases.transition(c, k.id(), done.version(), new TransitionInput("booked", null, null)))).isEqualTo(Kind.INVALID);  // final
        assertThat(db.count(c, "select count(*) from platform.outbox_events where event_type = 'inpatient_acute.theatre_case.transitioned'")).isEqualTo(5);
        assertThat(cases.list(c, null, null, "transferred", null, 10).items()).hasSize(1);
        assertThat(kind(() -> forms.transition(c, k.id(), 1, new TransitionInput("x", null, null)))).isEqualTo(Kind.NOT_FOUND);                   // forms have no workflow
    }

    @Test
    void formsAreIdempotentRoleCheckedAndRlsIsolated() {
        var c = ctx("ten_th3", "clinician", "f1");
        var p = db.patient("ten_th3", "f1", "Count Sheet Synthetic");
        var in = new CreateInput("intraop_nursing_count_sheet", p.id(), null, null, null, json("{\"counts\":\"as counted\"}"), null);
        var r = forms.create(c, in, "f1");
        assertThat(forms.create(c, in, "f1").id()).isEqualTo(r.id());
        assertThat(kind(() -> forms.create(ctx("ten_th3", "admin", "*"), in, "f2"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(kind(() -> forms.create(c, new CreateInput("aldrete_auto_score", p.id(), null, null, null, null, null), "f3"))).isEqualTo(Kind.INVALID);
        var other = ctx("ten_th4", "clinician", "*");
        assertThat(forms.list(other, null, null, null, null, 10).items()).isEmpty();
        assertThat(kind(() -> forms.get(other, r.id()))).isEqualTo(Kind.NOT_FOUND);
        assertThat(db.tx.execute(other, () -> db.app.update("update inpatient_acute.theatre_case set status = 'pacu'"))).isZero();
        assertThatThrownBy(() -> db.tx.execute(c, () -> db.app.update("delete from inpatient_acute.theatre_form_record"))).isInstanceOf(Exception.class);
        cases.create(c, new CreateInput("theatre_case", p.id(), null, null, null, null, null), "c9");
        assertThatThrownBy(() -> db.tx.execute(c, () -> db.app.update("update inpatient_acute.theatre_case set status = 'bogus'"))).isInstanceOf(Exception.class);   // DB checks the listed states
    }

    @Test
    void httpTransitionNeedsFlagRoleAndIfMatch() throws Exception {
        String base = "/api/v1/inpatient-acute/theatre/cases";
        var p = db.patient("ten_th1", "f1", "Http Surgical");
        as("ten_th1", "clinician", "*");
        String id = body(mvc.perform(jsonPost(base, "{\"kind\":\"theatre_case\",\"patientId\":\"" + p.id() + "\"}", "h1")).andExpect(status().isCreated())).get("id").asString();
        mvc.perform(post(base + "/" + id + "/transition").contentType(MediaType.APPLICATION_JSON).content("{\"to\":\"pre_op\"}")).andExpect(status().isBadRequest());
        mvc.perform(post(base + "/" + id + "/transition").header("If-Match", "1").contentType(MediaType.APPLICATION_JSON).content("{\"to\":\"pre_op\"}")).andExpect(status().isOk());
        as("ten_th1", "admin", "*");
        mvc.perform(post(base + "/" + id + "/transition").header("If-Match", "2").contentType(MediaType.APPLICATION_JSON).content("garbage")).andExpect(status().isForbidden());
        mvc.perform(get(base + "/" + id)).andExpect(status().isOk());
        as("ten_th5", "clinician", "*");
        mvc.perform(get(base)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/inpatient-acute/theatre/form-records")).andExpect(status().isNotFound());
    }
}
