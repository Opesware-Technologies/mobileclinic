package com.opeshealth.specialties.forms;

import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.specialties.api.ent.EntRecordsController;
import com.opeshealth.specialties.application.ent.EntModule;
import com.opeshealth.specialties.application.forms.SpecialtyFormsService;
import com.opeshealth.specialties.application.forms.SpecialtyModule;

/** Module 27 ENT & audiology (D526) on the shared specialty form checks. */
class EntFormsTest extends SpecialtyFormsTestBase {
    @Override protected SpecialtyModule module() { return EntModule.SPEC; }
    @Override protected Object controller(SpecialtyFormsService svc, JdbcTenantFeatureFlags flags) { return new EntRecordsController(svc, flags); }
}
