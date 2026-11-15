package com.opeshealth.specialties.api.behavioural;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.specialties.api.clinicforms.ClinicFormsController;
import com.opeshealth.specialties.application.clinicforms.ClinicFormService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Module 32 behavioural health and psychiatry (blueprint 2.21); flag {@code api.behavioural_health} (default OFF => 404). */
@RestController
@RequestMapping("/api/v1/specialties/behavioural-health")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class BehaviouralHealthFormsController extends ClinicFormsController {
    public BehaviouralHealthFormsController(@Qualifier("behaviouralHealthFormService") ClinicFormService service, TenantFeatureFlags flags) { super(service, flags); }
}
