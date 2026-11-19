package com.opeshealth.governance.api;

import com.opeshealth.governance.application.DocumentsPortalService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;


/** Patient portal reads (role patient only; the role is checked before anything else). The caller's own generated documents that are not voided, each with its verification code (the public verification path checks it). Flag api.governance (default OFF => 404). */
@RestController
@RequestMapping("/api/v1/governance/portal/patients/{patientId}")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class DocumentsPortalController extends GovernanceApi {
    private final DocumentsPortalService service;

    public DocumentsPortalController(DocumentsPortalService service, TenantFeatureFlags flags) { super(flags); this.service = service; }

    private TenantContext portalGate() { TenantContext ctx = gate(); service.authorize(ctx); return ctx; }

    @GetMapping("/documents")
    public DocumentsPortalService.Page<DocumentsPortalService.Document> documents(@PathVariable String patientId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return service.documents(portalGate(), patientId, cursor, limit);
    }

}
