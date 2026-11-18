package com.opeshealth.inpatient_acute;

import static com.opeshealth.ClinicalRecordsDb.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.ClinicalRecordsDb;
import com.opeshealth.inpatient_acute.api.criticalcare.CriticalCareFormRecordsController;
import com.opeshealth.inpatient_acute.application.criticalcare.CriticalCareRecords;
import com.opeshealth.inpatient_acute.infrastructure.OutboxInpatientEvents;
import com.opeshealth.inpatient_acute.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.records.ClinicalRecordException;
import com.opeshealth.platform.application.records.ClinicalRecordException.Kind;
import com.opeshealth.platform.application.records.ClinicalRecordService;
import com.opeshealth.platform.application.records.ClinicalRecordService.CreateInput;
import com.opeshealth.platform.application.records.ClinicalRecordService.UpdateInput;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** Module 21 records (G1, BUILDING) on real PostgreSQL as the NOBYPASSRLS app role. */
class CriticalCareRecordsTest {
    private static final String KIND = "sofa_apache_score_sheet";
    private static ClinicalRecordsDb db;
    private static ClinicalRecordService svc;
    private static MockMvc mvc;

    @BeforeAll
    static void start() throws Exception {
        db = new ClinicalRecordsDb("ten_21x", "api.inpatient_acute");
        var dir = new PatientAccessPatientDirectory(db.patients);
        svc = db.service(CriticalCareRecords.FORM_RECORDS, dir::find, new OutboxInpatientEvents(db.app)::publish);
        mvc = ClinicalRecordsDb.mvc(new CriticalCareFormRecordsController(svc, db.flags));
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
    void createIsIdempotentEmitsAnIdsOnlyEventAndValidatesShapeAndRoles() {
        var c = ctx("ten_21x2", "clinician", "f1");
        var p = db.patient("ten_21x2", "f1", "Synthetic Patient");
        var in = new CreateInput(KIND, p.id(), null, null, null, json("{\"entry\":\"as recorded\"}"), "synthetic note");
        var r = svc.create(c, in, "k1");
        assertThat(r.status()).isNull();
        assertThat(svc.create(c, in, "k1").id()).isEqualTo(r.id());
        assertThat(db.count(c, "select count(*) from inpatient_acute.critical_care_form_record")).isEqualTo(1);
        String payload = db.tx.execute(c, () -> db.app.queryForObject("select payload::text from platform.outbox_events where event_type = 'inpatient_acute.critical_care_form_record.created'", String.class));
        assertThat(payload).contains(r.id()).doesNotContain("as recorded").doesNotContain("synthetic note");
        assertThat(kind(() -> svc.create(c, new CreateInput("sedation_delirium_chart", p.id(), null, null, null, null, null), "k1"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(kind(() -> svc.create(c, new CreateInput("auto_score", p.id(), null, null, null, null, null), "k2"))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> svc.create(c, new CreateInput(KIND, p.id(), null, null, null, json("[1]"), null), "k3"))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> svc.create(c, new CreateInput(KIND, "ghost", null, null, null, null, null), "k4"))).isEqualTo(Kind.NOT_FOUND);
        assertThat(kind(() -> svc.create(ctx("ten_21x2", "admin", "f1"), in, "k5"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(kind(() -> svc.list(ctx("ten_21x2", "patient", "f1"), null, null, null, null, 10))).isEqualTo(Kind.FORBIDDEN);
        assertThat(svc.list(c, KIND, p.id(), null, null, 10).items()).hasSize(1);
    }

    @Test
    void rlsIsolatesFacilityScopeAppliesUpdatesNeedTheVersionAndRecordsAreNeverDeleted() {
        var c = ctx("ten_21x3", "clinician", "f1");
        var p = db.patient("ten_21x3", "f1", "Synthetic Two");
        var r = svc.create(c, new CreateInput(KIND, p.id(), null, null, null, json("{}"), null), "k");
        var other = ctx("ten_21x4", "clinician", "*");
        assertThat(svc.list(other, null, null, null, null, 10).items()).isEmpty();
        assertThat(kind(() -> svc.get(other, r.id()))).isEqualTo(Kind.NOT_FOUND);
        var f2 = ctx("ten_21x3", "clinician", "f2");
        assertThat(svc.list(f2, null, null, null, null, 10).items()).isEmpty();
        assertThat(kind(() -> svc.get(f2, r.id()))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(svc.update(c, r.id(), 1, new UpdateInput(null, json("{\"v\":\"2\"}"), "note")).version()).isEqualTo(2);
        assertThat(kind(() -> svc.update(c, r.id(), 1, new UpdateInput(null, null, "stale")))).isEqualTo(Kind.VERSION_CONFLICT);
        assertThatThrownBy(() -> db.tx.execute(other, () -> db.app.update("insert into inpatient_acute.critical_care_form_record (tenant_id, id, patient_id, kind, recorded_by_actor, recorded_at, updated_by_actor, updated_at) values ('ten_21x3','x','p','sofa_apache_score_sheet','a',now(),'a',now())"))).isInstanceOf(Exception.class);
        assertThat(db.tx.execute(other, () -> db.app.update("update inpatient_acute.critical_care_form_record set notes = 'hijack'"))).isZero();
        assertThatThrownBy(() -> db.tx.execute(c, () -> db.app.update("delete from inpatient_acute.critical_care_form_record"))).isInstanceOf(Exception.class);
    }

    @Test
    void httpGateFlagThenRoleThenBodyThenIdempotencyKeyAndIfMatch() throws Exception {
        String base = "/api/v1/inpatient-acute/critical-care/form-records";
        var p = db.patient("ten_21x1", "f1", "Synthetic Http");
        as("ten_21x1", "admin", "*");
        mvc.perform(jsonPost(base, "{\"kind\":42}", null)).andExpect(status().isForbidden());
        as("ten_21x1", "clinician", "*");
        mvc.perform(jsonPost(base, "{\"kind\":\"" + KIND + "\",\"patientId\":\"" + p.id() + "\"}", null)).andExpect(status().isBadRequest());
        var created = body(mvc.perform(jsonPost(base, "{\"kind\":\"" + KIND + "\",\"patientId\":\"" + p.id() + "\",\"answers\":{\"a\":\"as entered\"}}", "h1")).andExpect(status().isCreated()));
        String id = created.get("id").asString();
        mvc.perform(put(base + "/" + id).contentType(MediaType.APPLICATION_JSON).content("{\"notes\":\"n\"}")).andExpect(status().isBadRequest());
        mvc.perform(put(base + "/" + id).header("If-Match", "1").contentType(MediaType.APPLICATION_JSON).content("{\"notes\":\"n\"}")).andExpect(status().isOk());
        mvc.perform(put(base + "/" + id).header("If-Match", "1").contentType(MediaType.APPLICATION_JSON).content("{\"notes\":\"n\"}")).andExpect(status().isPreconditionFailed());
        mvc.perform(get(base).param("kind", KIND)).andExpect(status().isOk());
        as("ten_21x5", "clinician", "*");
        mvc.perform(get(base)).andExpect(status().isNotFound());
    }
}
