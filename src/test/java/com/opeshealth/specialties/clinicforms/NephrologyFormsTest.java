package com.opeshealth.specialties.clinicforms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.specialties.api.nephrology.NephrologyFormsController;
import com.opeshealth.specialties.application.SpecialtiesException.Kind;
import com.opeshealth.specialties.application.clinicforms.ClinicFormService.Input;
import com.opeshealth.specialties.application.nephrology.NephrologyForms;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Module 29 nephrology/urology/dialysis forms (D536, D540) plus the shared clinic-forms checks. */
class NephrologyFormsTest extends ClinicFormsTestBase {
    @BeforeAll
    static void start() throws Exception { boot(NephrologyForms.SPEC, "/api/v1/specialties/nephrology", NephrologyFormsController::new); }

    @Override
    protected String patientFormType() { return "dialysis_session_flow_sheet"; }

    @Test
    void waterQualityLogIsFacilityLevelAndFacilityScoped() {
        var c = ctx("cf_t6", "clinician", "f1");
        var p = patient("cf_t6");
        var w = service.create(c, new Input(null, "f1", "dialysis_water_quality_log", "synthetic", null), "w1");
        assertThat(w.patientId()).isNull();
        assertThat(w.facilityId()).isEqualTo("f1");
        kind(() -> service.create(c, new Input(p.id(), "f1", "dialysis_water_quality_log", null, null), "w2"), Kind.INVALID);   // no patient on a facility log
        kind(() -> service.create(c, new Input(null, null, "dialysis_water_quality_log", null, null), "w3"), Kind.INVALID);
        kind(() -> service.create(c, new Input(null, "f2", "dialysis_water_quality_log", null, null), "w4"), Kind.FACILITY_FORBIDDEN);
        kind(() -> service.get(ctx("cf_t6", "clinician", "f2"), w.id()), Kind.FACILITY_FORBIDDEN);
        String payload = tx.execute(c, () -> app.queryForObject("select payload::text from platform.outbox_events where aggregate_id = ?", String.class, w.id()));
        assertThat(payload).doesNotContain("patientId");
        // the table itself refuses a patient form without a patient
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("insert into specialties.nephrology_form (tenant_id, id, facility_id, form_type, created_by_actor, created_at, updated_by_actor, updated_at) values ('cf_t6','x','f1','vascular_access_log','a',now(),'a',now())"))).isInstanceOf(Exception.class);
    }
}
