package com.opeshealth.hospital_operations.api;

import com.opeshealth.hospital_operations.application.RegisterService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Blueprint module 68: Visitor, security and parking. Flag api.visitor_security (default OFF => 404). */
@RestController
@RequestMapping("/api/v1/visitor-security")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class VisitorSecurityController extends RegisterApi {
    public VisitorSecurityController(RegisterService service, TenantFeatureFlags flags) { super(service, flags, "visitor_security"); }
}
