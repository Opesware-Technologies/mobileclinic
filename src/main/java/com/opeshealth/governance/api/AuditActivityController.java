package com.opeshealth.governance.api;

import com.opeshealth.governance.application.AuditActivityService;
import com.opeshealth.governance.application.AuditActivityService.Item;
import com.opeshealth.governance.application.AuditActivityService.Query;
import com.opeshealth.governance.application.AuditActivityService.Source;
import com.opeshealth.governance.application.AuditSettingsService;
import com.opeshealth.governance.application.GovernanceException;
import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Activity history (entity / actor timelines merging the audit trail and the sensitive-read log) and audit settings. Roles: admin, auditor. Flag api.governance. */
@RestController
@RequestMapping("/api/v1/governance/audit")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class AuditActivityController extends GovernanceApi {
    public record ActivityItemView(String source, String id, String at, String action, String actorId, String actorRoles, String facilityId, String entityId, String patientId,
                                   String recordKind, String access, String status, String details, Long sequence, String before, String after, String purpose, String deviceId,
                                   String appVersion, String clientTime) {}
    public record ActivityPage(List<ActivityItemView> items, String nextCursor) {}
    public record SettingsView(boolean patientAccessLogVisible, String updatedBy, String updatedAt, int version) {}
    public record SettingsRequest(Boolean patientAccessLogVisible) {}

    private final AuditActivityService service;
    private final AuditSettingsService settings;

    public AuditActivityController(AuditActivityService service, AuditSettingsService settings, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
        this.settings = settings;
    }

    @GetMapping("/entities/{type}/{id}/activity")
    public ResponseEntity<?> entity(@PathVariable String type, @PathVariable String id, @RequestParam(required = false) String from, @RequestParam(required = false) String to,
                                    @RequestParam(required = false) String action, @RequestParam(required = false) String source, @RequestParam(required = false) String format,
                                    @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        TenantContext ctx = gate();
        service.authorize(ctx);   // role before any parameter is used
        boolean csv = csv(format);
        var page = service.entity(ctx, type, id, query(from, to, action, source), cursor, csv ? AuditActivityService.CSV_MAX : bounded(limit));
        return respond(ctx, page, csv, "entity_activity", type + ":" + id);
    }

    @GetMapping("/actors/{actorId}/activity")
    public ResponseEntity<?> actor(@PathVariable String actorId, @RequestParam(required = false) String from, @RequestParam(required = false) String to,
                                   @RequestParam(required = false) String action, @RequestParam(required = false) String source, @RequestParam(required = false) String format,
                                   @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        TenantContext ctx = gate();
        service.authorize(ctx);
        boolean csv = csv(format);
        var page = service.actor(ctx, actorId, query(from, to, action, source), cursor, csv ? AuditActivityService.CSV_MAX : bounded(limit));
        return respond(ctx, page, csv, "actor_activity", actorId);
    }

    @GetMapping("/settings")
    public ResponseEntity<SettingsView> settings() {
        var s = settings.get(gate());
        return ResponseEntity.ok().eTag("\"" + s.version() + "\"").body(view(s));
    }

    @PutMapping("/settings")
    public ResponseEntity<SettingsView> putSettings(@RequestBody(required = false) SettingsRequest in, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        TenantContext ctx = gate();
        settings.requireChange(ctx);
        int v;
        try { v = Integer.parseInt(ifMatch == null ? "" : ifMatch.replace("W/", "").replace("\"", "").strip()); }
        catch (NumberFormatException e) { throw new GovernanceException(Kind.INVALID, "If-Match header with the settings version is required (0 = never set)"); }
        var s = settings.put(ctx, v, in == null ? null : in.patientAccessLogVisible());
        return ResponseEntity.ok().eTag("\"" + s.version() + "\"").body(view(s));
    }

    private static SettingsView view(AuditSettingsService.Settings s) {
        return new SettingsView(s.patientAccessLogVisible(), s.updatedBy(), s.updatedAt() == null ? null : s.updatedAt().toString(), s.version());
    }

    static boolean csv(String format) {
        if (format == null || format.equals("json")) return false;
        if (format.equals("csv")) return true;
        throw new GovernanceException(Kind.INVALID, "format must be json or csv");
    }

    static Instant instant(String v, String what) {
        if (v == null || v.isBlank()) return null;
        try { return Instant.parse(v); } catch (RuntimeException e) { throw new GovernanceException(Kind.INVALID, what + " must be an ISO-8601 instant"); }
    }

    private static Query query(String from, String to, String action, String source) {
        Set<String> actions = null;
        if (action != null && !action.isBlank()) {
            actions = new LinkedHashSet<>(Arrays.stream(action.split(",")).map(String::strip).filter(s -> !s.isEmpty()).toList());
            if (actions.size() > 30 || actions.stream().anyMatch(a -> !a.matches("[A-Z_]{2,40}"))) throw new GovernanceException(Kind.INVALID, "invalid action filter");
        }
        Source src = source == null ? Source.ALL : switch (source) {
            case "all" -> Source.ALL;
            case "audit" -> Source.AUDIT;
            case "read" -> Source.READ;
            default -> throw new GovernanceException(Kind.INVALID, "source must be all, audit or read");
        };
        return new Query(instant(from, "from"), instant(to, "to"), actions, src);
    }

    private ResponseEntity<?> respond(TenantContext ctx, AuditActivityService.Page page, boolean csv, String kind, String subject) {
        if (csv) {
            String body = AuditActivityService.csv(page.items());
            service.auditExport(ctx, kind, subject.length() > 200 ? subject.substring(0, 200) : subject, page.items().size());
            var b = ResponseEntity.ok().contentType(new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + kind + ".csv\"").header("Cache-Control", "no-store");
            if (page.nextCursor() != null) b = b.header("X-Next-Cursor", page.nextCursor());
            return b.body(body);
        }
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(new ActivityPage(page.items().stream().map(AuditActivityController::view).toList(), page.nextCursor()));
    }

    private static String s(Instant i) { return i == null ? null : i.toString(); }

    private static ActivityItemView view(Item i) {
        return new ActivityItemView(i.source(), i.id(), s(i.at()), i.action(), i.actorId(), i.actorRoles(), i.facilityId(), i.entityId(), i.patientId(), i.recordKind(), i.access(), i.status(),
                i.details(), i.sequence(), i.beforeJson(), i.afterJson(), i.purpose(), i.deviceId(), i.appVersion(), s(i.clientTime()));
    }
}
