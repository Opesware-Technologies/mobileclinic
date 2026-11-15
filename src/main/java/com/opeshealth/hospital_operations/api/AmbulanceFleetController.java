package com.opeshealth.hospital_operations.api;

import com.opeshealth.hospital_operations.application.RegisterService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Blueprint module 67: Ambulance and fleet. Flag api.ambulance_fleet (default OFF => 404). */
@RestController
@RequestMapping("/api/v1/ambulance-fleet")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class AmbulanceFleetController extends RegisterApi {
    public AmbulanceFleetController(RegisterService service, TenantFeatureFlags flags) { super(service, flags, "ambulance_fleet"); }
}
