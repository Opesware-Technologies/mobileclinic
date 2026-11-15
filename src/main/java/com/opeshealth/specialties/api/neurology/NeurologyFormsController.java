package com.opeshealth.specialties.api.neurology;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.specialties.api.clinicforms.ClinicFormsController;
import com.opeshealth.specialties.application.clinicforms.ClinicFormService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Module 31 neurology, sleep medicine and genetics (blueprint 2.20); flag {@code api.neurology} (default OFF => 404). */
@RestController
@RequestMapping("/api/v1/specialties/neurology")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class NeurologyFormsController extends ClinicFormsController {
    public NeurologyFormsController(@Qualifier("neurologyFormService") ClinicFormService service, TenantFeatureFlags flags) { super(service, flags); }
}
