package com.opeshealth.specialties.forms;

import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.specialties.api.ophthalmology.OphthalmologyRecordsController;
import com.opeshealth.specialties.application.ophthalmology.OphthalmologyModule;
import com.opeshealth.specialties.application.forms.SpecialtyFormsService;
import com.opeshealth.specialties.application.forms.SpecialtyModule;

/** Module 26 ophthalmology & optometry (D527) on the shared specialty form checks. */
class OphthalmologyFormsTest extends SpecialtyFormsTestBase {
    @Override protected SpecialtyModule module() { return OphthalmologyModule.SPEC; }
    @Override protected Object controller(SpecialtyFormsService svc, JdbcTenantFeatureFlags flags) { return new OphthalmologyRecordsController(svc, flags); }
}
