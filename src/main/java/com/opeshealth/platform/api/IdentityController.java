package com.opeshealth.platform.api;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.identity.LoginRoleService;
import com.opeshealth.platform.application.identity.LoginRoleService.Me;
import com.opeshealth.platform.application.identity.LoginRoleService.View;
import java.util.Set;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Identity bridge, membership part: who am I, and the login roles of a membership (the rest of the membership is managed by
 * UserMembershipsController, D232). Product 'platform': no API-key access. Kernel, so no feature flag. The tenant always comes from the
 * verified context, never from the request.
 */
@RestController
public class IdentityController {
    public record LoginRolesChange(Set<String> roles, Long version, String reason) {}

    private final LoginRoleService service;

    public IdentityController(LoginRoleService service) { this.service = service; }

    @GetMapping("/api/v1/platform/identity/me")
    public Me me() { return service.me(TenantContextHolder.require()); }

    @GetMapping("/api/v1/platform/user-memberships/{subjectId}/login-roles")
    public View loginRoles(@PathVariable String subjectId) { return service.get(TenantContextHolder.require(), subjectId); }

    @PutMapping("/api/v1/platform/user-memberships/{subjectId}/login-roles")
    public View setLoginRoles(@PathVariable String subjectId, @RequestBody LoginRolesChange in) {
        return service.set(TenantContextHolder.require(), subjectId, in.roles(), in.version(), in.reason());
    }
}
