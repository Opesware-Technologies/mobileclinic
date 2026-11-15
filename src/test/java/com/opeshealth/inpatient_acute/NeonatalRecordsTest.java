package com.opeshealth.inpatient_acute;

import static com.opeshealth.ClinicalRecordsDb.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.ClinicalRecordsDb;
import com.opeshealth.inpatient_acute.api.neonatal.NeonatalFormRecordsController;
import com.opeshealth.inpatient_acute.application.neonatal.NeonatalRecords;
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

/** Module 24 neonatal/paediatric/NICU records (D514) on real PostgreSQL as the NOBYPASSRLS app role. */
class NeonatalRecordsTest {
    private static ClinicalRecordsDb db;
    private static ClinicalRecordService svc;
    private static MockMvc mvc;

    @BeforeAll
    static void start() throws Exception {
        db = new ClinicalRecordsDb("ten_neo", "api.neonatal");
        var dir = new PatientAccessPatientDirectory(db.patients);
        svc = db.service(NeonatalRecords.FORM_RECORDS, dir::find, new OutboxInpatientEvents(db.app)::publish);
        mvc = ClinicalRecordsDb.mvc(new NeonatalFormRecordsController(svc, db.flags));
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
    void createLinksMotherIsIdempotentEmitsAnIdsOnlyEventAndValidatesShape() {
        var c = ctx("ten_neo2", "clinician", "f1");
        var baby = db.patient("ten_neo2", "f1", "Baby Synthetic");
        var mother = db.patient("ten_neo2", "f1", "Mother Synthetic");
        var in = new CreateInput("newborn_assessment_apgar", baby.id(), mother.id(), null, null, json("{\"apgar1\":\"as recorded\"}"), "synthetic");
        var r = svc.create(c, in, "k1");
        assertThat(r.linkedPatientId()).isEqualTo(mother.id());
        assertThat(r.status()).isNull();
        assertThat(svc.create(c, in, "k1").id()).isEqualTo(r.id());
        assertThat(db.count(c, "select count(*) from inpatient_acute.neonatal_form_record")).isEqualTo(1);
        String payload = db.tx.execute(c, () -> db.app.queryForObject("select payload::text from platform.outbox_events where event_type = 'inpatient_acute.neonatal_form_record.created'", String.class));
        assertThat(payload).contains(r.id()).doesNotContain("as recorded").doesNotContain("synthetic");
        assertThat(kind(() -> svc.create(c, new CreateInput("nicu_flow_sheet", baby.id(), null, null, null, null, null), "k1"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(kind(() -> svc.create(c, new CreateInput("apgar_score_auto", baby.id(), null, null, null, null, null), "k2"))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> svc.create(c, new CreateInput("nicu_flow_sheet", baby.id(), null, null, null, json("[1,2]"), null), "k3"))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> svc.create(c, new CreateInput("nicu_flow_sheet", null, null, "f1", null, null, null), "k4"))).isEqualTo(Kind.INVALID);       // patient required
        assertThat(kind(() -> svc.create(c, new CreateInput("nicu_flow_sheet", "ghost", null, null, null, null, null), "k5"))).isEqualTo(Kind.NOT_FOUND);
        assertThat(kind(() -> svc.create(c, new CreateInput("nicu_flow_sheet", baby.id(), baby.id(), null, null, null, null), "k6"))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> svc.create(ctx("ten_neo2", "admin", "f1"), in, "k7"))).isEqualTo(Kind.FORBIDDEN);                                        // writers are clinicians
        assertThat(svc.list(c, "newborn_assessment_apgar", baby.id(), null, null, 10).items()).hasSize(1);
    }

    @Test
    void rlsIsolatesReadsAndWritesFacilityScopeAppliesAndUpdatesNeedTheVersion() {
        var c = ctx("ten_neo3", "clinician", "f1");
        var baby = db.patient("ten_neo3", "f1", "Baby Two");
        var r = svc.create(c, new CreateInput("kangaroo_mother_care_log", baby.id(), null, null, null, json("{}"), null), "k");
        var other = ctx("ten_neo4", "clinician", "*");
        assertThat(svc.list(other, null, null, null, null, 10).items()).isEmpty();
        assertThat(kind(() -> svc.get(other, r.id()))).isEqualTo(Kind.NOT_FOUND);
        assertThat(kind(() -> svc.update(other, r.id(), 1, new UpdateInput(null, null, "x")))).isEqualTo(Kind.NOT_FOUND);
        var f2 = ctx("ten_neo3", "clinician", "f2");
        assertThat(svc.list(f2, null, null, null, null, 10).items()).isEmpty();
        assertThat(kind(() -> svc.get(f2, r.id()))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        var u = svc.update(c, r.id(), 1, new UpdateInput(null, json("{\"session\":\"1\"}"), "note"));
        assertThat(u.version()).isEqualTo(2);
        assertThat(kind(() -> svc.update(c, r.id(), 1, new UpdateInput(null, null, "stale")))).isEqualTo(Kind.VERSION_CONFLICT);
        assertThatThrownBy(() -> db.tx.execute(other, () -> db.app.update("insert into inpatient_acute.neonatal_form_record (tenant_id, id, patient_id, kind, recorded_by_actor, recorded_at, updated_by_actor, updated_at) values ('ten_neo3','x','p','nicu_flow_sheet','a',now(),'a',now())"))).isInstanceOf(Exception.class);
        assertThat(db.tx.execute(other, () -> db.app.update("update inpatient_acute.neonatal_form_record set notes = 'hijack'"))).isZero();
        assertThatThrownBy(() -> db.tx.execute(c, () -> db.app.update("delete from inpatient_acute.neonatal_form_record"))).isInstanceOf(Exception.class);
    }

    @Test
    void httpGateFlagThenRoleThenBody() throws Exception {
        String base = "/api/v1/inpatient-acute/neonatal/form-records";
        var baby = db.patient("ten_neo1", "f1", "Baby Http");
        as("ten_neo1", "admin", "*");
        mvc.perform(jsonPost(base, "{\"kind\":42}", null)).andExpect(status().isForbidden());                         // role refused before the body is read
        as("ten_neo1", "clinician", "*");
        mvc.perform(jsonPost(base, "{\"kind\":\"growth_curve\",\"patientId\":\"" + baby.id() + "\"}", null)).andExpect(status().isBadRequest());   // Idempotency-Key
        var created = body(mvc.perform(jsonPost(base, "{\"kind\":\"growth_curve\",\"patientId\":\"" + baby.id() + "\",\"answers\":{\"weightKg\":\"as measured\"}}", "h1")).andExpect(status().isCreated()));
        String id = created.get("id").asString();
        assertThat(created.get("answers").get("weightKg").asString()).isEqualTo("as measured");
        mvc.perform(put(base + "/" + id).contentType(MediaType.APPLICATION_JSON).content("{\"notes\":\"n\"}")).andExpect(status().isBadRequest());     // If-Match
        mvc.perform(put(base + "/" + id).header("If-Match", "1").contentType(MediaType.APPLICATION_JSON).content("{\"notes\":\"n\"}")).andExpect(status().isOk());
        mvc.perform(put(base + "/" + id).header("If-Match", "1").contentType(MediaType.APPLICATION_JSON).content("{\"notes\":\"n\"}")).andExpect(status().isPreconditionFailed());
        mvc.perform(get(base).param("kind", "growth_curve")).andExpect(status().isOk());
        mvc.perform(get(base).param("cursor", "%%%")).andExpect(status().isBadRequest());
        as("ten_neo5", "clinician", "*");
        mvc.perform(get(base)).andExpect(status().isNotFound());                                                     // flag off
        mvc.perform(get(base + "/" + id)).andExpect(status().isNotFound());
    }
}
