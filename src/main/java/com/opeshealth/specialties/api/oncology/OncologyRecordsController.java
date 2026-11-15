package com.opeshealth.specialties.api.oncology;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.specialties.api.forms.SpecialtyFormsController;
import com.opeshealth.specialties.application.forms.SpecialtyFormsService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Module 28 oncology, chemotherapy & radiation oncology records; flag {@code api.oncology} (default OFF => 404). */
@RestController
@RequestMapping("/api/v1/specialties/oncology")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class OncologyRecordsController extends SpecialtyFormsController {
    public OncologyRecordsController(@Qualifier("oncologyFormsService") SpecialtyFormsService service, TenantFeatureFlags flags) { super(service, flags); }
}
