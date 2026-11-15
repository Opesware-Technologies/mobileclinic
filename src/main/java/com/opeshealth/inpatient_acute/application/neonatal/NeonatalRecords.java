package com.opeshealth.inpatient_acute.application.neonatal;

import com.opeshealth.platform.application.records.ClinicalRecordSpec;
import java.util.List;
import java.util.Set;

/**
 * Paediatrics, Neonatology & NICU records (module 24) (Pass 11a, D514). Blueprint 2.9 and the NICU part of 2.6. The blueprint names the forms but lists no fields, so each form is a generic record
 * (kind + JSON-object answers validated for shape only). Feature flag {@code api.neonatal} (default OFF). Roles are D37 placeholders.
 * APGAR, growth percentiles and milestones are recorded as entered: nothing is scored or plotted. Paediatric dosing stays in module 9 (orders_medication) and is not duplicated. A newborn record may link the mother (linkedPatientId).
 */
public final class NeonatalRecords {
    private NeonatalRecords() {}

    public static final String FLAG = "api.neonatal";

    /** Paediatric, newborn and NICU form records. */
    public static final ClinicalRecordSpec FORM_RECORDS = new ClinicalRecordSpec("inpatient_acute.neonatal_form_record", "neonatal_form_record", "inpatient_acute.neonatal_form_record",
            Set.of("newborn_assessment_apgar", "birth_notification", "live_birth_certificate", "newborn_discharge_exam", "immunisation_record", "growth_curve", "developmental_milestones", "imci_sick_child", "perinatal_death_notification", "nicu_flow_sheet", "phototherapy_bilirubin_chart", "kangaroo_mother_care_log", "neonatal_feeding_chart"),
            true, false, true,
            List.of(), Set.of(),
            Set.of("admin", "clinician"), Set.of("clinician"), null);
}
