package com.opeshealth.specialties.api.dental;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.specialties.api.forms.SpecialtyFormsController;
import com.opeshealth.specialties.application.forms.SpecialtyFormsService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Module 25 dental & oral health records; flag {@code api.dental} (default OFF => 404). */
@RestController
@RequestMapping("/api/v1/specialties/dental")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class DentalRecordsController extends SpecialtyFormsController {
    public DentalRecordsController(@Qualifier("dentalFormsService") SpecialtyFormsService service, TenantFeatureFlags flags) { super(service, flags); }
}
