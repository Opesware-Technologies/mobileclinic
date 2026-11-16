package com.opeshealth.platform.api;

import com.opeshealth.platform.application.RoleCatalogueService;
import com.opeshealth.platform.application.RoleCatalogueService.RoleView;
import com.opeshealth.platform.application.RoleException;
import com.opeshealth.platform.application.RoleRepository.AssignmentEvent;
import com.opeshealth.platform.application.RoleRepository.PermissionEvent;
import com.opeshealth.platform.application.TenantContextHolder;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.web.bind.annotation.*;

/** Admin-only role catalogue (default deny). Product 'platform': no API-key access. Kernel, so no feature flag. */
@RestController
@RequestMapping("/api/v1/platform/roles")
public class RolesController {
    public record PermissionChange(Boolean allowed, String reason) {}
    public record AssignmentChange(String subjectId, String roleKey, String reason) {}
    public record Assignments(String subjectId, List<String> roles) {}

    private final RoleCatalogueService service;

    public RolesController(RoleCatalogueService service) { this.service = service; }

    @GetMapping
    public Map<String, List<RoleView>> list() { return Map.of("items", service.listRoles(TenantContextHolder.require())); }

    @PutMapping("/{roleKey}/permissions/{code}")
    public org.springframework.http.ResponseEntity<RoleView> setPermission(@PathVariable String roleKey, @PathVariable String code,
            @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) PermissionChange in) {
        var ctx = TenantContextHolder.require();
        RoleCatalogueService.requireAdminRole(ctx);   // role before body
        if (in == null || in.allowed() == null) throw new RoleException(RoleException.Kind.INVALID, "allowed is required");
        RoleView v = service.setPermission(ctx, roleKey, code, in.allowed(), in.reason(), ifMatch == null || ifMatch.isBlank() ? null : ifMatch);
        return org.springframework.http.ResponseEntity.ok().eTag(v.etag()).body(v);
    }

    @GetMapping("/permission-history")
    public Map<String, List<PermissionEvent>> permissionHistory(@RequestParam(required = false) String roleKey, @RequestParam(defaultValue = "50") int limit) {
        return Map.of("items", service.permissionHistory(TenantContextHolder.require(), roleKey, limit));
    }

    @GetMapping("/assignments")
    public Assignments assignments(@RequestParam String subjectId) {
        return new Assignments(subjectId, service.activeAssignments(TenantContextHolder.require(), subjectId).stream().toList());
    }

    @PostMapping("/assignments/grant")
    public Assignments grant(@RequestBody AssignmentChange in) {
        Set<String> r = service.grantRole(TenantContextHolder.require(), in.subjectId(), in.roleKey(), in.reason());
        return new Assignments(in.subjectId().trim(), r.stream().toList());
    }

    @PostMapping("/assignments/revoke")
    public Assignments revoke(@RequestBody AssignmentChange in) {
        Set<String> r = service.revokeRole(TenantContextHolder.require(), in.subjectId(), in.roleKey(), in.reason());
        return new Assignments(in.subjectId().trim(), r.stream().toList());
    }

    @GetMapping("/assignment-history")
    public Map<String, List<AssignmentEvent>> assignmentHistory(@RequestParam(required = false) String subjectId, @RequestParam(required = false) String roleKey,
            @RequestParam(defaultValue = "50") int limit) {
        return Map.of("items", service.assignmentHistory(TenantContextHolder.require(), subjectId, roleKey, limit));
    }
}
