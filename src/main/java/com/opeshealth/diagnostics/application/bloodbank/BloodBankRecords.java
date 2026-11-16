package com.opeshealth.diagnostics.application.bloodbank;

import com.opeshealth.platform.application.records.ClinicalRecordSpec;
import java.util.List;
import java.util.Set;

/**
 * Blood Bank & Transfusion records (module 17) (Pass 11a, D515). Blueprint 2.13. The blueprint names the forms but lists no fields, so each form is a generic record
 * (kind + JSON-object answers validated for shape only). Feature flag {@code api.blood_bank} (default OFF). Roles are D37 placeholders.
 * Kind {@code crossmatch_decision} records the decision taken for one recipient and unit (answers carry the evaluation, the method and the staff conclusion). ABO/Rh tables: {@code BloodCompatibility} (AABB, gate blood_compatibility). No deferral or expiry rule is computed. A cross-match result is whatever qualified staff record in the answers. The unit register is records only (no unit lifecycle until the owner confirms one).
 */
public final class BloodBankRecords {
    private BloodBankRecords() {}

    public static final String FLAG = "api.blood_bank";

    /** Blood bank forms (donor screening, deferral, group and cross-match slip, issue voucher, reaction investigation, discard log); patient optional for donor/discard forms. */
    public static final ClinicalRecordSpec FORM_RECORDS = new ClinicalRecordSpec("diagnostics.blood_bank_form_record", "blood_bank_form_record", "diagnostics.blood_bank_form_record",
            Set.of("donor_health_screening", "donor_deferral_notice", "group_crossmatch_slip", "cold_chain_issue_voucher", "transfusion_reaction_investigation", "unit_discard_log", "crossmatch_decision"),
            false, false, false,
            List.of(), Set.of(),
            Set.of("admin", "clinician"), Set.of("clinician"), null);
    /** Blood unit (bag) register: unit number (reference, unique per tenant) plus answers; records only. */
    public static final ClinicalRecordSpec UNITS = new ClinicalRecordSpec("diagnostics.blood_unit", "blood_unit", "diagnostics.blood_unit",
            Set.of("blood_unit"),
            false, true, false,
            List.of(), Set.of(),
            Set.of("admin", "clinician"), Set.of("admin", "clinician"), null);
}
