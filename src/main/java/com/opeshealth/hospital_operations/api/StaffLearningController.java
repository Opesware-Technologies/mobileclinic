package com.opeshealth.hospital_operations.api;

import com.opeshealth.hospital_operations.application.RegisterService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Blueprint module 72: Staff learning and certification. Flag api.staff_learning (default OFF => 404). */
@RestController
@RequestMapping("/api/v1/staff-learning")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class StaffLearningController extends RegisterApi {
    public StaffLearningController(RegisterService service, TenantFeatureFlags flags) { super(service, flags, "staff_learning"); }
}
