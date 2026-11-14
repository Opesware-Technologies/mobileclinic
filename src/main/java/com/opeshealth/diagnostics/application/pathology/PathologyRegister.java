package com.opeshealth.diagnostics.application.pathology;

import com.opeshealth.platform.application.forms.FormRegister.Spec;
import java.util.List;
import java.util.Set;

/**
 * Module 13 Anatomic Pathology & Cytology (D501). Form types = blueprint 2.12 list; stages = blueprint Part 13 workflow row 13
 * ("Specimen received -> grossing -> blocks and slides -> microscopy -> report signed -> archived"), verbatim. The blueprint gives no
 * field lists, so each form body is a shape-checked {@code answers} object. Roles are placeholders (D37): read admin|clinician, write and
 * sign clinician (no pathologist / histotechnologist role exists yet).
 */
public final class PathologyRegister {
    public static final String FLAG = "api.anatomic_pathology";
    public static final Spec SPEC = new Spec("anatomic_pathology", "diagnostics.pathology_record", "pathology_record", "diagnostics.pathology_record",
            Set.of("histopathology_cytology_biopsy_requisition", "microscopic_pathology_report", "grossing_worksheet", "block_slide_archive_log", "frozen_section_report"),
            Set.of(),
            List.of("specimen_received", "grossing", "blocks_and_slides", "microscopy", "report_signed", "archived"), "report_signed", false, Set.of(),
            Set.of("admin", "clinician"), Set.of("clinician"), Set.of("clinician"));

    private PathologyRegister() {}
}
