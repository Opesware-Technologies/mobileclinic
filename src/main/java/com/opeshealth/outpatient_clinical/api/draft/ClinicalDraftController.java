package com.opeshealth.outpatient_clinical.api.draft;

import com.opeshealth.outpatient_clinical.application.draft.ClinicalDraftService;
import com.opeshealth.outpatient_clinical.application.handover.MobileNotesService;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Server drafts + editing lease for "Continue on another device": encounter and treatment drafts (not yet recorded) and draft progress notes. Flag
 * api.mobile_practitioner (default OFF => 404); clinician only; the role check runs before any header, path or body validation. ETag = draft version;
 * PUT needs If-Match (412 on mismatch), except the PUT that starts an encounter / treatment draft.
 */
@RestController
@RequestMapping("/api/v1/outpatient-clinical")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ClinicalDraftController {
    public static final String FLAG = "api.mobile_practitioner";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    public record LeaseView(String deviceLinkId, String device, String deviceLabel, String expiresAt) {}
    public record DraftView(String kind, String id, String patientId, String facilityId, String step, JsonNode form, String status, String updatedAt, long version, LeaseView lease) {}

    private final ClinicalDraftService service;
    private final TenantFeatureFlags flags;

    public ClinicalDraftController(ClinicalDraftService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        service.authorize(ctx);
        return ctx;
    }

    @GetMapping("/encounters/{id}/draft")
    public ResponseEntity<DraftView> encounter(@PathVariable String id) { return get("encounter", id); }

    @PutMapping("/encounters/{id}/draft")
    public ResponseEntity<DraftView> putEncounter(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String body) {
        return putForm("encounter", id, ifMatch, body);
    }

    @PostMapping("/encounters/{id}/draft/lease")
    public LeaseView leaseEncounter(@PathVariable String id, @RequestBody(required = false) String body) { return lease("encounter", id, body); }

    @GetMapping("/treatments/{id}/draft")
    public ResponseEntity<DraftView> treatment(@PathVariable String id) { return get("treatment", id); }

    @PutMapping("/treatments/{id}/draft")
    public ResponseEntity<DraftView> putTreatment(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String body) {
        return putForm("treatment", id, ifMatch, body);
    }

    @PostMapping("/treatments/{id}/draft/lease")
    public LeaseView leaseTreatment(@PathVariable String id, @RequestBody(required = false) String body) { return lease("treatment", id, body); }

    @GetMapping("/progress-notes/{id}/draft")
    public ResponseEntity<DraftView> note(@PathVariable String id) { return get("progress_note", id); }

    @PutMapping("/progress-notes/{id}/draft")
    public ResponseEntity<DraftView> putNote(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String body) {
        TenantContext ctx = gate();
        JsonNode b = object(body);
        JsonNode f = b.get("form");
        if (f == null || !f.isObject()) throw new Failure(Kind.INVALID, "form must be an object {template, subjective, objective, assessment, plan}");
        var in = new MobileNotesService.NoteInput(null, str(f, "template"), str(f, "subjective"), str(f, "objective"), str(f, "assessment"), str(f, "plan"));
        return ok(service.putNote(ctx, id, in, str(b, "step"), ifMatch), HttpStatus.OK);
    }

    @PostMapping("/progress-notes/{id}/draft/lease")
    public LeaseView leaseNote(@PathVariable String id, @RequestBody(required = false) String body) { return lease("progress_note", id, body); }

    private ResponseEntity<DraftView> get(String kind, String id) {
        TenantContext ctx = gate();
        return ok(service.get(ctx, kind, id), HttpStatus.OK);
    }

    private ResponseEntity<DraftView> putForm(String kind, String id, String ifMatch, String body) {
        TenantContext ctx = gate();
        JsonNode b = object(body);
        JsonNode f = b.get("form");
        if (f != null && !f.isNull() && !f.isObject()) throw new Failure(Kind.INVALID, "form must be a JSON object");
        var v = service.putForm(ctx, kind, id, str(b, "patientId"), str(b, "step"), f == null || f.isNull() ? null : JSON.writeValueAsString(f), str(b, "status"), ifMatch);
        return ok(v, v.version() == 1 ? HttpStatus.CREATED : HttpStatus.OK);
    }

    private LeaseView lease(String kind, String id, String body) {
        TenantContext ctx = gate();
        JsonNode b = object(body);
        JsonNode t = b.get("takeOver");
        if (t != null && !t.isNull() && !t.isBoolean()) throw new Failure(Kind.INVALID, "takeOver must be a boolean");
        var l = service.lease(ctx, kind, id, str(b, "deviceLinkId"), str(b, "device"), t != null && t.asBoolean());
        return new LeaseView(l.linkId(), l.device(), l.label(), s(l.expiresAt()));
    }

    private static ResponseEntity<DraftView> ok(ClinicalDraftService.View v, HttpStatus status) {
        JsonNode form = JSON.readTree(v.formJson() == null ? "{}" : v.formJson());
        LeaseView lease = v.lease() == null ? null : new LeaseView(v.lease().linkId(), v.lease().device(), v.lease().label(), s(v.lease().expiresAt()));
        return ResponseEntity.status(status).eTag("\"" + v.version() + "\"").cacheControl(CacheControl.noStore())
                .body(new DraftView(v.kind(), v.id(), v.patientId(), v.facilityId(), v.step(), form, v.status(), s(v.updatedAt()), v.version(), lease));
    }

    private static JsonNode object(String raw) {
        if (raw == null || raw.isBlank()) throw new Failure(Kind.INVALID, "body is required");
        JsonNode b;
        try { b = JSON.readTree(raw); } catch (RuntimeException e) { throw new Failure(Kind.INVALID, "request body is not valid JSON"); }
        if (b == null || !b.isObject()) throw new Failure(Kind.INVALID, "request body must be a JSON object");
        return b;
    }

    private static String str(JsonNode b, String f) {
        JsonNode n = b.get(f);
        if (n == null || n.isNull()) return null;
        if (!n.isString()) throw new Failure(Kind.INVALID, f + " must be a string");
        return n.asString();
    }

    private static String s(Instant i) { return i == null ? null : i.toString(); }
}
