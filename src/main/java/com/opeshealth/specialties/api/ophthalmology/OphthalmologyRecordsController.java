package com.opeshealth.specialties.api.ophthalmology;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.specialties.api.forms.SpecialtyFormsController;
import com.opeshealth.specialties.application.forms.SpecialtyFormsService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Module 26 ophthalmology & optometry records; flag {@code api.ophthalmology} (default OFF => 404). */
@RestController
@RequestMapping("/api/v1/specialties/ophthalmology")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class OphthalmologyRecordsController extends SpecialtyFormsController {
    public OphthalmologyRecordsController(@Qualifier("ophthalmologyFormsService") SpecialtyFormsService service, TenantFeatureFlags flags) { super(service, flags); }
}
