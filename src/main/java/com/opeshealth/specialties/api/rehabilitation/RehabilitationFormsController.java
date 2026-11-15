package com.opeshealth.specialties.api.rehabilitation;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.specialties.api.clinicforms.ClinicFormsController;
import com.opeshealth.specialties.application.clinicforms.ClinicFormService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Module 33 rehabilitation and physiotherapy clinic forms; flag {@code api.rehabilitation} (default OFF => 404). */
@RestController
@RequestMapping("/api/v1/specialties/rehabilitation")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class RehabilitationFormsController extends ClinicFormsController {
    public RehabilitationFormsController(@Qualifier("rehabilitationFormService") ClinicFormService service, TenantFeatureFlags flags) { super(service, flags); }
}
