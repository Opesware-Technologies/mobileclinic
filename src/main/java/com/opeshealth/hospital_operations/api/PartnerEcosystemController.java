package com.opeshealth.hospital_operations.api;

import com.opeshealth.hospital_operations.application.RegisterService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Flag api.partner_ecosystem (default OFF => 404). Clinic/platform-entered catalogue and records; no defaults, quotas or billing numbers are defined here. */
@RestController
@RequestMapping("/api/v1/partner-ecosystem")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PartnerEcosystemController extends RegisterApi {
    public PartnerEcosystemController(RegisterService service, TenantFeatureFlags flags) { super(service, flags, "partner_ecosystem"); }
}
