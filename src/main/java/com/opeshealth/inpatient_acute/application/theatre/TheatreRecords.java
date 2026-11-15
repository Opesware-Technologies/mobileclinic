package com.opeshealth.inpatient_acute.application.theatre;

import com.opeshealth.platform.application.records.ClinicalRecordSpec;
import java.util.List;
import java.util.Set;

/**
 * Operating Theatre, Anaesthesia & Surgery records (module 22) (Pass 11a, D516). Blueprint 2.7 and section 13.5. The blueprint names the forms but lists no fields, so each form is a generic record
 * (kind + JSON-object answers validated for shape only). Feature flag {@code api.theatre} (default OFF). Roles are D37 placeholders.
 * ASA, Aldrete and checklist answers are stored as entered (no score computed). A theatre case follows the Part 3 flow booked -> pre_op -> safety_checklist -> operation -> pacu -> transferred (ward|home). No theatre fee or consumable is charged (no tariff exists; owner question).
 */
public final class TheatreRecords {
    private TheatreRecords() {}

    public static final String FLAG = "api.theatre";

    /** Theatre and anaesthesia form records (2.7). */
    public static final ClinicalRecordSpec FORM_RECORDS = new ClinicalRecordSpec("inpatient_acute.theatre_form_record", "theatre_form_record", "inpatient_acute.theatre_form_record",
            Set.of("preop_anaesthesia_airway_assessment", "preop_nursing_checklist", "surgical_site_marking", "who_surgical_safety_checklist", "intraop_anaesthesia_chart", "intraop_nursing_count_sheet", "operative_procedure_report", "implant_prosthesis_log", "pacu_aldrete_recovery", "day_surgery_discharge"),
            true, false, false,
            List.of(), Set.of(),
            Set.of("admin", "clinician"), Set.of("clinician"), null);
    /** Theatre case (booking to ward or home), forward-only flow from blueprint Part 3 module 22. */
    public static final ClinicalRecordSpec CASES = new ClinicalRecordSpec("inpatient_acute.theatre_case", "theatre_case", "inpatient_acute.theatre_case",
            Set.of("theatre_case"),
            true, false, false,
            List.of("booked", "pre_op", "safety_checklist", "operation", "pacu", "transferred"), Set.of("ward", "home"),
            Set.of("admin", "clinician"), Set.of("clinician"), "BOOK_RESOURCE");
}
