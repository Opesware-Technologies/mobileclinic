package com.opeshealth.hospital_operations.api;

import com.opeshealth.hospital_operations.application.RegisterService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Blueprint module 69: Facility, utilities and emergency preparedness. Flag api.facility_preparedness (default OFF => 404). */
@RestController
@RequestMapping("/api/v1/facility-preparedness")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class FacilityPreparednessController extends RegisterApi {
    public FacilityPreparednessController(RegisterService service, TenantFeatureFlags flags) { super(service, flags, "facility_preparedness"); }
}
