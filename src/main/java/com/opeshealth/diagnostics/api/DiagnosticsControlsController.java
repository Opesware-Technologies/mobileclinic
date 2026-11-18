package com.opeshealth.diagnostics.api;

import static com.opeshealth.diagnostics.api.W3Body.*;

import com.opeshealth.diagnostics.application.DiagnosticsControlsService;
import com.opeshealth.diagnostics.application.DiagnosticsException;
import com.opeshealth.diagnostics.application.W3DiagnosticsRepository.*;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

/**
 * Clinic data of the lab and imaging controls (D1051-D1061; flag api.diagnostics): site codes, authorised signers, the release-separation setting and per-test reference
 * intervals. All of it starts EMPTY. Writes are admin only; the role is checked BEFORE the body is read.
 */
@RestController
@RequestMapping("/api/v1/diagnostics")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class DiagnosticsControlsController extends DiagnosticsApi {
    public record SiteCodeView(String facilityId, String code, String setBy, String setAt) {}
    public record SiteCodeList(List<SiteCodeView> items) {}
    public record SignerView(String id, String kind, String actorId, String displayName, String licenceNumber, String addedBy, String addedAt, boolean active, String revokedBy, String revokedAt, String revokeReason, long version) {}
    public record SignerList(List<SignerView> items) {}
    public record SettingView(boolean requireSeparateVerifier, String updatedBy, String updatedAt, long version) {}
    public record ReferenceView(String id, String testName, String parameter, String unit, String method, String sex, Integer ageMinYears, Integer ageMaxYears, BigDecimal low, BigDecimal high,
                                BigDecimal criticalLow, BigDecimal criticalHigh, String createdBy, String createdAt, boolean active, String retiredAt, String retireReason, long version) {}
    public record ReferenceList(List<ReferenceView> items, String status) {}

    private final DiagnosticsControlsService service;

    public DiagnosticsControlsController(DiagnosticsControlsService service, TenantFeatureFlags flags) { super(flags); this.service = service; }

    private static String s(java.time.Instant i) { return i == null ? null : i.toString(); }

    @GetMapping("/site-codes")
    public SiteCodeList siteCodes() { return new SiteCodeList(service.siteCodes(gate()).stream().map(c -> new SiteCodeView(c.facilityId(), c.code(), c.setBy(), s(c.setAt()))).toList()); }

    @PutMapping("/site-codes/{facilityId}")
    public SiteCodeView putSiteCode(@PathVariable String facilityId, @RequestBody(required = false) String raw) {
        var ctx = gate();
        service.requireWrite(ctx);
        var c = service.setSiteCode(ctx, facilityId, text(body(raw), "code"));
        return new SiteCodeView(c.facilityId(), c.code(), c.setBy(), s(c.setAt()));
    }

    @GetMapping("/authorised-signers")
    public SignerList signers(@RequestParam(required = false) String kind, @RequestParam(defaultValue = "true") boolean activeOnly) {
        return new SignerList(service.signers(gate(), kind, activeOnly).stream().map(DiagnosticsControlsController::view).toList());
    }

    @PostMapping("/authorised-signers")
    @ResponseStatus(HttpStatus.CREATED)
    public SignerView addSigner(@RequestBody(required = false) String raw, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        service.requireWrite(ctx);
        JsonNode b = body(raw);
        return view(service.addSigner(ctx, new DiagnosticsControlsService.SignerInput(text(b, "kind"), text(b, "actorId"), text(b, "displayName"), text(b, "licenceNumber")), key));
    }

    @PostMapping("/authorised-signers/{id}/revoke")
    public SignerView revokeSigner(@PathVariable String id, @RequestBody(required = false) String raw, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        var ctx = gate();
        service.requireWrite(ctx);
        JsonNode b = body(raw);
        return view(service.revokeSigner(ctx, id, text(b, "reason"), W3Body.ifMatch(ifMatch)));
    }

    @GetMapping("/lab-workflow-settings")
    public SettingView setting() { return view(service.setting(gate())); }

    @PutMapping("/lab-workflow-settings")
    public SettingView putSetting(@RequestBody(required = false) String raw, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        var ctx = gate();
        service.requireWrite(ctx);
        JsonNode b = body(raw);
        Boolean req = bool(b, "requireSeparateVerifier");
        if (req == null) throw new DiagnosticsException(DiagnosticsException.Kind.INVALID, "requireSeparateVerifier is required");
        return view(service.saveSetting(ctx, req, W3Body.ifMatch(ifMatch)));
    }

    /** {@code status} says UNSET while no reference exists: no interval, unit or critical limit is assumed. */
    @GetMapping("/lab-test-references")
    public ReferenceList references(@RequestParam(required = false) String testName, @RequestParam(defaultValue = "true") boolean activeOnly) {
        var items = service.references(gate(), testName, activeOnly).stream().map(DiagnosticsControlsController::view).toList();
        return new ReferenceList(items, items.isEmpty() ? "UNSET" : "CONFIGURED");
    }

    @PostMapping("/lab-test-references")
    @ResponseStatus(HttpStatus.CREATED)
    public ReferenceView addReference(@RequestBody(required = false) String raw, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        service.requireWrite(ctx);
        JsonNode b = body(raw);
        return view(service.addReference(ctx, new DiagnosticsControlsService.ReferenceInput(text(b, "testName"), text(b, "parameter"), text(b, "unit"), text(b, "method"), text(b, "sex"), integer(b, "ageMinYears"),
                integer(b, "ageMaxYears"), decimal(b, "low"), decimal(b, "high"), decimal(b, "criticalLow"), decimal(b, "criticalHigh")), key));
    }

    @PostMapping("/lab-test-references/{id}/retire")
    public ReferenceView retire(@PathVariable String id, @RequestBody(required = false) String raw, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        var ctx = gate();
        service.requireWrite(ctx);
        JsonNode b = body(raw);
        return view(service.retireReference(ctx, id, text(b, "reason"), W3Body.ifMatch(ifMatch)));
    }

    private static SignerView view(Signer s) { return new SignerView(s.id(), s.kind(), s.actorId(), s.displayName(), s.licenceNumber(), s.addedBy(), s(s.addedAt()), s.active(), s.revokedBy(), s(s.revokedAt()), s.revokeReason(), s.version()); }
    private static SettingView view(Setting s) { return new SettingView(s.requireSeparateVerifier(), s.updatedBy(), s(s.updatedAt()), s.version()); }
    private static ReferenceView view(Reference r) {
        return new ReferenceView(r.id(), r.testName(), r.parameter(), r.unit(), r.method(), r.sex(), r.ageMinYears(), r.ageMaxYears(), r.low(), r.high(), r.criticalLow(), r.criticalHigh(), r.createdBy(), s(r.createdAt()),
                r.retiredAt() == null, s(r.retiredAt()), r.retireReason(), r.version());
    }
}
