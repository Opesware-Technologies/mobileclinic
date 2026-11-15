package com.opeshealth.specialties.clinicforms;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.specialties.api.behavioural.BehaviouralHealthFormsController;
import com.opeshealth.specialties.application.SpecialtiesException.Kind;
import com.opeshealth.specialties.application.behavioural.BehaviouralHealthForms;
import com.opeshealth.specialties.application.clinicforms.ClinicFormService.Input;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Module 32 behavioural health and psychiatry forms (D536, D539: confidentiality) plus the shared clinic-forms checks. */
class BehaviouralHealthFormsTest extends ClinicFormsTestBase {
    @BeforeAll
    static void start() throws Exception { boot(BehaviouralHealthForms.SPEC, "/api/v1/specialties/behavioural-health", BehaviouralHealthFormsController::new); }

    @Override
    protected String patientFormType() { return "mental_state_examination"; }

    @Test
    void segregatedPsychotherapyNotesAreClinicianOnlyAndHiddenFromOtherRoles() {
        var clin = ctx("cf_t6", "clinician", "f1");
        var admin = ctx("cf_t6", "admin", "f1");
        var p = patient("cf_t6");
        var note = service.create(clin, new Input(p.id(), null, "segregated_psychotherapy_note", "synthetic restricted text", null), "s1");
        service.create(clin, new Input(p.id(), null, "safety_plan", null, null), "s2");
        assertThat(service.get(clin, note.id()).notes()).isEqualTo("synthetic restricted text");
        kind(() -> service.get(admin, note.id()), Kind.FORBIDDEN);
        assertThat(service.list(admin, p.id(), null, null, 10).items()).extracting(f -> f.formType()).containsExactly("safety_plan");
        assertThat(service.list(clin, p.id(), null, null, 10).items()).hasSize(2);
        kind(() -> service.list(admin, null, "segregated_psychotherapy_note", null, 10), Kind.FORBIDDEN);
        kind(() -> service.list(ctx("cf_t6", "saas_admin", "*"), null, null, null, 10), Kind.FORBIDDEN);   // platform staff never read psychiatric records
        String payload = tx.execute(clin, () -> app.queryForObject("select payload::text from platform.outbox_events where aggregate_id = ?", String.class, note.id()));
        assertThat(payload).doesNotContain("segregated").doesNotContain("synthetic");
    }
}
