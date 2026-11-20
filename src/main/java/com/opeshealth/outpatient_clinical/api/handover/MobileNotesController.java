package com.opeshealth.outpatient_clinical.api.handover;

import com.opeshealth.outpatient_clinical.application.handover.MobileNotesRepository.Handover;
import com.opeshealth.outpatient_clinical.application.handover.MobileNotesRepository.ProgressNote;
import com.opeshealth.outpatient_clinical.application.handover.MobileNotesService;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Mobile practitioner: shift handover (SBAR) and progress notes. Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header,
 * path or body validation, so a refused role always gets 403 first.
 */
@RestController
@RequestMapping("/api/v1/outpatient-clinical")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MobileNotesController {
    public static final String FLAG = "api.mobile_practitioner";

    public record HandoverView(String id, String facilityId, String patientId, String patientName, String clinicNumber, String situation, String background, String assessment,
                               String recommendation, String writtenBy, String writtenAt, String acknowledgedBy, String acknowledgedAt, String status, long version) {}
    public record HandoverPageView(List<HandoverView> items, String nextCursor) {}
    public record NoteView(String id, String facilityId, String patientId, String patientName, String clinicNumber, String template, String subjective, String objective,
                           String assessment, String plan, String status, String author, String createdAt, String signedAt, long version) {}
    public record NoteList(List<NoteView> items) {}

    private final MobileNotesService service;
    private final TenantFeatureFlags flags;

    public MobileNotesController(MobileNotesService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    @GetMapping("/handovers")
    public HandoverPageView handovers(@RequestParam(required = false) String facilityId, @RequestParam(required = false) String status,
                                      @RequestParam(required = false) String cursor, @RequestParam(required = false) String limit) {
        TenantContext ctx = gate();
        service.authorizeHandover(ctx);
        var page = service.handovers(ctx, facilityId, status, cursor, limit(limit));
        return new HandoverPageView(page.items().stream().map(MobileNotesController::view).toList(), page.nextCursor());
    }

    @GetMapping("/handovers/{id}")
    public HandoverView handover(@PathVariable String id) {
        TenantContext ctx = gate();
        service.authorizeHandover(ctx);
        return view(service.handover(ctx, id));
    }

    @PostMapping("/handovers")
    @ResponseStatus(HttpStatus.CREATED)
    public HandoverView writeHandover(@RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String body) {
        TenantContext ctx = gate();
        service.authorizeHandover(ctx);
        String[] b = fields(body, "patientId", "situation", "background", "assessment", "recommendation");
        return view(service.writeHandover(ctx, new MobileNotesService.SbarInput(b[0], b[1], b[2], b[3], b[4]), key));
    }

    @PostMapping("/handovers/{id}/acknowledge")
    public HandoverView acknowledge(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        TenantContext ctx = gate();
        service.authorizeHandover(ctx);
        return view(service.acknowledge(ctx, id, ifMatch));
    }

    @GetMapping("/patients/{patientId}/progress-notes")
    public NoteList notes(@PathVariable String patientId) {
        TenantContext ctx = gate();
        service.authorizeNoteRead(ctx);
        return new NoteList(service.notes(ctx, patientId).stream().map(MobileNotesController::view).toList());
    }

    @PostMapping("/progress-notes")
    @ResponseStatus(HttpStatus.CREATED)
    public NoteView writeNote(@RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String body) {
        TenantContext ctx = gate();
        service.authorizeNoteWrite(ctx);
        String[] b = fields(body, "patientId", "template", "subjective", "objective", "assessment", "plan");
        return view(service.writeNote(ctx, new MobileNotesService.NoteInput(b[0], b[1], b[2], b[3], b[4], b[5]), key));
    }

    @PostMapping("/progress-notes/{id}/sign")
    public NoteView sign(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        TenantContext ctx = gate();
        service.authorizeNoteWrite(ctx);
        return view(service.sign(ctx, id, ifMatch));
    }

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** A JSON object of optional string fields, parsed only after the role check. */
    static String[] fields(String raw, String... names) {
        if (raw == null || raw.isBlank()) throw new Failure(Kind.INVALID, "body is required");
        JsonNode b;
        try { b = JSON.readTree(raw); } catch (RuntimeException e) { throw new Failure(Kind.INVALID, "request body is not valid JSON"); }
        if (b == null || !b.isObject()) throw new Failure(Kind.INVALID, "request body must be a JSON object");
        String[] out = new String[names.length];
        for (int i = 0; i < names.length; i++) {
            JsonNode n = b.get(names[i]);
            if (n == null || n.isNull()) continue;
            if (!n.isString()) throw new Failure(Kind.INVALID, names[i] + " must be a string");
            out[i] = n.asString();
        }
        return out;
    }

    static int limit(String raw) {
        if (raw == null || raw.isBlank()) return 50;
        try { return Integer.parseInt(raw.trim()); } catch (NumberFormatException e) { throw new Failure(Kind.INVALID, "invalid limit"); }
    }

    private static String s(Instant i) { return i == null ? null : i.toString(); }

    static HandoverView view(Handover h) {
        return new HandoverView(h.id(), h.facilityId(), h.patientId(), h.patientName(), h.clinicNumber(), h.situation(), h.background(), h.assessment(), h.recommendation(),
                h.writtenBy(), s(h.writtenAt()), h.acknowledgedBy(), s(h.acknowledgedAt()), h.acknowledged() ? "acknowledged" : "open", h.version());
    }

    static NoteView view(ProgressNote n) {
        return new NoteView(n.id(), n.facilityId(), n.patientId(), n.patientName(), n.clinicNumber(), n.template(), n.subjective(), n.objective(), n.assessment(), n.plan(),
                n.status(), n.author(), s(n.createdAt()), s(n.signedAt()), n.version());
    }
}
