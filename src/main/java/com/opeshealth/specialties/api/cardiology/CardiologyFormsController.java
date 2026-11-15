package com.opeshealth.specialties.api.cardiology;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.specialties.api.clinicforms.ClinicFormsController;
import com.opeshealth.specialties.application.clinicforms.ClinicFormService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Module 30 cardiology and pulmonology clinic follow-up (blueprint 2.16, clinic parts only); flag {@code api.cardiology} (default OFF => 404). */
@RestController
@RequestMapping("/api/v1/specialties/cardiology")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class CardiologyFormsController extends ClinicFormsController {
    public CardiologyFormsController(@Qualifier("cardiologyFormService") ClinicFormService service, TenantFeatureFlags flags) { super(service, flags); }
}
