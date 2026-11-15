package com.opeshealth.hospital_operations.api;

import com.opeshealth.hospital_operations.application.RegisterService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Blueprint module 66: Porter and internal patient transport. Flag api.patient_transport (default OFF => 404). */
@RestController
@RequestMapping("/api/v1/patient-transport")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PatientTransportController extends RegisterApi {
    public PatientTransportController(RegisterService service, TenantFeatureFlags flags) { super(service, flags, "patient_transport"); }
}
