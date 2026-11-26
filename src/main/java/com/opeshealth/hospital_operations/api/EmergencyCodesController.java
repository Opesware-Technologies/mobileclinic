package com.opeshealth.hospital_operations.api;

import com.opeshealth.hospital_operations.application.EmergencyCodeService;
import com.opeshealth.hospital_operations.application.EmergencyCodeService.BroadcastView;
import com.opeshealth.hospital_operations.application.EmergencyCodeService.Code;
import com.opeshealth.hospital_operations.application.EmergencyCodeService.CodeInput;
import com.opeshealth.hospital_operations.application.OperationsException;
import com.opeshealth.hospital_operations.application.OperationsException.Kind;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Emergency-code catalogue and catalogue broadcasts (alerting standard). Flag api.hospital_operations (default OFF => 404). The role check runs before any header
 * or body is read. A broadcast body holds facilityId and locationText ONLY: any other field (patientId, patientName, notes...) is refused, so no patient data
 * can travel with an emergency code.
 */
@RestController
@RequestMapping("/api/v1/hospital-operations/emergency-codes")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class EmergencyCodesController extends OperationsApi {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Set<String> CODE_FIELDS = Set.of("code", "labelEn", "labelFr", "colourToken", "severity", "audienceRoles", "triggerRoles", "responseEn", "responseFr", "enabled");
    private static final Set<String> BROADCAST_FIELDS = Set.of("facilityId", "locationText");

    public record CodeView(String id, String code, String labelEn, String labelFr, String colourToken, String severity, List<String> audienceRoles, List<String> triggerRoles,
                           String responseEn, String responseFr, boolean enabled, String createdBy, String createdAt, String updatedBy, String updatedAt, long version) {}
    public record CodePage(List<CodeView> items, String nextCursor) {}
    public record BroadcastDto(String id, String codeId, String code, String labelEn, String labelFr, String colourToken, String severity, String responseEn, String responseFr,
                               String facilityId, String locationText, String raisedBy, String raisedAt, int recipients, String status, String endedBy, String endedAt,
                               long acknowledgements, boolean acknowledgedByMe, long version) {}
    public record BroadcastList(List<BroadcastDto> items) {}

    private final EmergencyCodeService service;

    public EmergencyCodesController(EmergencyCodeService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    private static String str(Instant i) { return i == null ? null : i.toString(); }

    static CodeView view(Code c) {
        return new CodeView(c.id(), c.code(), c.labelEn(), c.labelFr(), c.colourToken(), c.severity(), c.audienceRoles(), c.triggerRoles(), c.responseEn(), c.responseFr(), c.enabled(),
                c.createdBy(), str(c.createdAt()), c.updatedBy(), str(c.updatedAt()), c.version());
    }

    static BroadcastDto view(BroadcastView v) {
        var b = v.broadcast(); var c = v.code();
        return new BroadcastDto(b.id(), c.id(), c.code(), c.labelEn(), c.labelFr(), c.colourToken(), b.severity(), c.responseEn(), c.responseFr(), b.facilityId(), b.locationText(),
                b.raisedBy(), str(b.raisedAt()), b.recipients(), b.status(), b.endedBy(), str(b.endedAt()), v.acknowledgements(), v.acknowledgedByMe(), b.version());
    }

    static JsonNode object(String raw, Set<String> allowed) {
        if (raw == null || raw.isBlank()) throw new OperationsException(Kind.INVALID, "request body is required");
        JsonNode b;
        try { b = JSON.readTree(raw); } catch (RuntimeException e) { throw new OperationsException(Kind.INVALID, "request body is not valid JSON"); }
        if (b == null || !b.isObject()) throw new OperationsException(Kind.INVALID, "request body must be a JSON object");
        for (String f : b.propertyNames()) if (!allowed.contains(f)) throw new OperationsException(Kind.INVALID, "unknown field: " + f);
        return b;
    }

    static String text(JsonNode b, String f) {
        JsonNode n = b.get(f);
        if (n == null || n.isNull()) return null;
        if (!n.isString()) throw new OperationsException(Kind.INVALID, f + " must be a string");
        return n.asString();
    }

    static List<String> strings(JsonNode b, String f) {
        JsonNode n = b.get(f);
        if (n == null || n.isNull()) return null;
        if (!n.isArray()) throw new OperationsException(Kind.INVALID, f + " must be an array of strings");
        List<String> out = new ArrayList<>();
        for (JsonNode x : n) { if (!x.isString()) throw new OperationsException(Kind.INVALID, f + " must be an array of strings"); out.add(x.asString()); }
        return out;
    }

    static CodeInput input(String raw) {
        JsonNode b = object(raw, CODE_FIELDS);
        JsonNode e = b.get("enabled");
        if (e != null && !e.isNull() && !e.isBoolean()) throw new OperationsException(Kind.INVALID, "enabled must be a boolean");
        return new CodeInput(text(b, "code"), text(b, "labelEn"), text(b, "labelFr"), text(b, "colourToken"), text(b, "severity"), strings(b, "audienceRoles"), strings(b, "triggerRoles"),
                text(b, "responseEn"), text(b, "responseFr"), e == null || e.isNull() ? null : e.asBoolean());
    }

    @GetMapping
    public CodePage list(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        TenantContext ctx = gate();
        service.authorizeRead(ctx);
        var p = service.list(ctx, cursor, bounded(limit));
        return new CodePage(p.items().stream().map(EmergencyCodesController::view).toList(), p.nextCursor());
    }

    @GetMapping("/{id}")
    public CodeView get(@PathVariable String id) {
        TenantContext ctx = gate();
        service.authorizeRead(ctx);
        return view(service.get(ctx, id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CodeView create(@RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String raw) {
        TenantContext ctx = gate();
        service.authorizeWrite(ctx);
        return view(service.create(ctx, input(raw), requireKey(key)));
    }

    @PutMapping("/{id}")
    public CodeView replace(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String raw) {
        TenantContext ctx = gate();
        service.authorizeWrite(ctx);
        return view(service.replace(ctx, id, input(raw), ifMatch));
    }

    @PostMapping("/{id}/broadcasts")
    @ResponseStatus(HttpStatus.CREATED)
    public BroadcastDto broadcast(@PathVariable String id, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String raw) {
        TenantContext ctx = gate();
        service.authorizeRead(ctx);
        requireKey(key);
        JsonNode b = object(raw, BROADCAST_FIELDS);
        return view(service.broadcast(ctx, id, text(b, "facilityId"), text(b, "locationText"), key));
    }

    /** Active broadcasts for the caller (facility scope + audience); bounded to 100, newest first. */
    @GetMapping("/broadcasts/active")
    public BroadcastList active(@RequestParam(required = false) String facilityId) {
        TenantContext ctx = gate();
        service.authorizeRead(ctx);
        return new BroadcastList(service.active(ctx, facilityId).stream().map(EmergencyCodesController::view).toList());
    }

    @PostMapping("/broadcasts/{broadcastId}/acknowledgements")
    public BroadcastDto acknowledge(@PathVariable String broadcastId) {
        TenantContext ctx = gate();
        service.authorizeRead(ctx);
        return view(service.acknowledge(ctx, broadcastId));
    }

    @PostMapping("/broadcasts/{broadcastId}/end")
    public BroadcastDto end(@PathVariable String broadcastId, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        TenantContext ctx = gate();
        service.authorizeRead(ctx);
        return view(service.end(ctx, broadcastId, ifMatch));
    }
}
