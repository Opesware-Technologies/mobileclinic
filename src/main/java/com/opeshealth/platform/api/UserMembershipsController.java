package com.opeshealth.platform.api;

import com.opeshealth.platform.application.ClaimsPublisher;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.UserMembershipException;
import com.opeshealth.platform.application.UserMembershipRepository.Event;
import com.opeshealth.platform.application.UserMembershipRepository.Membership;
import com.opeshealth.platform.application.UserMembershipService;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Admin-only user membership (identity bridge, D232). Default deny. Product 'platform': no API-key access. Kernel, so no feature flag. */
@RestController
@RequestMapping("/api/v1/platform/user-memberships")
public class UserMembershipsController {
    /** {@code email} optional: the new staff member's address for the welcome e-mail (not stored; no password is ever sent). */
    public record CreateRequest(String subjectId, String displayName, List<String> facilityIds, String reason, String email) {
        public CreateRequest(String subjectId, String displayName, List<String> facilityIds, String reason) { this(subjectId, displayName, facilityIds, reason, null); }
    }
    public record StatusChange(Long version, String reason) {}
    public record FacilitiesChange(Long version, List<String> facilityIds, String reason) {}
    public record Reason(String reason) {}

    private final UserMembershipService service;

    public UserMembershipsController(UserMembershipService service) { this.service = service; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Membership create(@RequestBody CreateRequest in) {
        return service.create(TenantContextHolder.require(), in.subjectId(), in.displayName(), in.facilityIds(), in.reason(), in.email());
    }

    @GetMapping
    public Map<String, List<Membership>> list(@RequestParam(defaultValue = "50") int limit) { return Map.of("items", service.list(TenantContextHolder.require(), limit)); }

    @GetMapping("/{subjectId}")
    public Membership get(@PathVariable String subjectId) { return service.get(TenantContextHolder.require(), subjectId); }

    @PostMapping("/{subjectId}/suspension")
    public Membership suspend(@PathVariable String subjectId, @RequestBody StatusChange in) {
        return service.suspend(TenantContextHolder.require(), subjectId, version(in.version()), in.reason());
    }

    @PostMapping("/{subjectId}/reactivation")
    public Membership reactivate(@PathVariable String subjectId, @RequestBody StatusChange in) {
        return service.reactivate(TenantContextHolder.require(), subjectId, version(in.version()), in.reason());
    }

    @PutMapping("/{subjectId}/facilities")
    public Membership facilities(@PathVariable String subjectId, @RequestBody FacilitiesChange in) {
        return service.setFacilities(TenantContextHolder.require(), subjectId, version(in.version()), in.facilityIds(), in.reason());
    }

    @GetMapping("/{subjectId}/history")
    public Map<String, List<Event>> history(@PathVariable String subjectId, @RequestParam(defaultValue = "50") int limit) {
        return Map.of("items", service.history(TenantContextHolder.require(), subjectId, limit));
    }

    @GetMapping("/{subjectId}/claims")
    public ClaimsPublisher.ClaimSet claims(@PathVariable String subjectId) { return service.claimsFor(TenantContextHolder.require(), subjectId); }

    @PostMapping("/{subjectId}/claims-publication")
    public ClaimsPublisher.Result publish(@PathVariable String subjectId, @RequestBody(required = false) Reason in) {
        return service.publishClaims(TenantContextHolder.require(), subjectId, in == null ? null : in.reason());
    }

    private static long version(Long v) {
        if (v == null) throw new UserMembershipException(UserMembershipException.Kind.INVALID, "version is required");
        return v;
    }
}
