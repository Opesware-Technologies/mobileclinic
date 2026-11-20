package com.opeshealth.patient_access.api;

import com.opeshealth.patient_access.application.PatientAccessException;
import com.opeshealth.patient_access.application.PortalService;
import com.opeshealth.patient_access.application.PortalService.PortalPatient;
import com.opeshealth.patient_access.domain.PortalLink;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Safe patient portal (D421): admin link management + the patient's own reads. Flag api.patient_access (default OFF => 404). */
@RestController
@RequestMapping("/api/v1/patient-access")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PortalController extends PatientAccessApi {
    public record PortalLinkRequest(String patientId, String accountId) {}
    public record PortalLinkView(String id, String patientId, String accountId, String status, String linkedBy, String linkedAt, String revokedBy, String revokedAt,
                                 String relationship, List<String> scopes, String validUntil) {}
    public record PortalLinkSummaryList(List<PortalService.LinkSummary> items) {}
    public record PortalPolicyBody(Integer ageOfMajority) {}
    public record PortalLinkPage(List<PortalLinkView> items, String nextCursor) {}
    public record PortalPatientList(List<PortalPatient> items) {}

    private final PortalService service;

    public PortalController(PortalService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    private static PortalLinkView view(PortalLink l) {
        return new PortalLinkView(l.id(), l.patientId(), l.accountId(), l.status().db(), l.linkedBy(), l.linkedAt().toString(), l.revokedBy(), l.revokedAt() == null ? null : l.revokedAt().toString(),
                l.relationship().db(), l.scopes() == null ? null : l.scopes().stream().sorted().toList(), l.validUntil() == null ? null : l.validUntil().toString());
    }

    @PostMapping("/portal-links")
    @ResponseStatus(HttpStatus.CREATED)
    public PortalLinkView link(@RequestBody(required = false) String raw) {
        var ctx = gate();
        service.requireManage(ctx);   // role before the body is parsed
        return view(service.link(ctx, linkBody(raw)));
    }

    private static final tools.jackson.databind.json.JsonMapper JSON = tools.jackson.databind.json.JsonMapper.builder().build();

    /** {patientId, accountId, relationship?, scopes?: string[], validUntil?: ISO instant}; parsed only after the role check. */
    static PortalService.LinkRequest linkBody(String raw) {
        if (raw == null || raw.isBlank()) throw new PatientAccessException(PatientAccessException.Kind.INVALID, "body is required");
        tools.jackson.databind.JsonNode b;
        try { b = JSON.readTree(raw); } catch (RuntimeException e) { throw new PatientAccessException(PatientAccessException.Kind.INVALID, "request body is not valid JSON"); }
        if (b == null || !b.isObject()) throw new PatientAccessException(PatientAccessException.Kind.INVALID, "request body must be a JSON object");
        java.util.Set<String> scopes = null;
        var sc = b.get("scopes");
        if (sc != null && !sc.isNull()) {
            if (!sc.isArray()) throw new PatientAccessException(PatientAccessException.Kind.INVALID, "scopes must be an array of strings");
            scopes = new java.util.HashSet<>();
            for (var n : sc) { if (!n.isString()) throw new PatientAccessException(PatientAccessException.Kind.INVALID, "scopes must be an array of strings"); scopes.add(n.asString()); }
        }
        java.time.Instant until = null;
        String u = str(b, "validUntil");
        if (u != null) { try { until = java.time.Instant.parse(u); } catch (RuntimeException e) { throw new PatientAccessException(PatientAccessException.Kind.INVALID, "validUntil must be an ISO-8601 instant"); } }
        return new PortalService.LinkRequest(str(b, "patientId"), str(b, "accountId"), str(b, "relationship"), scopes, until);
    }

    private static String str(tools.jackson.databind.JsonNode b, String f) {
        var n = b.get(f);
        if (n == null || n.isNull()) return null;
        if (!n.isString()) throw new PatientAccessException(PatientAccessException.Kind.INVALID, f + " must be a string");
        return n.asString();
    }

    @GetMapping("/portal-policy")
    public PortalService.PortalPolicy policy() { return service.policy(gate()); }

    @PutMapping("/portal-policy")
    public PortalService.PortalPolicy setPolicy(@RequestBody(required = false) String raw) {
        var ctx = gate();
        service.requireManage(ctx);
        Integer age = null;
        if (raw != null && !raw.isBlank()) {
            tools.jackson.databind.JsonNode b;
            try { b = JSON.readTree(raw); } catch (RuntimeException e) { throw new PatientAccessException(PatientAccessException.Kind.INVALID, "request body is not valid JSON"); }
            var n = b == null ? null : b.get("ageOfMajority");
            if (n != null && n.isIntegralNumber()) age = n.asInt();
        }
        return service.setPolicy(ctx, age);
    }

    /** S-11: an adult patient sees who can access their record (guardian/caregiver links). */
    @GetMapping("/portal/patients/{id}/links")
    public PortalLinkSummaryList linksOnMyRecord(@PathVariable String id) {
        var ctx = gate(); service.requirePortalRole(ctx);
        return new PortalLinkSummaryList(service.linksOnMyRecord(ctx, id));
    }

    /** S-11: an adult patient revokes a guardian/caregiver link on their record. */
    @PostMapping("/portal/patients/{id}/links/{linkId}/revoke")
    public PortalService.LinkSummary revokeOnMyRecord(@PathVariable String id, @PathVariable String linkId) {
        var ctx = gate(); service.requirePortalRole(ctx);
        return service.revokeOnMyRecord(ctx, id, linkId);
    }

    @GetMapping("/portal-links")
    public PortalLinkPage links(@RequestParam(required = false) String patientId, @RequestParam(required = false) String accountId, @RequestParam(required = false) String cursor,
                                @RequestParam(defaultValue = "50") int limit) {
        var page = service.links(gate(), patientId, accountId, cursor, bounded(limit));
        return new PortalLinkPage(page.items().stream().map(PortalController::view).toList(), page.nextCursor());
    }

    @PostMapping("/portal-links/{id}/revoke")
    public PortalLinkView revoke(@PathVariable String id) { var ctx = gate(); service.requireManage(ctx); return view(service.revoke(ctx, id)); }

    @GetMapping("/portal/patients")
    public PortalPatientList myPatients() { return new PortalPatientList(service.myPatients(gate())); }

    @GetMapping("/portal/patients/{id}")
    public PortalPatient myPatient(@PathVariable String id) { return service.myPatient(gate(), id); }

    @GetMapping("/portal/patients/{id}/contact")
    public PortalService.PortalContact myContact(@PathVariable String id) {
        var ctx = gate(); service.requirePortalRole(ctx);
        return service.myContact(ctx, id);
    }

    @PutMapping("/portal/patients/{id}/contact")
    public PortalService.PortalContact updateMyContact(@PathVariable String id, @RequestBody(required = false) PortalService.ContactChange in,
                                                       @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        var ctx = gate(); service.requirePortalRole(ctx);   // role before headers/body are used
        Long v;
        try { v = ifMatch == null || ifMatch.isBlank() ? null : Long.parseLong(ifMatch.replace("W/", "").replace("\"", "").trim()); }
        catch (NumberFormatException e) { throw new com.opeshealth.patient_access.application.PatientAccessException(com.opeshealth.patient_access.application.PatientAccessException.Kind.INVALID, "invalid If-Match"); }
        return service.updateMyContact(ctx, id, v, in);
    }
}
