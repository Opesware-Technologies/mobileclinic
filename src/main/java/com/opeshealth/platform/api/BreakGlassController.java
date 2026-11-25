package com.opeshealth.platform.api;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.access.BreakGlassService;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * feat/rbac-tightening: break-glass for admins. Product 'platform' (never reachable with an API key), kernel (no feature flag). Admin only; the role check
 * runs before any header or body is read. Opening a session is audited BREAK_GLASS_ACCESS and alerts the facility's other admins.
 */
@RestController
@RequestMapping("/api/v1/platform")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class BreakGlassController {
    public record StartBody(String patientId, String purposeCode, String purposeText) {}
    public record SessionView(String id, String patientId, String facilityId, String actorId, String purposeCode, String purposeText, String startedAt, String expiresAt,
                              boolean active, String verification) {}
    public record SessionPage(List<SessionView> items, String nextCursor) {}
    public record PurposeView(String code, String labelEn, String labelFr, boolean enabled, int sortOrder) {}
    public record SettingsView(int sessionMinutes, List<PurposeView> purposes, boolean defaults, String verification, String updatedBy, String updatedAt, long version) {}
    public record SettingsBody(Integer sessionMinutes, List<PurposeView> purposes) {}

    private final BreakGlassService service;

    public BreakGlassController(BreakGlassService service) { this.service = service; }

    @PostMapping("/break-glass-sessions")
    public ResponseEntity<SessionView> start(@RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) StartBody in) {
        TenantContext ctx = TenantContextHolder.require();
        BreakGlassService.authorizeStart(ctx);
        var s = service.start(ctx, in == null ? null : new BreakGlassService.StartRequest(in.patientId(), in.purposeCode(), in.purposeText()), key);
        return ResponseEntity.status(HttpStatus.CREATED).body(view(s));
    }

    @GetMapping("/break-glass-sessions")
    public SessionPage list(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        TenantContext ctx = TenantContextHolder.require();
        BreakGlassService.authorizeSettings(ctx);
        var p = service.list(ctx, cursor, limit);
        return new SessionPage(p.items().stream().map(BreakGlassController::view).toList(), p.nextCursor());
    }

    @GetMapping("/break-glass-settings")
    public ResponseEntity<SettingsView> settings() {
        TenantContext ctx = TenantContextHolder.require();
        BreakGlassService.authorizeSettings(ctx);
        var s = service.settings(ctx);
        return ResponseEntity.ok().eTag("\"" + s.version() + "\"").body(view(s));
    }

    @PutMapping("/break-glass-settings")
    public ResponseEntity<SettingsView> setSettings(@RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                                    @RequestBody(required = false) SettingsBody in) {
        TenantContext ctx = TenantContextHolder.require();
        BreakGlassService.authorizeSettings(ctx);
        Long version = WorkspaceController.version(ifMatch);
        var change = in == null ? null : new BreakGlassService.SettingsChange(in.sessionMinutes(), in.purposes() == null ? null
                : in.purposes().stream().map(p -> p == null ? null : new BreakGlassService.Purpose(p.code(), p.labelEn(), p.labelFr(), p.enabled(), p.sortOrder())).toList());
        var s = service.setSettings(ctx, version, key, change);
        return ResponseEntity.ok().eTag("\"" + s.version() + "\"").body(view(s));
    }

    static SessionView view(BreakGlassService.Session s) {
        return new SessionView(s.id(), s.patientId(), s.facilityId(), s.actorId(), s.purposeCode(), s.purposeText(), s.startedAt().toString(), s.expiresAt().toString(),
                s.expiresAt().isAfter(java.time.Instant.now()), BreakGlassService.VERIFICATION_NOTE);
    }

    static SettingsView view(BreakGlassService.Settings s) {
        return new SettingsView(s.sessionMinutes(), s.purposes().stream().map(p -> new PurposeView(p.code(), p.labelEn(), p.labelFr(), p.enabled(), p.sortOrder())).toList(), s.defaults(),
                BreakGlassService.VERIFICATION_NOTE, s.updatedBy(), s.updatedAt() == null ? null : s.updatedAt().toString(), s.version());
    }
}
