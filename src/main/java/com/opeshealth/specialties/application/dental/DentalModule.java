package com.opeshealth.specialties.application.dental;

import com.opeshealth.specialties.application.forms.SpecialtyModule;
import java.util.Set;

/** Module 25 dental & oral health (blueprint 2.22). D528. */
public final class DentalModule {
    private DentalModule() {}

    public static final String ODONTOGRAM = "odontogram";
    public static final String PERIODONTAL_CHART = "periodontal_chart";
    public static final String ENDODONTIC_TREATMENT = "endodontic_treatment";
    public static final String DENTAL_LAB_WORK_ORDER = "dental_lab_work_order";
    public static final String ORTHODONTIC_TREATMENT_PLAN = "orthodontic_treatment_plan";

    public static final SpecialtyModule SPEC = new SpecialtyModule("dental", "specialties.dental_form_record",
            Set.of(ODONTOGRAM, PERIODONTAL_CHART, ENDODONTIC_TREATMENT, DENTAL_LAB_WORK_ORDER, ORTHODONTIC_TREATMENT_PLAN), Set.of(), false);
}
