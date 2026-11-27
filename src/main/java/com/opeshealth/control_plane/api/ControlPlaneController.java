package com.opeshealth.control_plane.api;

import com.opeshealth.control_plane.application.ControlPlaneException;
import com.opeshealth.control_plane.application.ControlPlaneException.Kind;
import com.opeshealth.control_plane.application.ControlPlaneRepository.PlanDetail;
import com.opeshealth.control_plane.application.ControlPlaneService;
import com.opeshealth.control_plane.application.ControlPlaneService.*;
import com.opeshealth.control_plane.domain.ControlPlane;
import com.opeshealth.control_plane.domain.ControlPlane.Metrics;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Platform control plane (module 85). Product "platform": no API key can reach it (ApiProducts has no entry for /api/v1/platform/**).
 * Per-tenant flag {@code api.platform_admin} on the CALLER's tenant (default OFF => 404), then the platform_admin role (403), then the service rules.
 */
@RestController
@RequestMapping("/api/v1/platform/control-plane")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ControlPlaneController {
    public record ProvisionRequest(String tenantId, String displayName, Boolean demo, String facilityId, String facilityName, String facilityLevel, String legalEntity,
                                   String minsanteCode, String category, String region, String district, String address, String directorName, String directorEmail,
                                   String directorPhone, String adminEmail, String adminName, Integer bedCapacity, List<String> activeModules, String planId,
                                   String status, Long monthlyFeeXaf, String billingCycle, String facilityType, List<String> services) {}

    public record SubscriptionRequest(String planId, String status, Long monthlyFeeXaf, String billingCycle, String reason) {}

    public record PlanPriceRequest(Long monthlyFeeXaf) {}

    public record ImpersonationRequest(String reason, Integer ttlMinutes) {}

    public record PlanView(String id, String name, Long monthlyFeeXaf, Integer maxBeds, Integer maxActiveStaffUsers, Integer maxFacilities, List<String> apiModules) {}

    public record EntitlementRequest(Integer maxBeds, Integer maxActiveStaffUsers, Integer maxFacilities, List<String> apiModules) {}

    public record PricingRequest(Long minMonthlyFeeXaf, Long maxMonthlyFeeXaf, Integer quarterlyDiscountPct, Integer annualDiscountPct, Integer trialMonths) {}

    public record GrantView(String sessionId, String tenantId, Instant startedAt, Instant expiresAt, Set<String> grantedRoles) {}

    private final ControlPlaneService service;
    private final TenantFeatureFlags flags;

    public ControlPlaneController(ControlPlaneService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, ControlPlane.FLAG)) throw new ControlPlaneException(Kind.NOT_FOUND, "control plane is not enabled for this tenant");
        return ctx;
    }

    private static <T> T body(T b) {
        if (b == null) throw new ControlPlaneException(Kind.INVALID, "request body is required");
        return b;
    }

    @GetMapping("/tenants")
    public TenantPage list(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) { return service.listTenants(gate(), cursor, limit); }

    @GetMapping("/tenants/{id}")
    public TenantView get(@PathVariable String id) { return service.getTenant(gate(), id); }

    @PostMapping("/tenants")
    @ResponseStatus(HttpStatus.CREATED)
    public TenantView provision(@RequestBody ProvisionRequest r) {
        var ctx = gate();
        body(r);
        return service.provision(ctx, new ProvisionInput(r.tenantId(), r.displayName(), Boolean.TRUE.equals(r.demo()), r.facilityId(), r.facilityName(), r.facilityLevel(), r.legalEntity(),
                r.minsanteCode(), r.category(), r.region(), r.district(), r.address(), r.directorName(), r.directorEmail(), r.directorPhone(), r.adminEmail(), r.adminName(),
                r.bedCapacity(), r.activeModules(), r.planId(), r.status(), r.monthlyFeeXaf(), r.billingCycle(), r.facilityType(), r.services()));
    }

    public record FirstAdminRequest(String subjectId, String displayName, List<String> facilityIds, String reason) {}

    /** D330: the first administrator membership of a tenant (refused when it already has an active admin). Role is checked before the body. */
    @PostMapping("/tenants/{id}/first-admin")
    @ResponseStatus(HttpStatus.CREATED)
    public FirstAdminView createFirstAdmin(@PathVariable String id, @RequestBody(required = false) FirstAdminRequest r) {
        var ctx = gate();
        return service.createFirstAdmin(ctx, id, r == null ? null : new FirstAdminInput(r.subjectId(), r.displayName(), r.facilityIds(), r.reason()));
    }

    @PutMapping("/tenants/{id}/subscription")
    public TenantView changeSubscription(@PathVariable String id, @RequestBody SubscriptionRequest r) {
        var ctx = gate();
        service.requirePlatformAdminRole(ctx);   // AUTHZ-2: the role is checked before the body is looked at
        body(r);
        return service.changeSubscription(ctx, id, new SubscriptionChange(r.planId(), r.status(), r.monthlyFeeXaf(), r.billingCycle(), r.reason()));
    }

    @GetMapping("/plans")
    public List<PlanView> plans() { return service.planDetails(gate()).stream().map(ControlPlaneController::view).toList(); }

    /** PROPOSES a plan fee (maker-checker, D1100): a DIFFERENT platform_admin approves it at /changes/{id}/approve; the plan keeps its current fee (or stays UNCONFIGURED) until then. */
    @PutMapping("/plans/{id}/price")
    @ResponseStatus(org.springframework.http.HttpStatus.ACCEPTED)
    public com.opeshealth.control_plane.application.PlatformApprovalService.ChangeView setPrice(@PathVariable String id, @RequestBody PlanPriceRequest r) {
        var ctx = gate();
        body(r);
        return service.setPlanFee(ctx, id, r.monthlyFeeXaf());
    }

    @PutMapping("/plans/{id}/entitlements")
    public PlanView setEntitlements(@PathVariable String id, @RequestBody EntitlementRequest r) {
        var ctx = gate();
        body(r);
        return view(service.setPlanEntitlements(ctx, id, new EntitlementInput(r.maxBeds(), r.maxActiveStaffUsers(), r.maxFacilities(), r.apiModules())));
    }

    /** A statutory parameter set; {@code params} is the JSON document (for cm_payroll see docs/PRICING.md). */
    public record StatutorySetRequest(String code, String effectiveFrom, tools.jackson.databind.JsonNode params, String status, String sourceNote) {}

    public record BillingTermsRequest(String contractReference, Integer graceDays, String afterGraceAction, String reason) {}

    public record BillingOverdueRequest(Instant overdueSince, String reason) {}

    @GetMapping("/tenants/{id}/billing-terms")
    public ControlPlaneService.BillingTermsView billingTerms(@PathVariable String id) { return service.billingTerms(gate(), id); }

    /** Per-contract grace period and what follows it; null graceDays and afterGraceAction = UNCONFIGURED (nothing restricted). If-Match = current version (0 = never set). */
    @PutMapping("/tenants/{id}/billing-terms")
    public ControlPlaneService.BillingTermsView setBillingTerms(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody BillingTermsRequest r) {
        var ctx = gate();
        service.requirePlatformAdminRole(ctx);
        body(r);
        return service.setBillingTerms(ctx, id, r.contractReference(), r.graceDays(), r.afterGraceAction(), ifMatch, r.reason());
    }

    /** The date from which the tenant's platform invoice is overdue; null overdueSince clears it. */
    @PutMapping("/tenants/{id}/billing-overdue")
    public ControlPlaneService.BillingTermsView setBillingOverdue(@PathVariable String id, @RequestBody BillingOverdueRequest r) {
        var ctx = gate();
        service.requirePlatformAdminRole(ctx);
        body(r);
        return service.setBillingOverdue(ctx, id, r.overdueSince(), r.reason());
    }

    @GetMapping("/statutory-parameters")
    public List<com.opeshealth.control_plane.application.ControlPlaneRepository.StatutorySet> statutory(@RequestParam(required = false) String code) { return service.statutorySets(gate(), code); }

    /** Adds a new versioned set (insert-only, audited). */
    @PostMapping("/statutory-parameters")
    @ResponseStatus(HttpStatus.CREATED)
    public com.opeshealth.control_plane.application.ControlPlaneRepository.StatutorySet addStatutory(@RequestBody StatutorySetRequest r) {
        var ctx = gate();
        body(r);
        return service.addStatutorySet(ctx, new ControlPlaneService.StatutoryInput(r.code(), r.effectiveFrom(), r.params() == null || r.params().isNull() ? null : r.params().toString(), r.status(), r.sourceNote()));
    }

    @GetMapping("/pricing-settings")
    public PricingView pricing() { return service.pricingSettings(gate()); }

    @PutMapping("/pricing-settings")
    public PricingView setPricing(@RequestBody PricingRequest r) {
        var ctx = gate();
        body(r);
        return service.setPricingSettings(ctx, new PricingInput(r.minMonthlyFeeXaf(), r.maxMonthlyFeeXaf(), r.quarterlyDiscountPct(), r.annualDiscountPct(), r.trialMonths()));
    }

    @GetMapping("/tenants/{id}/invoice-preview")
    public InvoicePreview invoicePreview(@PathVariable String id, @RequestParam(required = false) String cycle) { return service.invoicePreview(gate(), id, cycle); }


    /** D350: usage counts per month per module of ONE tenant from existing metering (API calls, domain events). Max 24 months. */
    @GetMapping("/tenants/{id}/usage")
    public UsageView usage(@PathVariable String id, @RequestParam(required = false) String from, @RequestParam(required = false) String to) {
        return service.usage(gate(), id, from, to);
    }

    /** D351: operational health of ONE tenant (sync, outbox, last audit-chain verification). Ids, counts and times only. */
    @GetMapping("/tenants/{id}/health")
    public HealthView health(@PathVariable String id) { return service.health(gate(), id); }

    /** Counts-only cross-tenant observatory (TypeScript getOmniscientMasterRecords). Flag api.platform_admin, platform_admin role, audited CLINICAL_ACCESS; never rows or PHI. */
    @GetMapping("/master-records")
    public ControlPlane.MasterRecords masterRecords(@RequestParam(required = false) String tenantId, @RequestParam(required = false) String facilityId) {
        return service.masterRecords(gate(), tenantId, facilityId);
    }

    @GetMapping("/metrics")
    public Metrics metrics() { return service.metrics(gate()); }

    @PostMapping("/tenants/{id}/impersonations")
    @ResponseStatus(HttpStatus.CREATED)
    public GrantView impersonate(@PathVariable String id, @RequestBody ImpersonationRequest r) {
        var ctx = gate();
        body(r);
        Grant g = service.startImpersonation(ctx, id, r.reason(), r.ttlMinutes());
        return new GrantView(g.sessionId(), g.tenantId(), g.startedAt(), g.expiresAt(), g.grantedRoles());
    }

    @PostMapping("/impersonations/{sessionId}/end")
    public void endImpersonation(@PathVariable String sessionId) { service.endImpersonation(gate(), sessionId); }

    private static PlanView view(PlanDetail p) { return new PlanView(p.planId(), p.displayName(), p.monthlyFeeXaf(), p.maxBeds(), p.maxActiveStaffUsers(), p.maxFacilities(), p.apiModules()); }
}
