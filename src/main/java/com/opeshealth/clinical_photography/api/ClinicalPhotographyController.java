package com.opeshealth.clinical_photography.api;

import com.opeshealth.clinical_photography.application.ClinicalMediaService;
import com.opeshealth.clinical_photography.application.ClinicalMediaService.Asset;
import com.opeshealth.clinical_photography.application.StoragePort.SignedUrl;
import com.opeshealth.platform.application.DocumentStoreException;
import com.opeshealth.platform.application.DocumentStoreException.Kind;
import com.opeshealth.platform.application.TenantContextHolder;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Module 100 clinical photography / media registry (flag api.clinical_photography, default OFF, 404 when OFF). Metadata, consent link, SHA-256 and an
 * object-storage reference; bytes go straight to object storage through short-lived signed URLs.
 */
@RestController
@RequestMapping("/api/v1/clinical-photography")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ClinicalPhotographyController {
    public record AssetRequest(String facilityId, String patientId, String encounterRef, String contentType, String bodySite, String description, String consentRef, String consentScope, String sha256, Long sizeBytes, String capturedAt) {}
    public record AssetView(String id, String facilityId, String patientId, String encounterRef, String mediaType, String contentType, String bodySite, String description, String consentRef, String consentScope,
                            String sha256, long sizeBytes, String status, String retireReason, String capturedBy, String capturedAt, long version, String createdAt, String updatedAt) {}
    public record AssetPage(List<AssetView> items, String nextCursor) {}
    public record UrlView(String url, String method, String expiresAt) {}
    public record RegisteredView(AssetView asset, UrlView upload) {}
    public record UpdateRequest(String bodySite, String description) {}
    public record RetireRequest(String reason) {}

    private final ClinicalMediaService service;

    public ClinicalPhotographyController(ClinicalMediaService service) { this.service = service; }

    static AssetView view(Asset a) {
        return new AssetView(a.id().toString(), a.facilityId(), a.patientId(), a.encounterRef(), a.mediaType(), a.contentType(), a.bodySite(), a.description(), a.consentRef(), a.consentScope(), a.sha256(), a.sizeBytes(),
                a.status(), a.retireReason(), a.capturedBy(), a.capturedAt().toString(), a.version(), a.createdAt().toString(), a.updatedAt().toString());
    }
    static UrlView view(SignedUrl u) { return u == null ? null : new UrlView(u.url(), u.method(), u.expiresAt().toString()); }
    private static UUID uuid(String id) {
        try { return UUID.fromString(id); } catch (RuntimeException e) { throw new DocumentStoreException(Kind.NOT_FOUND, "media asset not found"); }
    }
    static Long ifMatch(String h) {
        if (h == null || h.isBlank()) return null;
        String v = h.strip();
        if (v.startsWith("W/")) v = v.substring(2);
        try { return Long.parseLong(v.replace("\"", "")); } catch (NumberFormatException e) { return -1L; }
    }

    @PostMapping("/assets") @ResponseStatus(HttpStatus.CREATED)
    public RegisteredView register(@RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) AssetRequest in) {
        var ctx = TenantContextHolder.require();
        var r = in == null ? new AssetRequest(null, null, null, null, null, null, null, null, null, null, null) : in;
        var x = service.register(ctx, key, r.facilityId(), r.patientId(), r.encounterRef(), r.contentType(), r.bodySite(), r.description(), r.consentRef(), r.consentScope(), r.sha256(), r.sizeBytes(), r.capturedAt());
        return new RegisteredView(view(x.asset()), view(x.upload()));
    }

    @GetMapping("/assets")
    public AssetPage list(@RequestParam(required = false) String patientId, @RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.list(TenantContextHolder.require(), patientId, status, cursor, limit);
        return new AssetPage(p.items().stream().map(ClinicalPhotographyController::view).toList(), p.nextCursor());
    }

    @GetMapping("/assets/{id}")
    public AssetView get(@PathVariable String id) { return view(service.get(TenantContextHolder.require(), uuid(id))); }

    @PutMapping("/assets/{id}")
    public AssetView update(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) UpdateRequest in) {
        var ctx = TenantContextHolder.require();
        return view(service.update(ctx, uuid(id), ifMatch(ifMatch), in == null ? null : in.bodySite(), in == null ? null : in.description()));
    }

    @PostMapping("/assets/{id}/confirm-upload")
    public AssetView confirm(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        return view(service.confirmUpload(TenantContextHolder.require(), uuid(id), ifMatch(ifMatch)));
    }

    @PostMapping("/assets/{id}/retire")
    public AssetView retire(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) RetireRequest in) {
        return view(service.retire(TenantContextHolder.require(), uuid(id), ifMatch(ifMatch), in == null ? null : in.reason()));
    }

    @PostMapping("/assets/{id}/download-url")
    public UrlView downloadUrl(@PathVariable String id) { return view(service.downloadUrl(TenantContextHolder.require(), uuid(id))); }
}
