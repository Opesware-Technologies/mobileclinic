package com.opeshealth.diagnostics.application.procedures;

import com.opeshealth.platform.application.forms.FormRegister.Spec;
import java.util.List;
import java.util.Set;

/**
 * Module 15 Procedure & Functional Diagnostics (D502). Form types = the procedure / functional-test forms of blueprint 2.16 and 2.17
 * (the INR chart and cardiac rehabilitation log belong to module 30 and are excluded). Stages = blueprint Part 13 workflow row 15
 * ("Order -> test on device -> data imported -> interpreted -> report signed"), verbatim. The endoscope reprocessing log is an equipment
 * log, so it may be recorded against a facility without a patient. Roles are placeholders (D37).
 */
public final class ProcedureRegister {
    public static final String FLAG = "api.procedure_diagnostics";
    public static final Spec SPEC = new Spec("procedure_diagnostics", "diagnostics.procedure_record", "procedure_record", "diagnostics.procedure_record",
            Set.of("ecg_holter_interpretation", "echocardiogram_stress_test_report", "spirometry_pft_report", "cardiac_catheterisation_report",
                    "endoscopy_colonoscopy_procedure_sedation_record", "bowel_preparation_instructions_consent", "liver_biopsy_paracentesis_procedure_note", "endoscope_reprocessing_log"),
            Set.of("endoscope_reprocessing_log"),
            List.of("ordered", "test_on_device", "data_imported", "interpreted", "report_signed"), "report_signed", false, Set.of(),
            Set.of("admin", "clinician"), Set.of("clinician"), Set.of("clinician"));

    private ProcedureRegister() {}
}
