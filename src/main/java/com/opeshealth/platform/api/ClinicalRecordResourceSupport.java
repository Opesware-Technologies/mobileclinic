package com.opeshealth.platform.api;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.records.ClinicalRecord;
import com.opeshealth.platform.application.records.ClinicalRecordException;
import com.opeshealth.platform.application.records.ClinicalRecordException.Kind;
import com.opeshealth.platform.application.records.ClinicalRecordService;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Shared REST behaviour for the generic clinical record resources (Pass 11a, D512): per-tenant flag (default OFF =&gt; 404), role check BEFORE body validation
 * (the body is taken as raw JSON and read only after the gate), Idempotency-Key required on create, If-Match on update. Subclasses only declare the base path.
 */
public abstract class ClinicalRecordResourceSupport {
    public record RecordView(String id, String facilityId, String patientId, String linkedPatientId, String kind, String reference, String status, String outcome, String outcomeAt,
                             JsonNode answers, String notes, String recordedBy, String recordedAt, String updatedBy, String updatedAt, long version) {}
    public record RecordPage(List<RecordView> items, String nextCursor) {}

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final ClinicalRecordService service;
    private final TenantFeatureFlags flags;
    private final String flag;

    protected ClinicalRecordResourceSupport(ClinicalRecordService service, TenantFeatureFlags flags, String flag) {
        this.service = service; this.flags = flags; this.flag = flag;
    }

    protected final ClinicalRecordService service() { return service; }

    protected final TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, flag)) throw new ClinicalRecordException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    @GetMapping
    public RecordPage list(@RequestParam(required = false) String kind, @RequestParam(required = false) String patientId, @RequestParam(required = false) String status,
                           @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.list(gate(), kind, patientId, status, cursor, limit);
        return new RecordPage(page.items().stream().map(ClinicalRecordResourceSupport::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public RecordView get(@PathVariable String id) { return view(service.get(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RecordView create(@RequestBody(required = false) String body, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate();
        service.requireWrite(ctx);
        if (key == null || key.isBlank()) throw new ClinicalRecordException(Kind.INVALID, "Idempotency-Key header is required");
        JsonNode b = object(body);
        return view(service.create(ctx, new ClinicalRecordService.CreateInput(str(b, "kind"), str(b, "patientId"), str(b, "linkedPatientId"), str(b, "facilityId"), str(b, "reference"),
                b.get("answers"), str(b, "notes")), key));
    }

    @PutMapping("/{id}")
    public RecordView update(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String body) {
        TenantContext ctx = gate();
        service.requireWrite(ctx);
        long v = version(ifMatch);
        JsonNode b = object(body);
        return view(service.update(ctx, id, v, new ClinicalRecordService.UpdateInput(str(b, "reference"), b.get("answers"), str(b, "notes"))));
    }

    /** Used by workflow resources only (subclasses expose it under {@code /{id}/transition}). */
    protected final RecordView doTransition(String id, String ifMatch, String body) {
        TenantContext ctx = gate();
        service.requireWrite(ctx);
        long v = version(ifMatch);
        JsonNode b = object(body);
        Instant at = null;
        String raw = str(b, "outcomeAt");
        if (raw != null) {
            try { at = Instant.parse(raw); } catch (DateTimeParseException e) { throw new ClinicalRecordException(Kind.INVALID, "invalid outcomeAt"); }
        }
        return view(service.transition(ctx, id, v, new ClinicalRecordService.TransitionInput(str(b, "to"), str(b, "outcome"), at)));
    }

    private static long version(String ifMatch) {
        if (ifMatch == null || ifMatch.isBlank()) throw new ClinicalRecordException(Kind.INVALID, "If-Match header (record version) is required");
        try { return Long.parseLong(ifMatch.replace("\"", "").replace("W/", "").trim()); } catch (NumberFormatException e) { throw new ClinicalRecordException(Kind.INVALID, "invalid If-Match"); }
    }

    private static JsonNode object(String raw) {
        JsonNode body;
        try { body = raw == null || raw.isBlank() ? null : JSON.readTree(raw); } catch (tools.jackson.core.JacksonException e) { throw new ClinicalRecordException(Kind.INVALID, "request body is not valid JSON"); }
        if (body == null || !body.isObject()) throw new ClinicalRecordException(Kind.INVALID, "request body must be a JSON object");
        return body;
    }

    private static String str(JsonNode b, String f) {
        JsonNode n = b.get(f);
        if (n == null || n.isNull()) return null;
        if (!n.isString()) throw new ClinicalRecordException(Kind.INVALID, f + " must be a string");
        return n.asString();
    }

    public static RecordView view(ClinicalRecord r) {
        JsonNode answers = JSON.readTree(r.answersJson());
        return new RecordView(r.id(), r.facilityId(), r.patientId(), r.linkedPatientId(), r.kind(), r.reference(), r.status(), r.outcome(), r.outcomeAt() == null ? null : r.outcomeAt().toString(),
                answers, r.notes(), r.recordedBy(), r.recordedAt().toString(), r.updatedBy(), r.updatedAt().toString(), r.version());
    }
}
