package com.opeshealth.specialties.clinicforms;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.specialties.api.neurology.NeurologyFormsController;
import com.opeshealth.specialties.application.SpecialtiesException.Kind;
import com.opeshealth.specialties.application.clinicforms.ClinicFormService.Input;
import com.opeshealth.specialties.application.neurology.NeurologyForms;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Module 31 neurology, sleep medicine and genetics forms (D536) plus the shared clinic-forms checks. */
class NeurologyFormsTest extends ClinicFormsTestBase {
    @BeforeAll
    static void start() throws Exception { boot(NeurologyForms.SPEC, "/api/v1/specialties/neurology", NeurologyFormsController::new); }

    @Override
    protected String patientFormType() { return "seizure_chart"; }

    @Test
    void scaleAnswersAreStoredAsEnteredWithoutAnyComputedTotal() {
        var c = ctx("cf_t6", "clinician", "f1");
        var p = patient("cf_t6");
        var f = service.create(c, new Input(p.id(), null, "epworth_sleepiness_scale", null, obj("{\"item1\":2,\"item2\":3}")), "e1");
        assertThat(obj(f.answersJson()).properties()).hasSize(2);   // nothing added (no total, no interpretation)
        assertThat(service.list(c, null, "epworth_sleepiness_scale", null, 10).items()).hasSize(1);
        assertThat(service.list(c, null, "nihss", null, 10).items()).isEmpty();
        kind(() -> service.list(c, null, "bogus", null, 10), Kind.INVALID);
    }
}
