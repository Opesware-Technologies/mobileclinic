package com.opeshealth.hospital_operations.api;

import com.opeshealth.hospital_operations.application.RegisterService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Blueprint module 65: Mortuary. Flag api.mortuary (default OFF => 404). */
@RestController
@RequestMapping("/api/v1/mortuary")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MortuaryController extends RegisterApi {
    public MortuaryController(RegisterService service, TenantFeatureFlags flags) { super(service, flags, "mortuary"); }
}
