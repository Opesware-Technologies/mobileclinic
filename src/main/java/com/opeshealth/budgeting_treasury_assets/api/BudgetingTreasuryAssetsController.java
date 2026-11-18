package com.opeshealth.budgeting_treasury_assets.api;

import com.opeshealth.budgeting_treasury_assets.application.BudgetingTreasuryAssetsService;
import com.opeshealth.budgeting_treasury_assets.domain.BudgetingTreasuryAssets;
import com.opeshealth.budgeting_treasury_assets.domain.BudgetingTreasuryAssets.*;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Module 56 Budgeting, treasury and fixed assets (D5560). Gated by property opes.api.v1.enabled and the per-tenant flag api.budgeting_treasury_assets (default OFF => 404). The role is checked in the service BEFORE any body
 * or path value is interpreted: a refused role gets 403, never 400.
 */
@RestController
@RequestMapping("/api/v1/standards-pack/budgeting-treasury-assets")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class BudgetingTreasuryAssetsController {
    public static final String FLAG = "api.budgeting_treasury_assets";

    public record AssessmentBody(String facilityId, String patientId, String instrument, Map<String, Object> inputs) {}
    public record ReviewBody(String note) {}

    public record RuleView(String code, String title, String standard, String edition, String citation, List<String> inputs) {}
    public record StandardsView(String banner, List<RuleView> items) {}
    public record AssessmentView(String id, String facilityId, String patientId, String instrument, Map<String, Object> inputs, java.math.BigDecimal score, String band, List<String> flags,
                                 Map<String, Object> details, String ruleEdition, String status, String recordedBy, String recordedAt, String reviewedBy, String reviewedAt, String reviewNote,
                                 String updatedAt, long version) {}
    public record AssessmentPage(List<AssessmentView> items, String nextCursor) {}

    private final BudgetingTreasuryAssetsService service;
    private final TenantFeatureFlags flags;

    public BudgetingTreasuryAssetsController(BudgetingTreasuryAssetsService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    private static String s(Object o) { return o == null ? null : o.toString(); }

    static AssessmentView view(Assessment a) {
        return new AssessmentView(a.id(), a.facilityId(), a.patientId(), a.instrument(), a.inputs(), a.score(), a.band(), a.flags(), a.details(), a.ruleEdition(), a.status().db(), a.recordedBy(), s(a.recordedAt()),
                a.reviewedBy(), s(a.reviewedAt()), a.reviewNote(), s(a.updatedAt()), a.version());
    }

    @GetMapping("/standards")
    public StandardsView standards() {
        return new StandardsView(BudgetingTreasuryAssets.VERIFICATION_BANNER, service.standards(gate()).stream().map(r -> new RuleView(r.code(), r.title(), r.standard(), r.edition(), r.citation(), r.inputs())).toList());
    }

    @PostMapping("/assessments")
    @ResponseStatus(HttpStatus.CREATED)
    public AssessmentView record(@RequestBody(required = false) AssessmentBody in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate();
        service.authorizeWrite(ctx);
        return view(service.record(ctx, in == null ? null : new BudgetingTreasuryAssetsService.AssessmentInput(in.facilityId(), in.patientId(), in.instrument(), in.inputs()), key));
    }

    @GetMapping("/assessments")
    public AssessmentPage list(@RequestParam(required = false) String instrument, @RequestParam(required = false) String status, @RequestParam(required = false) String patientId,
                               @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        TenantContext ctx = gate();
        service.authorizeRead(ctx);
        Status st;
        try { st = status == null ? null : Status.fromDb(status); } catch (IllegalArgumentException e) { throw new Failure(Kind.INVALID, "invalid status"); }
        var p = service.list(ctx, instrument, st, patientId, cursor, limit);
        return new AssessmentPage(p.items().stream().map(BudgetingTreasuryAssetsController::view).toList(), p.nextCursor());
    }

    @GetMapping("/assessments/{id}")
    public AssessmentView get(@PathVariable String id) { return view(service.get(gate(), id)); }

    @PostMapping("/assessments/{id}/review")
    public AssessmentView review(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) Long ifMatch, @RequestBody(required = false) ReviewBody in) {
        TenantContext ctx = gate();
        service.authorizeReview(ctx);
        return view(service.review(ctx, id, ifMatch, in == null ? null : in.note()));
    }
}
