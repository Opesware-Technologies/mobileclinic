package com.opeshealth.governance.api;

import com.opeshealth.governance.application.docservices.DocServicesService;
import com.opeshealth.governance.domain.docservices.DocServices.*;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Module 93 document rendering and verification (verification required: NIST FIPS 180-4, ISO/IEC 18004:2015). Flag api.document_services (default OFF => 404). Role is checked in the service before
 * any body or path value is parsed.
 */
@RestController
@RequestMapping("/api/v1/document-verification")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class DocServicesController {
    public static final String FLAG = "api.document_services";

    public record IssueBody(String facilityId, String kind, String templateRef, String templateText, Map<String, String> values) {}
    public record RevokeBody(String reason) {}
    public record VerifyBody(String code, String contentSha256) {}
    public record IssuedView(String id, String facilityId, String kind, String templateRef, String renderedText, String contentSha256, String verificationCode, String status, String issuedBy,
                             String issuedAt, String revokedBy, String revokedAt, String revocationReason, long version) {}
    public record IssuedPage(List<IssuedView> items, String nextCursor) {}
    public record VerificationView(String outcome, String documentId, String kind, String issuedAt) {}

    private final DocServicesService service;
    private final TenantFeatureFlags flags;

    public DocServicesController(DocServicesService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    private static String s(Object o) { return o == null ? null : o.toString(); }

    static IssuedView view(Issued d) {
        return new IssuedView(d.id(), d.facilityId(), d.kind(), d.templateRef(), d.renderedText(), d.contentSha256(), d.verificationCode(), d.status().db(), d.issuedBy(), s(d.issuedAt()), d.revokedBy(),
                s(d.revokedAt()), d.revocationReason(), d.version());
    }

    @PostMapping("/rendered-documents")
    @ResponseStatus(HttpStatus.CREATED)
    public IssuedView issue(@RequestBody(required = false) IssueBody in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate();
        return view(service.issue(ctx, in == null ? null : new DocServicesService.IssueInput(in.facilityId(), in.kind(), in.templateRef(), in.templateText(), in.values()), key));
    }

    @GetMapping("/rendered-documents")
    public IssuedPage list(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.list(gate(), cursor, limit);
        return new IssuedPage(p.items().stream().map(DocServicesController::view).toList(), p.nextCursor());
    }

    @GetMapping("/rendered-documents/{id}")
    public IssuedView get(@PathVariable String id) { return view(service.get(gate(), id)); }

    @PostMapping("/rendered-documents/{id}/revocation")
    public IssuedView revoke(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) RevokeBody in) {
        TenantContext ctx = gate();
        service.authorizeManage(ctx);
        return view(service.revoke(ctx, id, ifMatch, in == null ? null : in.reason()));
    }

    @PostMapping("/verifications")
    public VerificationView verify(@RequestBody(required = false) VerifyBody in) {
        TenantContext ctx = gate();
        var v = service.verify(ctx, in == null ? null : in.code(), in == null ? null : in.contentSha256());
        return new VerificationView(v.outcome().db(), v.documentId(), v.kind(), s(v.issuedAt()));
    }
}
