package com.opeshealth.control_plane.api;

import com.opeshealth.control_plane.application.ControlPlaneException;
import com.opeshealth.control_plane.application.ControlPlaneException.Kind;
import com.opeshealth.control_plane.application.ControlPlaneRepository.ContractTermsRow;
import com.opeshealth.control_plane.application.ControlPlaneRepository.TrialCampaignRow;
import com.opeshealth.control_plane.application.PlatformApprovalService;
import com.opeshealth.control_plane.application.PlatformApprovalService.*;
import com.opeshealth.control_plane.domain.ControlPlane;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Maker-checker for the platform's commercial settings (D1100-D1119): the change inbox, approve/reject, and the two structures that had no home (trial campaigns, contract terms). Same gate as
 * the price catalogue: flag {@code api.platform_admin} on the CALLER's tenant (default OFF => 404), then the platform_admin role (403) BEFORE any body is read. No API key can reach it.
 */
@RestController
@RequestMapping("/api/v1/platform/control-plane")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PlatformApprovalController {
    public record DecisionRequest(String note) {}

    private final PlatformApprovalService service;
    private final TenantFeatureFlags flags;

    public PlatformApprovalController(PlatformApprovalService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, ControlPlane.FLAG)) throw new ControlPlaneException(Kind.NOT_FOUND, "control plane is not enabled for this tenant");
        PlatformApprovalService.requirePlatformAdmin(ctx);
        return ctx;
    }

    private static long id(String v) {
        try { return Long.parseLong(v); } catch (NumberFormatException e) { throw new ControlPlaneException(Kind.NOT_FOUND, "change not found"); }
    }

    @GetMapping("/changes")
    public List<ChangeView> changes(@RequestParam(required = false) String status, @RequestParam(defaultValue = "50") int limit) {
        var ctx = gate();
        if (status != null && !java.util.Set.of("draft", "approved", "rejected").contains(status)) throw new ControlPlaneException(Kind.INVALID, "invalid status");
        return service.changes(ctx, status, limit);
    }

    @GetMapping("/changes/{id}")
    public ChangeView change(@PathVariable String id) { var ctx = gate(); return service.change(ctx, id(id)); }

    @PostMapping("/changes/{id}/approve")
    public ChangeView approve(@PathVariable String id, @RequestBody(required = false) DecisionRequest r) { var ctx = gate(); return service.approve(ctx, id(id), r == null ? null : r.note()); }

    @PostMapping("/changes/{id}/reject")
    public ChangeView reject(@PathVariable String id, @RequestBody(required = false) DecisionRequest r) { var ctx = gate(); return service.reject(ctx, id(id), r == null ? null : r.note()); }

    @GetMapping("/trial-campaigns")
    public List<TrialCampaignRow> trialCampaigns() { return service.trialCampaigns(gate()); }

    @PostMapping("/trial-campaigns")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ChangeView proposeTrialCampaign(@RequestBody(required = false) TrialInput r) { var ctx = gate(); return service.proposeTrialCampaign(ctx, r); }

    @GetMapping("/tenants/{id}/contract-terms")
    public List<ContractTermsRow> contractTerms(@PathVariable String id) { return service.contractTerms(gate(), id); }

    @PostMapping("/tenants/{id}/contract-terms")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ChangeView proposeContractTerms(@PathVariable String id, @RequestBody(required = false) ContractInput r) { var ctx = gate(); return service.proposeContractTerms(ctx, id, r); }
}
