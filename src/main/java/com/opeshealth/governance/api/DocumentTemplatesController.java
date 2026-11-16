package com.opeshealth.governance.api;

import com.opeshealth.governance.application.DocumentTemplateService;
import com.opeshealth.governance.application.DocumentTemplateService.Template;
import com.opeshealth.governance.application.GovernanceException;
import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Versioned document templates (flag api.governance, default OFF => 404). Role check precedes body parsing (body is taken raw); content is clinic-entered only. */
@RestController
@RequestMapping("/api/v1/governance/document-templates")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class DocumentTemplatesController extends GovernanceApi {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final DocumentTemplateService service;

    public DocumentTemplatesController(DocumentTemplateService service, TenantFeatureFlags flags) { super(flags); this.service = service; }

    public record View(String id, String facilityId, String name, String templateType, String content, String status, long version, String createdAt, String createdBy, String updatedAt, String updatedBy) {}
    public record Page(List<View> items, String nextCursor) {}
    public record VersionView(String templateId, long version, String name, String content, String status, String createdAt, String createdBy) {}
    public record VersionPage(List<VersionView> items, String nextCursor) {}

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public View create(@RequestBody(required = false) String body, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        service.requireWrite(ctx);
        requireKey(key);
        return view(service.create(ctx, input(body), key));
    }

    @PutMapping("/{id}")
    public View update(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String body) {
        var ctx = gate();
        service.requireWrite(ctx);
        if (ifMatch == null || ifMatch.isBlank()) throw new GovernanceException(Kind.INVALID, "If-Match header (template version) is required");
        long v;
        try { v = Long.parseLong(ifMatch.replace("W/", "").replace("\"", "").trim()); } catch (NumberFormatException e) { throw new GovernanceException(Kind.INVALID, "invalid If-Match"); }
        return view(service.update(ctx, id, v, input(body)));
    }

    @GetMapping
    public Page list(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.list(gate(), cursor, bounded(limit));
        return new Page(p.items().stream().map(DocumentTemplatesController::view).toList(), p.nextCursor());
    }

    @GetMapping("/{id}")
    public View get(@PathVariable String id) { return view(service.get(gate(), id)); }

    @GetMapping("/{id}/versions")
    public VersionPage versions(@PathVariable String id, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.versions(gate(), id, cursor, bounded(limit));
        return new VersionPage(p.items().stream().map(v -> new VersionView(v.templateId(), v.version(), v.name(), v.content(), v.status(), v.createdAt().toString(), v.createdBy())).toList(), p.nextCursor());
    }

    private static DocumentTemplateService.Input input(String raw) {
        JsonNode b;
        try { b = raw == null || raw.isBlank() ? null : JSON.readTree(raw); } catch (RuntimeException e) { throw new GovernanceException(Kind.INVALID, "request body is not valid JSON"); }
        if (b == null || !b.isObject()) throw new GovernanceException(Kind.INVALID, "request body must be a JSON object");
        return new DocumentTemplateService.Input(str(b, "name"), str(b, "templateType"), str(b, "content"), str(b, "status"), str(b, "facilityId"));
    }

    private static String str(JsonNode b, String f) {
        JsonNode n = b.get(f);
        if (n == null || n.isNull()) return null;
        if (!n.isString()) throw new GovernanceException(Kind.INVALID, f + " must be a string");
        return n.asString();
    }

    static View view(Template t) {
        return new View(t.id(), t.facilityId(), t.name(), t.templateType(), t.content(), t.status(), t.version(), t.createdAt().toString(), t.createdBy(), t.updatedAt().toString(), t.updatedBy());
    }
}
