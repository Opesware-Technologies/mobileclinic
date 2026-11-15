package com.opeshealth.specialties.clinicforms;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.specialties.api.rehabilitation.RehabilitationFormsController;
import com.opeshealth.specialties.application.clinicforms.ClinicFormService.Input;
import com.opeshealth.specialties.application.rehabilitation.RehabilitationForms;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Module 33 rehabilitation/physiotherapy forms (D536) plus the shared clinic-forms checks. */
class RehabilitationFormsTest extends ClinicFormsTestBase {
    @BeforeAll
    static void start() throws Exception { boot(RehabilitationForms.SPEC, "/api/v1/specialties/rehabilitation", RehabilitationFormsController::new); }

    @Override
    protected String patientFormType() { return "rom_muscle_strength_chart"; }

    @Test
    void everyBlueprintRehabFormIsAcceptedAndNutritionFormsAreNot() {
        var c = ctx("cf_t6", "clinician", "f1");
        var p = patient("cf_t6");
        int i = 0;
        for (String t : RehabilitationForms.SPEC.formTypes()) service.create(c, new Input(p.id(), null, t, null, null), "all" + i++);
        assertThat(service.list(c, null, null, null, 50).items()).hasSize(RehabilitationForms.SPEC.formTypes().size());
        kind(() -> service.create(c, new Input(p.id(), null, "diet_order_to_kitchen", null, null), "nut"), com.opeshealth.specialties.application.SpecialtiesException.Kind.INVALID);
    }
}
