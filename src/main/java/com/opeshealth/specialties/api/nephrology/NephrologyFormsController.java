package com.opeshealth.specialties.api.nephrology;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.specialties.api.clinicforms.ClinicFormsController;
import com.opeshealth.specialties.application.clinicforms.ClinicFormService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Module 29 nephrology, urology and dialysis (blueprint 2.18; transplant forms as plain records only); flag {@code api.nephrology} (default OFF => 404). */
@RestController
@RequestMapping("/api/v1/specialties/nephrology")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class NephrologyFormsController extends ClinicFormsController {
    public NephrologyFormsController(@Qualifier("nephrologyFormService") ClinicFormService service, TenantFeatureFlags flags) { super(service, flags); }
}
