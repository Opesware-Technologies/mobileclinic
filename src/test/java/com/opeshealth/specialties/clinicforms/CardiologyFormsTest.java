package com.opeshealth.specialties.clinicforms;

import com.opeshealth.specialties.api.cardiology.CardiologyFormsController;
import com.opeshealth.specialties.application.SpecialtiesException.Kind;
import com.opeshealth.specialties.application.cardiology.CardiologyForms;
import com.opeshealth.specialties.application.clinicforms.ClinicFormService.Input;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Module 30 cardiology/pulmonology clinic forms (D536) plus the shared clinic-forms checks. */
class CardiologyFormsTest extends ClinicFormsTestBase {
    @BeforeAll
    static void start() throws Exception { boot(CardiologyForms.SPEC, "/api/v1/specialties/cardiology", CardiologyFormsController::new); }

    @Override
    protected String patientFormType() { return "anticoagulation_inr_monitoring"; }

    @Test
    void proceduresAndFunctionalTestsBelongToModule15AndAreRefused() {
        var c = ctx("cf_t6", "clinician", "f1");
        var p = patient("cf_t6");
        service.create(c, new Input(p.id(), null, "cardiac_rehabilitation_session", null, null), "ok");
        for (String t : new String[] {"ecg_holter_interpretation", "echocardiogram_stress_test", "spirometry", "cardiac_catheterisation"})
            kind(() -> service.create(c, new Input(p.id(), null, t, null, null), "p-" + t), Kind.INVALID);
    }
}
