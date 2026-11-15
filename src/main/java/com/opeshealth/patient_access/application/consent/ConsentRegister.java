package com.opeshealth.patient_access.application.consent;

import com.opeshealth.platform.application.forms.FormRegister.Spec;
import java.util.List;
import java.util.Set;

/**
 * Module 4 Consent & e-Signature (D504). Form types = blueprint 2.2 list. Stages = blueprint Part 13 row 4 ("form shown (FR/EN) ->
 * explained -> signed by patient, guardian, witness -> version stored -> withdrawal possible"): shown -> explained -> signed, then an
 * optional withdrawal. Signing names at least one signatory (patient | guardian | witness) and stamps the verified staff actor who
 * recorded it. The signature artefact itself (drawn image, biometric) is an owner question. Roles are placeholders (D37): admin|clinician.
 */
public final class ConsentRegister {
    public static final String FLAG = "api.consent";
    public static final Spec SPEC = new Spec("consent", "patient_access.consent_record", "consent_record", "patient_access.consent_record",
            Set.of("general_consent_to_treat", "financial_responsibility_agreement", "informed_consent_surgery_invasive_procedure", "informed_consent_anaesthesia",
                    "informed_consent_blood_transfusion", "contrast_media_consent", "consent_telehealth_virtual_consultation", "hiv_testing_consent", "genetic_testing_consent",
                    "cosmetic_before_after_photo_consent", "authorization_release_medical_information", "leaving_against_medical_advice_waiver", "refusal_of_treatment_procedure",
                    "advance_directive_living_will", "do_not_resuscitate_order", "organ_tissue_donation_consent", "consent_data_research_teaching", "consent_withdrawal_form",
                    "minor_guardian_proxy_consent", "clinical_photography_consent"),
            Set.of(),
            List.of("shown", "explained", "signed"), "signed", true, Set.of("patient", "guardian", "witness"),
            Set.of("admin", "clinician"), Set.of("admin", "clinician"), Set.of("admin", "clinician"));

    private ConsentRegister() {}
}
