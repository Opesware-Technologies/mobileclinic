package com.opeshealth.outpatient_clinical.api.worklist;

import com.opeshealth.outpatient_clinical.application.worklist.WorklistRepository;
import com.opeshealth.outpatient_clinical.application.worklist.WorklistService;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask.Priority;
import com.opeshealth.outpatient_clinical.domain.worklist.WorklistItem;
import com.opeshealth.outpatient_clinical.domain.worklist.WorklistItem.*;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * The caller's own worklist (wave 6). Flag api.outpatient_clinical (off => 404). Roles: clinical staff (admin, clinician, triage_nurse, pharmacist,
 * lab_technician, radiographer), checked before any header or body is read. Only items assigned to the caller, within their facility scope, are visible.
 * Source links point at the source module's own endpoint, which re-authorises the reader (a link is never a grant).
 */
@RestController
@RequestMapping("/api/v1/outpatient-clinical/worklist/mine")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class WorklistController {
    public static final String FLAG = "api.outpatient_clinical";

    public record LinkView(String id, String type, String refId, String createdBy, String createdAt) {}
    public record ChatLink(String conversationId, String messageId, String href) {}
    public record SourceLink(String type, String id, String version, String href) {}
    public record ItemView(String id, String facilityId, String patientId, String sourceType, String sourceId, String sourceVersion, String origin, String priority, String status,
                           String legacyTaskType, String summaryEn, String summaryFr, String conversationId, String chatMessageId, String acknowledgedAt, String acknowledgedBy,
                           String startedAt, String completedAt, String completedBy, String completionNote, String createdAt, String updatedAt, long version) {}
    public record DetailView(ItemView item, ChatLink chat, SourceLink source, List<LinkView> links) {}
    public record ItemPage(List<ItemView> items, String nextCursor) {}
    public record CompleteBody(String note) {}
    public record ReassignBody(String assignee) {}

    private final WorklistService service;
    private final TenantFeatureFlags flags;

    public WorklistController(WorklistService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        service.authorize(ctx);
        return ctx;
    }

    private static String s(Object o) { return o == null ? null : o.toString(); }

    static ItemView view(WorklistItem i) {
        return new ItemView(i.id(), i.facilityId(), i.patientId(), i.sourceType() == null ? null : i.sourceType().db(), i.sourceId(), i.sourceVersion(), i.origin().db(),
                i.priority().db(), i.status().name(), i.taskType().db(), i.summaryEn(), i.summaryFr(), i.conversationId(), i.chatMessageId(), s(i.acknowledgedAt()), i.acknowledgedBy(),
                s(i.startedAt()), s(i.completedAt()), i.completedBy(), i.completionNote(), s(i.createdAt()), s(i.updatedAt()), i.version());
    }

    /** Where the source lives; the source endpoint applies its own RBAC to the reader. */
    static String sourceHref(SourceType t, String id) {
        if (t == null || id == null) return null;
        return switch (t) {
            case LAB_RESULT -> "/api/v1/outpatient-clinical/lab-results/" + id + "/loop";
            case IMAGING_RESULT -> "/api/v1/diagnostics/radiology-studies/" + id;
            case PRESCRIPTION -> "/api/v1/orders-medication/prescriptions/" + id;
            default -> null;
        };
    }

    private static <E> E parse(String v, java.util.function.Function<String, E> f, String what) {
        if (v == null || v.isBlank()) return null;
        try { return f.apply(v.trim()); } catch (IllegalArgumentException e) { throw new Failure(Kind.INVALID, "invalid " + what); }
    }

    private static final tools.jackson.databind.json.JsonMapper JSON = tools.jackson.databind.json.JsonMapper.builder().build();

    static <T> T body(String raw, Class<T> type) {
        try { return JSON.readValue(raw, type); } catch (RuntimeException e) { throw new Failure(Kind.INVALID, "request body is not valid JSON for this operation"); }
    }

    private static Instant instant(String v, String what) {
        if (v == null || v.isBlank()) return null;
        try { return Instant.parse(v.trim()); } catch (RuntimeException e) { throw new Failure(Kind.INVALID, "invalid " + what + " (ISO-8601 instant)"); }
    }

    @GetMapping
    public ItemPage mine(@RequestParam(required = false) String status, @RequestParam(required = false) String type, @RequestParam(required = false) String priority,
                         @RequestParam(required = false) String patientId, @RequestParam(required = false) String from, @RequestParam(required = false) String to,
                         @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        TenantContext ctx = gate();
        Set<Status> statuses = status == null || status.isBlank() ? Set.of()
                : new LinkedHashSet<>(Arrays.stream(status.split(",")).map(x -> parse(x, Status::fromDb, "status")).toList());
        var f = new WorklistRepository.Filter(statuses, parse(type, SourceType::fromDb, "type"), parse(priority, Priority::fromDb, "priority"),
                patientId == null || patientId.isBlank() ? null : patientId, instant(from, "from"), instant(to, "to"));
        var p = service.mine(ctx, f, cursor, limit);
        return new ItemPage(p.items().stream().map(WorklistController::view).toList(), p.nextCursor());
    }

    @GetMapping("/{id}")
    public ResponseEntity<DetailView> get(@PathVariable String id) {
        var d = service.get(gate(), id);
        WorklistItem i = d.item();
        ChatLink chat = i.chatMessageId() == null ? null : new ChatLink(i.conversationId(), i.chatMessageId(),
                "/api/v1/patient-engagement/clinical-messaging/conversations/" + i.conversationId() + "/messages");
        SourceLink src = i.sourceType() == null ? null : new SourceLink(i.sourceType().db(), i.sourceId(), i.sourceVersion(), sourceHref(i.sourceType(), i.sourceId()));
        var body = new DetailView(view(i), chat, src, d.links().stream().map(l -> new LinkView(l.id(), l.type().db(), l.refId(), l.createdBy(), s(l.createdAt()))).toList());
        return ResponseEntity.ok().eTag("\"" + i.version() + "\"").body(body);
    }

    @PostMapping("/{id}/start")
    public ResponseEntity<ItemView> start(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        var i = service.start(gate(), id, ifMatch);
        return ResponseEntity.ok().eTag("\"" + i.version() + "\"").body(view(i));
    }

    @PostMapping("/{id}/complete")
    public ResponseEntity<ItemView> complete(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch,
                                             @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String raw) {
        TenantContext ctx = gate();   // role before the body is read
        CompleteBody in = raw == null || raw.isBlank() ? null : body(raw, CompleteBody.class);
        var i = service.complete(ctx, id, ifMatch, key, in == null ? null : in.note());
        return ResponseEntity.ok().eTag("\"" + i.version() + "\"").body(view(i));
    }

    @PostMapping("/{id}/reassign")
    public ResponseEntity<ItemView> reassign(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch,
                                             @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String raw) {
        TenantContext ctx = gate();   // role before the body is read
        ReassignBody in = raw == null || raw.isBlank() ? null : body(raw, ReassignBody.class);
        var i = service.reassign(ctx, id, in == null ? null : in.assignee(), ifMatch, key);
        return ResponseEntity.ok().eTag("\"" + i.version() + "\"").body(view(i));
    }
}
