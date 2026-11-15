package com.opeshealth.hospital_operations.api;

import com.opeshealth.hospital_operations.application.RegisterService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Blueprint module 73: Academic and medical education. Flag api.medical_education (default OFF => 404). */
@RestController
@RequestMapping("/api/v1/medical-education")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MedicalEducationController extends RegisterApi {
    public MedicalEducationController(RegisterService service, TenantFeatureFlags flags) { super(service, flags, "medical_education"); }
}
