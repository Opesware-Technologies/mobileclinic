package com.opeshealth.control_plane.application;

import com.opeshealth.control_plane.application.ControlPlaneException.Kind;
import com.opeshealth.control_plane.application.ControlPlaneRepository.ChangeRow;
import com.opeshealth.control_plane.application.ControlPlaneRepository.ContractTermsRow;
import com.opeshealth.control_plane.application.ControlPlaneRepository.DuplicateException;
import com.opeshealth.control_plane.application.ControlPlaneRepository.TrialCampaignRow;
import com.opeshealth.control_plane.application.ControlPlaneRepository.UnknownReferenceException;
import com.opeshealth.control_plane.domain.ControlPlane;
import com.opeshealth.control_plane.domain.ControlPlane.ControlPlaneValidationException;
import com.opeshealth.control_plane.domain.PlatformPricing;
import com.opeshealth.control_plane.domain.PlatformPricing.Price;
import com.opeshealth.control_plane.domain.Pricing;
import com.opeshealth.governance.application.AuditTrail;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Maker-checker for every commercial setting of the platform (D1100-D1119): catalogue prices, per-tenant overrides, plan fees, trial campaigns and contract terms (billing cycle, grace
 * period, what follows it). A change is PROPOSED (a draft in {@code platform.cp_change}); a DIFFERENT platform_admin approves it, and only then is it applied, in the same transaction, through
 * the {@code cp_apply_*} functions, which themselves refuse to write unless such a draft by another person exists. Nothing is seeded and no value is invented: until a proposal is approved
 * the item stays UNCONFIGURED / UNPRICED. Role is checked before anything else (a refused role sees 403 before any body or id is looked at); every decision is audited (CONFIG_UPDATED).
 */
public class PlatformApprovalService {
    public static final String CATALOGUE = "catalogue_item", OVERRIDE = "tenant_override", PLAN_FEE = "plan_fee", TRIAL = "trial_campaign", CONTRACT = "contract_terms";
    public static final Set<String> BILLING_CYCLES = Set.of("monthly", "quarterly", "annual");
    public static final Set<String> POST_GRACE_ACTIONS = Set.of("notify_only", "restrict_new_registrations", "suspend_non_emergency");
    private static final Pattern CODE = Pattern.compile("^[a-z0-9][a-z0-9_.:-]{0,59}$");

    public record ChangeView(long id, String kind, String subjectKey, Map<String, Object> proposed, String status, String proposedBy, Instant proposedAt, String decidedBy, Instant decidedAt, String decisionNote, String appliedRef) {}
    public record TrialInput(String code, String tenantId, String effectiveFrom, Boolean active, String label, String startsOn, String endsOn, Integer durationDays, Long creditXaf, String eligibility, String conversionTerms, String note) {}
    public record ContractInput(String effectiveFrom, Boolean active, String billingCycle, Integer gracePeriodDays, String postGraceAction, String note) {}

    private final TenantScopedTransactions tx;
    private final ControlPlaneRepository cp;
    private final PlatformPricingRepository prices;
    private final AuditTrail audit;

    public PlatformApprovalService(TenantScopedTransactions tx, ControlPlaneRepository cp, PlatformPricingRepository prices, AuditTrail audit) {
        this.tx = tx; this.cp = cp; this.prices = prices; this.audit = audit;
    }

    // ---- plumbing ---------------------------------------------------------------------------------------------------------------
    public static void requirePlatformAdmin(TenantContext ctx) {
        if (!ctx.hasRole(ControlPlane.PLATFORM_ADMIN_ROLE)) throw new ControlPlaneException(Kind.FORBIDDEN, "role not permitted");
    }

    private <T> T run(TenantContext ctx, Supplier<T> work) {
        requirePlatformAdmin(ctx);
        return tx.execute(ctx, () -> {
            cp.bindActor(ctx.actorId());
            return work.get();
        });
    }

    private static TenantContext auditContext(TenantContext ctx) {
        Set<String> roles = new HashSet<>(ctx.roles());
        roles.add("saas_admin");
        return new TenantContext(ctx.tenantId(), ctx.allowedFacilityIds(), ctx.actorId(), roles, ctx.mfaVerified());
    }

    private static <T> T valid(Supplier<T> s) {
        try { return s.get(); } catch (ControlPlaneValidationException e) { throw new ControlPlaneException(Kind.INVALID, e.getMessage()); }
    }

    private static LocalDate date(String v, String field) {
        try { return LocalDate.parse(v == null ? "" : v.trim()); } catch (RuntimeException e) { throw new ControlPlaneException(Kind.INVALID, field + " must be yyyy-MM-dd"); }
    }

