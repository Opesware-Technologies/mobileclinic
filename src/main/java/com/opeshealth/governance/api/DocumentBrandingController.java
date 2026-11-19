package com.opeshealth.governance.api;

import com.opeshealth.governance.application.DocumentBrandingService;
import com.opeshealth.governance.application.DocumentBrandingService.Branding;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Document letterhead (audit fix E; flag api.governance, default OFF => 404): effective read per facility, admin write with If-Match (0 creates). */
@RestController
@RequestMapping("/api/v1/governance/document-branding")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class DocumentBrandingController extends GovernanceApi {
    private final DocumentBrandingService service;

    public DocumentBrandingController(DocumentBrandingService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    public record View(String facilityId, String organisationName, String facilityName, String address, String phone, String email, String taxId, String registrationId,
                       String logoDataUrl, String watermarkText, String updatedAt, String updatedBy, long version) {}

    public record Request(String organisationName, String facilityName, String address, String phone, String email, String taxId, String registrationId, String logoDataUrl,
                          String watermarkText) {}

    @GetMapping
    public View get(@RequestParam(required = false) String facilityId) { return view(service.effective(gate(), facilityId)); }

    @PutMapping("/{facilityId}")
    public View put(@PathVariable String facilityId, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) Request r) {
        var ctx = gate();
        service.authorizeWrite(ctx);   // role before If-Match / body validation
        Long v = parse(ifMatch == null ? null : ifMatch.replace("\"", "").strip(), Long::valueOf, "If-Match");
        return view(service.put(ctx, facilityId, r == null ? null : new DocumentBrandingService.Input(r.organisationName(), r.facilityName(), r.address(), r.phone(), r.email(),
                r.taxId(), r.registrationId(), r.logoDataUrl(), r.watermarkText()), v));
    }

    static View view(Branding b) {
        return new View(b.facilityId(), b.organisationName(), b.facilityName(), b.address(), b.phone(), b.email(), b.taxId(), b.registrationId(), b.logoDataUrl(), b.watermarkText(),
                b.updatedAt() == null ? null : b.updatedAt().toString(), b.updatedBy(), b.version());
    }
}
