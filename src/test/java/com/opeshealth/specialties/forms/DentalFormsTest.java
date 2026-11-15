package com.opeshealth.specialties.forms;

import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.specialties.api.dental.DentalRecordsController;
import com.opeshealth.specialties.application.dental.DentalModule;
import com.opeshealth.specialties.application.forms.SpecialtyFormsService;
import com.opeshealth.specialties.application.forms.SpecialtyModule;

/** Module 25 dental & oral health (D528) on the shared specialty form checks. */
class DentalFormsTest extends SpecialtyFormsTestBase {
    @Override protected SpecialtyModule module() { return DentalModule.SPEC; }
    @Override protected Object controller(SpecialtyFormsService svc, JdbcTenantFeatureFlags flags) { return new DentalRecordsController(svc, flags); }
}
