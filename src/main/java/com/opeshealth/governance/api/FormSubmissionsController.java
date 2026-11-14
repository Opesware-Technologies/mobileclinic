package com.opeshealth.governance.api;

import com.opeshealth.governance.api.GovernanceDtos.SubmissionView;
import com.opeshealth.governance.application.FormService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/governance/form-submissions")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class FormSubmissionsController extends GovernanceApi {
    private final FormService service;

    public FormSubmissionsController(FormService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping("/{id}")
    public SubmissionView get(@PathVariable String id) { return GovernanceDtos.view(service.getSubmission(gate(), id)); }
}
