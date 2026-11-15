package com.opeshealth.specialties.application.ent;

import com.opeshealth.specialties.application.forms.SpecialtyModule;
import java.util.Set;

/** Module 27 ENT & audiology (blueprint 2.23, ENT forms; flow: assessment -> audiogram or endoscopy -> diagnosis -> treatment or hearing-aid fitting -> follow-up). D526. */
public final class EntModule {
    private EntModule() {}

    public static final String PURE_TONE_AUDIOGRAM_TYMPANOMETRY = "pure_tone_audiogram_tympanometry";
    public static final String NASAL_ENDOSCOPY_LARYNGOSCOPY = "nasal_endoscopy_laryngoscopy";
    public static final String HEARING_AID_FITTING = "hearing_aid_fitting";

    public static final SpecialtyModule SPEC = new SpecialtyModule("ent", "specialties.ent_form_record",
            Set.of(PURE_TONE_AUDIOGRAM_TYMPANOMETRY, NASAL_ENDOSCOPY_LARYNGOSCOPY, HEARING_AID_FITTING), Set.of(), false);
}
