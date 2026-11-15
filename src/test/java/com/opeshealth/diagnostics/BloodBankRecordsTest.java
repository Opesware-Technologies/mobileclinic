package com.opeshealth.diagnostics;

import static com.opeshealth.ClinicalRecordsDb.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.ClinicalRecordsDb;
import com.opeshealth.diagnostics.api.bloodbank.BloodBankFormRecordsController;
import com.opeshealth.diagnostics.api.bloodbank.BloodUnitsController;
import com.opeshealth.diagnostics.application.bloodbank.BloodBankRecords;
import com.opeshealth.diagnostics.infrastructure.OutboxDiagnosticsEvents;
import com.opeshealth.diagnostics.infrastructure.PatientAccessPatientDirectory;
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
import org.springframework.test.web.servlet.MockMvc;

/** Module 17 blood bank forms and unit register (D515) on real PostgreSQL as the NOBYPASSRLS app role. Nothing is computed: compatibility is a recorded staff result. */
class BloodBankRecordsTest {
    private static ClinicalRecordsDb db;
    private static ClinicalRecordService forms;
    private static ClinicalRecordService units;
    private static MockMvc mvc;

    @BeforeAll
    static void start() throws Exception {
        db = new ClinicalRecordsDb("ten_bb", "api.blood_bank");
        var dir = new PatientAccessPatientDirectory(db.patients);
        var ev = new OutboxDiagnosticsEvents(db.app);
        forms = db.service(BloodBankRecords.FORM_RECORDS, dir::find, ev::publish);
        units = db.service(BloodBankRecords.UNITS, dir::find, ev::publish);
        mvc = ClinicalRecordsDb.mvc(new BloodBankFormRecordsController(forms, db.flags), new BloodUnitsController(units, db.flags));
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
    void unitRegisterNeedsAUniqueUnitNumberAndAnAllowedFacility() {
        var admin = ctx("ten_bb2", "admin", "f1");
        var u = units.create(admin, new CreateInput("blood_unit", null, null, "f1", "UNIT-0001", json("{\"component\":\"as labelled\"}"), null), "u1");
        assertThat(u.reference()).isEqualTo("UNIT-0001");
        assertThat(u.facilityId()).isEqualTo("f1");
        assertThat(units.create(admin, new CreateInput("blood_unit", null, null, "f1", "UNIT-0001", json("{\"component\":\"as labelled\"}"), null), "u1").id()).isEqualTo(u.id());   // replay
        // D521: a replay by a caller who has since lost the facility is refused, not answered with the stored record
        assertThat(kind(() -> units.create(ctx("ten_bb2", "admin", "f2"), new CreateInput("blood_unit", null, null, "f1", "UNIT-0001", json("{\"component\":\"as labelled\"}"), null), "u1"))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(kind(() -> units.create(admin, new CreateInput("blood_unit", null, null, "f1", "UNIT-0001", null, null), "u2"))).isEqualTo(Kind.DUPLICATE);
        assertThat(kind(() -> units.create(admin, new CreateInput("blood_unit", null, null, "f1", " ", null, null), "u3"))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> units.create(admin, new CreateInput("blood_unit", null, null, null, "UNIT-2", null, null), "u4"))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> units.create(admin, new CreateInput("blood_unit", null, null, "f9", "UNIT-3", null, null), "u5"))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(kind(() -> units.create(ctx("ten_bb2", "saas_admin", "*"), new CreateInput("blood_unit", null, null, "f1", "UNIT-4", null, null), "u6"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(db.count(admin, "select count(*) from platform.outbox_events where event_type = 'diagnostics.blood_unit.created'")).isEqualTo(1);
        // the same unit number in another tenant is fine (uniqueness is per tenant)
        assertThat(units.create(ctx("ten_bb3", "admin", "f1"), new CreateInput("blood_unit", null, null, "f1", "UNIT-0001", null, null), "u1").id()).isNotEqualTo(u.id());
    }

    @Test
    void crossMatchSlipStoresTheRecordedResultOnlyAndRlsIsolatesTenants() {
        var c = ctx("ten_bb4", "clinician", "f1");
        var p = db.patient("ten_bb4", "f1", "Recipient Synthetic");
        var slip = forms.create(c, new CreateInput("group_crossmatch_slip", p.id(), null, null, "UNIT-9", json("{\"recordedResult\":\"entered by lab staff\"}"), null), "s1");
        assertThat(slip.answersJson()).contains("entered by lab staff");
        var donor = forms.create(c, new CreateInput("donor_health_screening", null, null, "f1", null, null, null), "s2");      // donor forms need no registered patient
        assertThat(donor.patientId()).isNull();
        var other = ctx("ten_bb5", "clinician", "*");
        assertThat(forms.list(other, null, null, null, null, 10).items()).isEmpty();
        assertThat(kind(() -> forms.get(other, slip.id()))).isEqualTo(Kind.NOT_FOUND);
        assertThat(kind(() -> forms.list(c, "auto_compatibility", null, null, null, 10))).isEqualTo(Kind.INVALID);
        assertThat(forms.update(c, slip.id(), 1, new UpdateInput(null, null, "checked")).version()).isEqualTo(2);
        assertThatThrownBy(() -> db.tx.execute(other, () -> db.app.update("insert into diagnostics.blood_unit (tenant_id, id, kind, reference, recorded_by_actor, recorded_at, updated_by_actor, updated_at) values ('ten_bb4','x','blood_unit','U','a',now(),'a',now())"))).isInstanceOf(Exception.class);
        assertThat(db.tx.execute(other, () -> db.app.update("update diagnostics.blood_bank_form_record set notes = 'x'"))).isZero();
        assertThatThrownBy(() -> db.tx.execute(c, () -> db.app.update("delete from diagnostics.blood_unit"))).isInstanceOf(Exception.class);
    }

    @Test
    void httpFlagOffIs404RoleIsCheckedBeforeTheBody() throws Exception {
        as("ten_bb1", "saas_admin", "*");
        mvc.perform(jsonPost("/api/v1/diagnostics/blood-bank/units", "not json at all", "k")).andExpect(status().isForbidden());
        as("ten_bb1", "admin", "*");
        mvc.perform(jsonPost("/api/v1/diagnostics/blood-bank/units", "{\"kind\":\"blood_unit\",\"facilityId\":\"f1\",\"reference\":\"H-1\"}", "k1")).andExpect(status().isCreated());
        mvc.perform(jsonPost("/api/v1/diagnostics/blood-bank/units", "{\"kind\":\"blood_unit\",\"facilityId\":\"f1\",\"reference\":\"H-1\"}", "k2")).andExpect(status().isConflict());
        mvc.perform(jsonPost("/api/v1/diagnostics/blood-bank/form-records", "{\"kind\":\"unit_discard_log\",\"facilityId\":\"f1\"}", "k3")).andExpect(status().isForbidden());   // forms: clinicians
        assertThat(body(mvc.perform(get("/api/v1/diagnostics/blood-bank/units")).andExpect(status().isOk())).get("items")).hasSize(1);
        as("ten_bb6", "admin", "*");
        mvc.perform(get("/api/v1/diagnostics/blood-bank/units")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/diagnostics/blood-bank/form-records")).andExpect(status().isNotFound());
    }
}
