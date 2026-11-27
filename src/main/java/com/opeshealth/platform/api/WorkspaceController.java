package com.opeshealth.platform.api;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.application.workspace.WorkspaceService;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.domain.Workspaces;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Services-based workspaces. HIDE, NEVER BLOCK: the response tells clients what to show; module flags and RBAC remain the enforcement of every other
 * endpoint. Product 'platform' (no API-key access). Kernel, so no feature flag. The role check runs before any header or body is read.
 */
@RestController
@RequestMapping("/api/v1/platform")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class WorkspaceController {
    public record ServicesChange(String facilityType, List<String> services, String reason) {}

    private final WorkspaceService service;

    public WorkspaceController(WorkspaceService service) { this.service = service; }

    @GetMapping("/workspace")
    public ResponseEntity<Workspaces.Workspace> workspace(@RequestParam(required = false) String facilityId,
                                                          @RequestHeader(value = "If-None-Match", required = false) String ifNoneMatch) {
        TenantContext ctx = TenantContextHolder.require();
        WorkspaceService.authorizeStaff(ctx);
        var r = service.workspace(ctx, facilityId);
        if (Workspaces.ifNoneMatch(ifNoneMatch, r.etag())) return ResponseEntity.status(HttpStatus.NOT_MODIFIED).eTag(r.etag()).build();
        return ResponseEntity.ok().eTag(r.etag()).header("Cache-Control", "private, no-cache").body(r.workspace());
    }

    @GetMapping("/facilities/{id}/services")
    public ResponseEntity<WorkspaceService.FacilityServices> services(@PathVariable String id) {
        TenantContext ctx = TenantContextHolder.require();
        WorkspaceService.authorizeAdmin(ctx);
        var v = service.services(ctx, id);
        return ResponseEntity.ok().eTag("\"" + v.version() + "\"").body(v);
    }

    @PutMapping("/facilities/{id}/services")
    public ResponseEntity<WorkspaceService.FacilityServices> setServices(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch,
            @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) ServicesChange in) {
        TenantContext ctx = TenantContextHolder.require();
        WorkspaceService.authorizeAdmin(ctx);
        var v = service.setServices(ctx, id, version(ifMatch), key, in == null ? null : new WorkspaceService.Change(in.facilityType(), in.services(), in.reason()));
        return ResponseEntity.ok().eTag("\"" + v.version() + "\"").body(v);
    }

    static Long version(String ifMatch) {
        if (ifMatch == null || ifMatch.isBlank()) return null;
        String s = ifMatch.trim();
        if (s.startsWith("W/")) s = s.substring(2);
        s = s.replace("\"", "");
        try { return Long.parseLong(s); } catch (NumberFormatException e) { throw new Failure(Kind.INVALID, "If-Match must be the facility version"); }
    }
}
