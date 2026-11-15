package com.opeshealth.hospital_operations.api;

import com.opeshealth.hospital_operations.application.RegisterService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Blueprint module 64: Medical waste management. Flag api.medical_waste (default OFF => 404). */
@RestController
@RequestMapping("/api/v1/medical-waste")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MedicalWasteController extends RegisterApi {
    public MedicalWasteController(RegisterService service, TenantFeatureFlags flags) { super(service, flags, "medical_waste"); }
}
