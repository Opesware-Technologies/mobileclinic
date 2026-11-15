package com.opeshealth.specialties.application.ophthalmology;

import com.opeshealth.specialties.application.forms.SpecialtyModule;
import java.util.Set;

/** Module 26 ophthalmology & optometry (blueprint 2.23, eye-care forms; flow: visual acuity -> refraction and IOP -> slit-lamp and imaging -> diagnosis -> spectacle prescription or surgery -> follow-up). D527. */
public final class OphthalmologyModule {
    private OphthalmologyModule() {}

    public static final String VISUAL_ACUITY_REFRACTION = "visual_acuity_refraction";
    public static final String INTRAOCULAR_PRESSURE_LOG = "intraocular_pressure_log";
    public static final String SLIT_LAMP_EXAM = "slit_lamp_exam";
    public static final String EYEGLASS_CONTACT_LENS_PRESCRIPTION = "eyeglass_contact_lens_prescription";
    public static final String CATARACT_SURGERY_BIOMETRY = "cataract_surgery_biometry";

    public static final SpecialtyModule SPEC = new SpecialtyModule("ophthalmology", "specialties.ophthalmology_form_record",
            Set.of(VISUAL_ACUITY_REFRACTION, INTRAOCULAR_PRESSURE_LOG, SLIT_LAMP_EXAM, EYEGLASS_CONTACT_LENS_PRESCRIPTION, CATARACT_SURGERY_BIOMETRY), Set.of(), false);
}
