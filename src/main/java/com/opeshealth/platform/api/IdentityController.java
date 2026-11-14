package com.opeshealth.platform.api;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.identity.IdentityAdminService;
import com.opeshealth.platform.application.identity.IdentityAdminService.Me;
import com.opeshealth.platform.application.identity.IdentityAdminService.NewUser;
import com.opeshealth.platform.application.identity.IdentityAdminService.Page;
import com.opeshealth.platform.application.identity.IdentityAdminService.UserView;
import com.opeshealth.platform.application.identity.IdentityAdminService.HistoryPage;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Identity bridge: who am I, and admin-only management of the server-side membership (external subject -> tenant, facility scope, roles).
 * Product 'platform': no API-key access. Kernel, so no feature flag. The tenant always comes from the verified context, never from the request.
 */
@RestController
@RequestMapping("/api/v1/platform/identity")
public class IdentityController {
    public record CreateUser(String subject, String label, Set<String> roles, Set<String> facilityIds, String reason) {}
    public record StatusChange(String status, Long version, String reason) {}
    public record AccessChange(Set<String> roles, Set<String> facilityIds, Long version, String reason) {}

    private final IdentityAdminService service;

    public IdentityController(IdentityAdminService service) { this.service = service; }

    @GetMapping("/me")
    public Me me() { return service.me(TenantContextHolder.require()); }

    @GetMapping("/users")
    public Page list(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return service.list(TenantContextHolder.require(), status, cursor, limit);
    }

    @PostMapping("/users")
    @ResponseStatus(HttpStatus.CREATED)
    public UserView create(@RequestBody CreateUser in) {
        return service.create(TenantContextHolder.require(), in == null ? null : new NewUser(in.subject(), in.label(), in.roles(), in.facilityIds(), in.reason()));
    }

    @GetMapping("/users/{userId}")
    public UserView get(@PathVariable String userId) { return service.get(TenantContextHolder.require(), userId); }

    @PutMapping("/users/{userId}/status")
    public UserView setStatus(@PathVariable String userId, @RequestBody StatusChange in) {
        return service.setStatus(TenantContextHolder.require(), userId, in.status(), in.version(), in.reason());
    }

    @PutMapping("/users/{userId}/access")
    public UserView setAccess(@PathVariable String userId, @RequestBody AccessChange in) {
        return service.setAccess(TenantContextHolder.require(), userId, in.roles(), in.facilityIds(), in.version(), in.reason());
    }

    @GetMapping("/users/{userId}/history")
    public HistoryPage history(@PathVariable String userId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return service.history(TenantContextHolder.require(), userId, cursor, limit);
    }
}