    private static LocalDate optDate(String v, String field) { return v == null || v.isBlank() ? null : date(v, field); }

    private static String text(String v, int max, String field) {
        if (v == null || v.isBlank()) return null;
        String t = v.trim();
        if (t.length() > max) throw new ControlPlaneException(Kind.INVALID, field + " is at most " + max + " characters");
        return t;
    }

    private static ChangeView view(ChangeRow c) {
        return new ChangeView(c.id(), c.kind(), c.subjectKey(), c.payload(), c.status(), c.maker(), c.madeAt(), c.checker(), c.decidedAt(), c.decisionNote(), c.appliedRef());
    }

    // ---- payload shapes (shared with the services that propose catalogue prices, overrides and plan fees) ---------------------------------
    public static Map<String, Object> payloadOf(Price p) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (p.tenantId() != null) m.put("tenantId", p.tenantId());
        m.put("kind", p.kind()); m.put("code", p.code()); m.put("unit", p.unit()); m.put("amount", p.amount()); m.put("currency", p.currency()); m.put("effectiveFrom", p.effectiveFrom().toString()); m.put("active", p.active()); m.put("note", p.note());
        return m;
    }

    private static Price priceOf(Map<String, Object> m) {
        return PlatformPricing.price((String) m.get("tenantId"), (String) m.get("kind"), (String) m.get("code"), (String) m.get("unit"), ((Number) m.get("amount")).longValue(), (String) m.get("currency"),
                LocalDate.parse((String) m.get("effectiveFrom")), (Boolean) m.get("active"), (String) m.get("note"));
    }

    public static String subjectOf(Price p) { return (p.tenantId() == null ? "" : p.tenantId() + "/") + p.kind() + "/" + p.code() + "@" + p.effectiveFrom(); }

    /** Records a DRAFT unless an identical draft already waits; must run inside the actor-bound transaction. Returns the change and whether it is new. */
    public static ChangeRow propose(ControlPlaneRepository cp, String kind, String subject, Map<String, Object> payload) {
        for (ChangeRow c : cp.changes(null, "draft", 200, false)) if (c.kind().equals(kind) && c.subjectKey().equals(subject) && c.payload().equals(normalise(payload))) return c;
        long id = cp.proposeChange(kind, subject, payload);
        return cp.changes(id, null, 1, false).get(0);
    }

    /** What the database returns for a payload (numbers as Integer/Long, nulls kept): compare like with like. */
    private static Map<String, Object> normalise(Map<String, Object> m) {
        Map<String, Object> out = new LinkedHashMap<>();
        m.forEach((k, v) -> out.put(k, v instanceof Long l && l <= Integer.MAX_VALUE && l >= Integer.MIN_VALUE ? (Object) l.intValue() : v));
        return out;
    }

    // ---- proposals of the two new commercial structures --------------------------------------------------------------------------------
    /** Proposes one version of a trial campaign (open to any clinic, or for one clinic). Free-trial eligibility, dates, duration, credit and conversion terms are all optional: nothing is defaulted. */
    public ChangeView proposeTrialCampaign(TenantContext ctx, TrialInput in) {
        requirePlatformAdmin(ctx);
        if (in == null) throw new ControlPlaneException(Kind.INVALID, "request body is required");
        String code = in.code() == null ? null : in.code().trim();
        if (code == null || !CODE.matcher(code).matches()) throw new ControlPlaneException(Kind.INVALID, "code is required: lower case letters, digits and . _ : -, at most 60 characters");
        LocalDate from = date(in.effectiveFrom(), "effectiveFrom");
        LocalDate starts = optDate(in.startsOn(), "startsOn"), ends = optDate(in.endsOn(), "endsOn");
        if (starts != null && ends != null && ends.isBefore(starts)) throw new ControlPlaneException(Kind.INVALID, "endsOn cannot be before startsOn");
        if (in.durationDays() != null && (in.durationDays() < 1 || in.durationDays() > 3660)) throw new ControlPlaneException(Kind.INVALID, "durationDays must be between 1 and 3660");
        if (in.creditXaf() != null && in.creditXaf() < 0) throw new ControlPlaneException(Kind.INVALID, "creditXaf cannot be negative");
        String tenant = in.tenantId() == null || in.tenantId().isBlank() ? null : valid(() -> ControlPlane.tenantId(in.tenantId()));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", code); m.put("tenantId", tenant); m.put("effectiveFrom", from.toString()); m.put("active", in.active() == null || in.active()); m.put("label", text(in.label(), 120, "label"));
        m.put("startsOn", starts == null ? null : starts.toString()); m.put("endsOn", ends == null ? null : ends.toString()); m.put("durationDays", in.durationDays()); m.put("creditXaf", in.creditXaf());
        m.put("eligibility", text(in.eligibility(), 500, "eligibility")); m.put("conversionTerms", text(in.conversionTerms(), 1000, "conversionTerms")); m.put("note", text(in.note(), 300, "note"));
        return run(ctx, () -> {
            if (tenant != null && cp.tenants(tenant, null, 1).isEmpty()) throw new ControlPlaneException(Kind.NOT_FOUND, "tenant not found");
            ChangeRow c = propose(cp, TRIAL, code + "@" + from, m);
            audit.recordPlatform(auditContext(ctx), "CONFIG_UPDATED", null, null, "Proposed trial campaign " + code + " effective " + from + " (draft, needs a second platform admin)");
            return view(c);
        });
    }

    /** Proposes one version of a clinic's contract terms: billing cycle, grace period in days, and what follows the grace period. Any may be omitted (it stays UNCONFIGURED). */
    public ChangeView proposeContractTerms(TenantContext ctx, String tenantId, ContractInput in) {
        requirePlatformAdmin(ctx);
        String t = valid(() -> ControlPlane.tenantId(tenantId));
        if (in == null) throw new ControlPlaneException(Kind.INVALID, "request body is required");
        LocalDate from = date(in.effectiveFrom(), "effectiveFrom");
        String cycle = in.billingCycle() == null || in.billingCycle().isBlank() ? null : in.billingCycle().trim().toLowerCase();
        if (cycle != null && !BILLING_CYCLES.contains(cycle)) throw new ControlPlaneException(Kind.INVALID, "billingCycle must be monthly, quarterly or annual");
        if (in.gracePeriodDays() != null && (in.gracePeriodDays() < 0 || in.gracePeriodDays() > 365)) throw new ControlPlaneException(Kind.INVALID, "gracePeriodDays must be between 0 and 365");
        String action = in.postGraceAction() == null || in.postGraceAction().isBlank() ? null : in.postGraceAction().trim().toLowerCase();
        if (action != null && !POST_GRACE_ACTIONS.contains(action)) throw new ControlPlaneException(Kind.INVALID, "postGraceAction must be one of " + String.join(", ", new java.util.TreeSet<>(POST_GRACE_ACTIONS)));
        boolean active = in.active() == null || in.active();
        if (active && cycle == null && in.gracePeriodDays() == null && action == null) throw new ControlPlaneException(Kind.INVALID, "give at least one term (billing cycle, grace period or post-grace action), or active=false to withdraw the terms");
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("tenantId", t); m.put("effectiveFrom", from.toString()); m.put("active", active); m.put("billingCycle", cycle); m.put("gracePeriodDays", in.gracePeriodDays()); m.put("postGraceAction", action); m.put("note", text(in.note(), 300, "note"));
        return run(ctx, () -> {
            if (cp.tenants(t, null, 1).isEmpty()) throw new ControlPlaneException(Kind.NOT_FOUND, "tenant not found");
            ChangeRow c = propose(cp, CONTRACT, t + "@" + from, m);
            audit.recordPlatform(auditContext(ctx), "CONFIG_UPDATED", null, null, "Proposed contract terms for tenant " + t + " effective " + from + " (draft, needs a second platform admin)");
            return view(c);
        });
    }

    // ---- decisions --------------------------------------------------------------------------------------------------------------------
    public ChangeView approve(TenantContext ctx, long id, String note) {
        return run(ctx, () -> {
            ChangeRow c = cp.changes(id, null, 1, true).stream().findFirst().orElseThrow(() -> new ControlPlaneException(Kind.NOT_FOUND, "change not found"));
            if (!"draft".equals(c.status())) throw new ControlPlaneException(Kind.CONFLICT, "the change was already decided");
            if (c.maker().equals(ctx.actorId())) throw new ControlPlaneException(Kind.SEPARATION_OF_DUTIES, "the person who proposed a change cannot approve it");
            String applied;
            try {
                applied = apply(c);
            } catch (DuplicateException e) {
                throw new ControlPlaneException(Kind.CONFLICT, e.getMessage() + "; versions are insert-only: propose a later effective date");
            } catch (UnknownReferenceException e) {
                throw new ControlPlaneException(Kind.NOT_FOUND, "tenant not found");
            }
            if (!cp.decideChange(c.id(), "approved", blank(note), applied)) throw new ControlPlaneException(Kind.CONFLICT, "the change was already decided");
            audit.recordPlatform(auditContext(ctx), "CONFIG_UPDATED", null, null, "Approved " + c.kind() + " change " + c.subjectKey() + " proposed by another platform admin");
            return view(cp.changes(c.id(), null, 1, false).get(0));
        });
    }

    public ChangeView reject(TenantContext ctx, long id, String reason) {
        requirePlatformAdmin(ctx);
        if (reason == null || reason.isBlank()) throw new ControlPlaneException(Kind.INVALID, "a reason is required to reject a change");
        return run(ctx, () -> {
            ChangeRow c = cp.changes(id, null, 1, true).stream().findFirst().orElseThrow(() -> new ControlPlaneException(Kind.NOT_FOUND, "change not found"));
            if (!"draft".equals(c.status())) throw new ControlPlaneException(Kind.CONFLICT, "the change was already decided");
            if (c.maker().equals(ctx.actorId())) throw new ControlPlaneException(Kind.SEPARATION_OF_DUTIES, "the person who proposed a change cannot reject it; ask another platform admin");
            if (!cp.decideChange(c.id(), "rejected", reason.trim(), null)) throw new ControlPlaneException(Kind.CONFLICT, "the change was already decided");
            audit.recordPlatform(auditContext(ctx), "CONFIG_UPDATED", null, null, "Rejected " + c.kind() + " change " + c.subjectKey());
            return view(cp.changes(c.id(), null, 1, false).get(0));
        });
    }

    /** Applies one approved change to its live table; returns what it created (a row id, or the plan id). */
    private String apply(ChangeRow c) {
        Map<String, Object> p = c.payload();
        switch (c.kind()) {
            case CATALOGUE -> { return String.valueOf(prices.addCatalogue(valid(() -> priceOf(p)), c.id())); }
            case OVERRIDE -> {
                Price price = valid(() -> priceOf(p));
                if (cp.tenants(price.tenantId(), null, 1).isEmpty()) throw new UnknownReferenceException("unknown tenant");
                return String.valueOf(prices.addOverride(price, c.id()));
            }
            case PLAN_FEE -> {
                String plan = (String) p.get("planId");
                long fee = ((Number) p.get("monthlyFeeXaf")).longValue();
                try { Pricing.inBand(fee, cp.pricing().settings()); }
                catch (Pricing.PriceBandException e) { throw new ControlPlaneException(Kind.PRICE_BAND, e.getMessage()); }
                if (!cp.applyPlanFee(c.id(), plan, fee)) throw new ControlPlaneException(Kind.NOT_FOUND, "plan not found");
                return plan;
            }
            case TRIAL -> {
                return String.valueOf(cp.applyTrialCampaign(c.id(), new TrialCampaignRow(0, (String) p.get("code"), (String) p.get("tenantId"), LocalDate.parse((String) p.get("effectiveFrom")), Boolean.TRUE.equals(p.get("active")), (String) p.get("label"),
                        p.get("startsOn") == null ? null : LocalDate.parse((String) p.get("startsOn")), p.get("endsOn") == null ? null : LocalDate.parse((String) p.get("endsOn")), (Integer) p.get("durationDays"),
                        p.get("creditXaf") == null ? null : ((Number) p.get("creditXaf")).longValue(), (String) p.get("eligibility"), (String) p.get("conversionTerms"), (String) p.get("note"), c.id(), null, null)));
            }
            case CONTRACT -> {
                return String.valueOf(cp.applyContractTerms(c.id(), new ContractTermsRow(0, (String) p.get("tenantId"), LocalDate.parse((String) p.get("effectiveFrom")), Boolean.TRUE.equals(p.get("active")), (String) p.get("billingCycle"),
                        (Integer) p.get("gracePeriodDays"), (String) p.get("postGraceAction"), (String) p.get("note"), c.id(), null, null)));
            }
            default -> throw new ControlPlaneException(Kind.INVALID, "unknown change kind");
        }
    }

    // ---- reads --------------------------------------------------------------------------------------------------------------------------
    public List<ChangeView> changes(TenantContext ctx, String status, int limit) {
        return run(ctx, () -> cp.changes(null, status, Math.max(1, Math.min(limit, 200)), false).stream().map(PlatformApprovalService::view).toList());
    }

    public ChangeView change(TenantContext ctx, long id) {
        return run(ctx, () -> cp.changes(id, null, 1, false).stream().findFirst().map(PlatformApprovalService::view).orElseThrow(() -> new ControlPlaneException(Kind.NOT_FOUND, "change not found")));
    }

    public List<TrialCampaignRow> trialCampaigns(TenantContext ctx) { return run(ctx, cp::trialCampaigns); }

    public List<ContractTermsRow> contractTerms(TenantContext ctx, String tenantId) {
        String t = valid(() -> ControlPlane.tenantId(tenantId));
        return run(ctx, () -> cp.contractTerms(t));
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
