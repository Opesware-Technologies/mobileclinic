package com.opeshealth.control_plane.application;

import com.opeshealth.control_plane.application.ControlPlaneException.Kind;
import com.opeshealth.control_plane.application.ControlPlaneRepository.*;
import com.opeshealth.control_plane.domain.ControlPlane;
import com.opeshealth.control_plane.domain.ControlPlane.*;
import com.opeshealth.control_plane.domain.Pricing;
import com.opeshealth.governance.application.AuditTrail;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Platform control plane: tenant registry, subscriptions and plans, facility provisioning, time-boxed impersonation. Every operation needs the
 * {@code platform_admin} role (placeholder, owner decision), runs in one transaction with the database actor guard set, and writes the platform audit chain
 * (hash-chained, governance AuditTrail) in the SAME transaction: no audit row, no change. The actor is always the verified caller.
 */
public class ControlPlaneService {
    private static final int MAX_PAGE = 200;

    public record TenantView(String tenantId, String displayName, boolean demo, Instant createdAt, String planId, String status, Long monthlyFeeXaf, String billingCycle,
                             String legalEntity, String minsanteCode, String category, String region, String district, String address, Integer bedCapacity,
                             List<String> activeModules, List<String> facilityIds,
                             /** Public facility IDs (<TYPE>-<CC>-<CODE>, immutable), aligned with facilityIds; publicCode = the first facility's. */
                             List<String> facilityPublicCodes, String publicCode) {}

    public record TenantPage(List<TenantView> items, String nextCursor) {}

    public record ProvisionInput(String tenantId, String displayName, boolean demo, String facilityId, String facilityName, String facilityLevel, String legalEntity,
                                 String minsanteCode, String category, String region, String district, String address, String directorName, String directorEmail,
                                 String directorPhone, String adminEmail, String adminName, Integer bedCapacity, List<String> activeModules, String planId, String status,
                                 Long monthlyFeeXaf, String billingCycle, String facilityType, List<String> services) {
        /** Without a facility type / services: the type comes from the category, the services from the type's defaults. */
        public ProvisionInput(String tenantId, String displayName, boolean demo, String facilityId, String facilityName, String facilityLevel, String legalEntity,
                              String minsanteCode, String category, String region, String district, String address, String directorName, String directorEmail,
                              String directorPhone, String adminEmail, String adminName, Integer bedCapacity, List<String> activeModules, String planId, String status,
                              Long monthlyFeeXaf, String billingCycle) {
            this(tenantId, displayName, demo, facilityId, facilityName, facilityLevel, legalEntity, minsanteCode, category, region, district, address, directorName, directorEmail,
                    directorPhone, adminEmail, adminName, bedCapacity, activeModules, planId, status, monthlyFeeXaf, billingCycle, null, null);
        }
    }

    public record SubscriptionChange(String planId, String status, Long monthlyFeeXaf, String billingCycle, String reason) {}

    public record PricingInput(Long minMonthlyFeeXaf, Long maxMonthlyFeeXaf, Integer quarterlyDiscountPct, Integer annualDiscountPct, Integer trialMonths) {}

    public record EntitlementInput(Integer maxBeds, Integer maxActiveStaffUsers, Integer maxFacilities, List<String> apiModules) {}

    public record PricingView(Pricing.Settings settings, Instant updatedAt, String updatedBy, java.util.List<String> unconfigured) {
        public PricingView(Pricing.Settings settings, Instant updatedAt, String updatedBy) { this(settings, updatedAt, updatedBy, settings.missing()); }
    }

    /** {@code charges} = everything beyond the plan fee priced from the platform price catalogue (D850), with unpriced items flagged; null only when no catalogue is wired. */
    public record InvoicePreview(String tenantId, String planId, String status, Pricing.Invoice invoice, Pricing.TrialHealth trial, String note, com.opeshealth.control_plane.domain.PlatformPricing.Charges charges, java.util.List<String> unconfigured) {}

    public record Grant(String sessionId, String tenantId, Instant startedAt, Instant expiresAt, Set<String> grantedRoles) {}

    private final TenantScopedTransactions tx;
    private final ControlPlaneRepository repo;
    private final AuditTrail audit;
    private final Clock clock;
    private final ImpersonationPolicy policy;

    private final PlatformChargeEngine engine;

    public ControlPlaneService(TenantScopedTransactions tx, ControlPlaneRepository repo, AuditTrail audit, Clock clock, ImpersonationPolicy policy) {
        this(tx, repo, audit, clock, policy, null);
    }

    public ControlPlaneService(TenantScopedTransactions tx, ControlPlaneRepository repo, AuditTrail audit, Clock clock, ImpersonationPolicy policy, PlatformChargeEngine engine) {
        this.tx = tx; this.repo = repo; this.audit = audit; this.clock = clock; this.policy = policy; this.engine = engine;
    }

    /** Welcome e-mail to the first facility administrator after provisioning (docs/EMAILS.md); NONE unless wired. Sent after the commit, never fails it. */
    private volatile com.opeshealth.platform.application.mail.WelcomeMailer welcomeMailer = com.opeshealth.platform.application.mail.WelcomeMailer.NONE;

    public ControlPlaneService withWelcomeMailer(com.opeshealth.platform.application.mail.WelcomeMailer mailer) {
        this.welcomeMailer = mailer == null ? com.opeshealth.platform.application.mail.WelcomeMailer.NONE : mailer;
        return this;
    }

    /** Minimum published cell size of the master-record counts (small-cell suppression); null = not configured, and the read is refused. */
    private volatile Integer masterRecordMinCellSize;

    /** Set from {@code opes.control-plane.master-records.min-cell-size}; no default on purpose (owner/legal value). */
    public ControlPlaneService withMasterRecordMinCellSize(Integer minCellSize) {
        if (minCellSize != null && minCellSize < 1) throw new IllegalArgumentException("opes.control-plane.master-records.min-cell-size must be at least 1");
        this.masterRecordMinCellSize = minCellSize;
        return this;
    }

    // ---- plumbing -------------------------------------------------------------------------------------------------------------
    private static void requirePlatformAdmin(TenantContext ctx) {
        if (!ctx.hasRole(ControlPlane.PLATFORM_ADMIN_ROLE)) throw new ControlPlaneException(Kind.FORBIDDEN, "role not permitted");
    }

    private <T> T run(TenantContext ctx, Supplier<T> work) {
        requirePlatformAdmin(ctx);
        return tx.execute(ctx, () -> {
            repo.bindActor(ctx.actorId());
            return work.get();
        });
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    /** The platform audit chain's writer role is saas_admin (governance); a verified platform_admin writes it through this internal, never-returned context. */
    private static TenantContext auditContext(TenantContext ctx) {
        Set<String> roles = new HashSet<>(ctx.roles());
        roles.add("saas_admin");
        return new TenantContext(ctx.tenantId(), ctx.allowedFacilityIds(), ctx.actorId(), roles, ctx.mfaVerified());
    }

    private <T> T valid(Supplier<T> s) {
        try {
            return s.get();
        } catch (ControlPlaneValidationException e) {
            throw new ControlPlaneException(Kind.INVALID, e.getMessage());
        }
    }

    private static TenantView view(TenantRow r) {
        return new TenantView(r.tenantId(), r.displayName(), r.demo(), r.createdAt(), r.planId(), r.status(), r.monthlyFeeXaf(), r.billingCycle(), r.legalEntity(), r.minsanteCode(),
                r.category(), r.region(), r.district(), r.address(), r.bedCapacity(), r.activeModules(), r.facilityIds(),
                r.facilityPublicCodes(), r.facilityPublicCodes().isEmpty() ? null : r.facilityPublicCodes().get(0));
    }

    // ---- registry -------------------------------------------------------------------------------------------------------------
    public TenantPage listTenants(TenantContext ctx, String cursor, int limit) {
        int n = Math.max(1, Math.min(limit, MAX_PAGE));
        return run(ctx, () -> {
            List<TenantRow> rows = repo.tenants(null, cursor == null || cursor.isBlank() ? null : cursor, n + 1);
            boolean more = rows.size() > n;
            List<TenantView> items = rows.stream().limit(n).map(ControlPlaneService::view).toList();
            return new TenantPage(items, more ? items.get(items.size() - 1).tenantId() : null);
        });
    }

    public TenantView getTenant(TenantContext ctx, String tenantId) {
        return run(ctx, () -> repo.tenants(tenantId, null, 1).stream().findFirst().map(ControlPlaneService::view)
                .orElseThrow(() -> new ControlPlaneException(Kind.NOT_FOUND, "tenant not found")));
    }

    public List<Plan> plans(TenantContext ctx) { return run(ctx, repo::plans); }

    // ---- operations: usage and health (Pass 6N, D350/D351) --------------------------------------------------------------------
    public static final int MAX_USAGE_MONTHS = 24;

    public record UsageItem(String month, String source, String module, long count) {}

    public record UsageView(String tenantId, String from, String to, List<UsageItem> items) {}

    public record ChainCheck(String chain, String outcome, Boolean intact, Long entriesChecked, Long firstBrokenSeq, Instant verifiedAt) {}

    public record HealthView(String tenantId, Instant lastSyncPushAt, long outboxUnpublished, Instant outboxOldestUnpublishedAt, Long outboxOldestUnpublishedAgeSeconds,
                             List<ChainCheck> auditChains, String planId, String status, Pricing.TrialHealth trial) {}

    private static java.time.YearMonth month(String v, String field) {
        if (v == null || !v.matches("\\d{4}-\\d{2}")) throw new ControlPlaneException(Kind.INVALID, field + " must be YYYY-MM");
        try {
            return java.time.YearMonth.parse(v);
        } catch (java.time.format.DateTimeParseException e) {
            throw new ControlPlaneException(Kind.INVALID, field + " must be YYYY-MM");
        }
    }

    private void requireTenant(String tenantId) {
        if (repo.tenants(tenantId, null, 1).isEmpty()) throw new ControlPlaneException(Kind.NOT_FOUND, "tenant not found");
    }

    /** Counts per month (UTC, inclusive bounds) per source and module for ONE tenant; at most 24 months. Default: the current month only. */
    public UsageView usage(TenantContext ctx, String tenantId, String from, String to) {
        requirePlatformAdmin(ctx);
        String t = valid(() -> ControlPlane.tenantId(tenantId));
        java.time.YearMonth now = java.time.YearMonth.now(clock);
        java.time.YearMonth f = from == null || from.isBlank() ? (to == null || to.isBlank() ? now : month(to, "to")) : month(from, "from");
        java.time.YearMonth l = to == null || to.isBlank() ? (from == null || from.isBlank() ? now : f) : month(to, "to");
        if (l.isBefore(f)) throw new ControlPlaneException(Kind.INVALID, "to must not be before from");
        if (f.plusMonths(MAX_USAGE_MONTHS).compareTo(l) <= 0) throw new ControlPlaneException(Kind.INVALID, "at most " + MAX_USAGE_MONTHS + " months");
        Instant start = f.atDay(1).atStartOfDay(java.time.ZoneOffset.UTC).toInstant();
        Instant end = l.plusMonths(1).atDay(1).atStartOfDay(java.time.ZoneOffset.UTC).toInstant();
        return run(ctx, () -> {
            requireTenant(t);
            List<UsageItem> items = repo.usage(t, start, end).stream().map(u -> new UsageItem(u.month(), u.source(), u.module(), u.count())).toList();
            return new UsageView(t, f.toString(), l.toString(), items);
        });
    }

    /** Operational health of ONE tenant: ids, counts and times only (no payload, no PHI). */
    public HealthView health(TenantContext ctx, String tenantId) {
        requirePlatformAdmin(ctx);
        String t = valid(() -> ControlPlane.tenantId(tenantId));
        return run(ctx, () -> {
            TenantRow row = repo.tenants(t, null, 1).stream().findFirst().orElseThrow(() -> new ControlPlaneException(Kind.NOT_FOUND, "tenant not found"));
            var h = repo.health(t);
            Long age = h.outboxOldestUnpublishedAt() == null ? null : Math.max(0, java.time.Duration.between(h.outboxOldestUnpublishedAt(), Instant.now(clock)).getSeconds());
            List<ChainCheck> chains = h.chains().stream().map(c -> new ChainCheck(c.chain(), c.outcome(), c.intact(), c.entriesChecked(), c.firstBrokenSeq(), c.verifiedAt())).toList();
            return new HealthView(t, h.lastSyncPushAt(), h.outboxUnpublished(), h.outboxOldestUnpublishedAt(), age, chains, row.planId(), row.status(), trialOf(t));
        });
    }

    /**
     * TypeScript getOmniscientMasterRecords as AGGREGATE COUNTS (owner/legal default: no cross-tenant row read). platform_admin only (role before anything else),
     * read through the dedicated SECURITY DEFINER function (V57000), never through the app role. The read and its CLINICAL_ACCESS platform-audit entry commit
     * together: no audit row, no result. Scope: all tenants, one tenant, or one facility of a tenant (facilityId needs tenantId).
     */
    public MasterRecords masterRecords(TenantContext ctx, String tenantId, String facilityId) {
        if (!ctx.hasRole(ControlPlane.PLATFORM_ADMIN_ROLE)) {
            // a refused attempt is itself an access event: written to the platform chain (status FAILURE) in its own transaction, then 403. The query
            // parameters are NOT echoed (unvalidated input); the actor and roles come from the verified context.
            audit.recordPlatformRefused(auditContext(ctx), "CLINICAL_ACCESS", null, null,
                    "Cross-tenant record counts read REFUSED (403): caller lacks " + ControlPlane.PLATFORM_ADMIN_ROLE);
            throw new ControlPlaneException(Kind.FORBIDDEN, "role not permitted");
        }
        Integer minCell = masterRecordMinCellSize;
        if (minCell == null) throw new ControlPlaneException(Kind.NOT_CONFIGURED, "master-record counts are disabled until opes.control-plane.master-records.min-cell-size is configured");
        String t = valid(() -> tenantId == null || tenantId.isBlank() ? null : ControlPlane.tenantId(tenantId));
        String f = valid(() -> facilityId == null || facilityId.isBlank() ? null : ControlPlane.facilityId(facilityId));
        if (f != null && t == null) throw new ControlPlaneException(Kind.INVALID, "facilityId requires tenantId");
        return run(ctx, () -> {
            if (t != null) requireTenant(t);
            MasterRecords out = MasterRecords.suppressed(t, f, repo.masterRecordCounts(t, f), minCell);
            audit.recordPlatform(auditContext(ctx), "CLINICAL_ACCESS", f, t, "Cross-tenant record counts read (scope " + out.scope() + (t == null ? "" : ", tenant " + t)
                    + (f == null ? "" : ", facility " + f) + "); counts only, demo tenants excluded, cells below " + minCell + " suppressed (" + out.suppressedCells() + ")");
            return out;
        });
    }

    public Metrics metrics(TenantContext ctx) { return run(ctx, repo::metrics); }

    /** PROPOSES a plan price (whole XAF) as a draft (maker-checker, D1100): a different platform_admin approves it, which applies it in the same transaction. Audited as CONFIG_UPDATED. */
    public PlatformApprovalService.ChangeView setPlanFee(TenantContext ctx, String planId, Long feeXaf) {
        String plan = valid(() -> ControlPlane.planId(planId));
        long fee = valid(() -> ControlPlane.fee(feeXaf, "monthlyFeeXaf"));
        return run(ctx, () -> {
            bandChecked(fee);
            if (repo.plans().stream().noneMatch(p -> p.planId().equals(plan))) throw new ControlPlaneException(Kind.NOT_FOUND, "plan not found");
            java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("planId", plan); m.put("monthlyFeeXaf", fee);
            var c = PlatformApprovalService.propose(repo, PlatformApprovalService.PLAN_FEE, plan, m);
            audit.recordPlatform(auditContext(ctx), "CONFIG_UPDATED", null, null, "Proposed plan " + plan + " monthly fee " + fee + " XAF (draft, needs a second platform admin)");
            return new PlatformApprovalService.ChangeView(c.id(), c.kind(), c.subjectKey(), c.payload(), c.status(), c.maker(), c.madeAt(), c.checker(), c.decidedAt(), c.decisionNote(), c.appliedRef());
        });
    }

    // ---- pricing settings, plan entitlements, invoice preview, trial health (D360-D369) ----------------------------------------
    /** The owner-configurable band; rejects (422) a fee outside it. Must run inside the actor-bound transaction. */
    private long bandChecked(long fee) {
        try {
            return Pricing.inBand(fee, repo.pricing().settings());
        } catch (Pricing.PriceBandException e) {
            throw new ControlPlaneException(Kind.PRICE_BAND, e.getMessage());
        }
    }

    public PricingView pricingSettings(TenantContext ctx) {
        return run(ctx, () -> { var r = repo.pricing(); return new PricingView(r.settings(), r.updatedAt(), r.updatedBy()); });
    }

    /** Owner changes the band, cycle discounts or trial length; null fields keep the current value. Audited as CONFIG_UPDATED. Existing fees are not re-validated. */
    public PricingView setPricingSettings(TenantContext ctx, PricingInput in) {
        if (in == null) throw new ControlPlaneException(Kind.INVALID, "request body is required");
        return run(ctx, () -> {
            Pricing.Settings cur = repo.pricing().settings();
            Pricing.Settings next = valid(() -> new Pricing.Settings(in.minMonthlyFeeXaf() == null ? cur.minMonthlyFeeXaf() : in.minMonthlyFeeXaf(),
                    in.maxMonthlyFeeXaf() == null ? cur.maxMonthlyFeeXaf() : in.maxMonthlyFeeXaf(),
                    in.quarterlyDiscountPct() == null ? cur.quarterlyDiscountPct() : in.quarterlyDiscountPct(),
                    in.annualDiscountPct() == null ? cur.annualDiscountPct() : in.annualDiscountPct(),
                    in.trialMonths() == null ? cur.trialMonths() : in.trialMonths()));
            repo.setPricing(next);
            audit.recordPlatform(auditContext(ctx), "CONFIG_UPDATED", null, null, "Pricing settings: band " + cur.minMonthlyFeeXaf() + ".." + cur.maxMonthlyFeeXaf() + " -> "
                    + next.minMonthlyFeeXaf() + ".." + next.maxMonthlyFeeXaf() + " XAF; quarterly discount " + next.quarterlyDiscountPct() + "%, annual discount "
                    + next.annualDiscountPct() + "%, trial " + next.trialMonths() + " months");
            var r = repo.pricing();
            return new PricingView(r.settings(), r.updatedAt(), r.updatedBy());
        });
    }

    // ---- statutory parameter sets (D800) -------------------------------------------------------------------------------------------
    public record StatutoryInput(String code, String effectiveFrom, String paramsJson, String status, String sourceNote) {}

    public List<ControlPlaneRepository.StatutorySet> statutorySets(TenantContext ctx, String code) {
        return run(ctx, () -> repo.statutorySets(code == null || code.isBlank() ? null : code.trim()));
    }

    /**
     * Adds a NEW versioned set (insert-only: a correction is a later effective date). The role is checked first; then the document is validated (a payroll set must parse completely).
     * Audited as CONFIG_UPDATED in the same transaction. Law, not a price: the platform admin records what the law says and marks it confirmed only after an expert confirmed it.
     */
    public ControlPlaneRepository.StatutorySet addStatutorySet(TenantContext ctx, StatutoryInput in) {
        return run(ctx, () -> {
            if (in == null) throw new ControlPlaneException(Kind.INVALID, "request body is required");
            String code = in.code() == null ? "" : in.code().trim();
            if (!code.matches("^[a-z][a-z0-9_]{1,39}$")) throw new ControlPlaneException(Kind.INVALID, "code must be lower-case letters, digits and underscores");
            java.time.LocalDate from;
            try { from = java.time.LocalDate.parse(in.effectiveFrom()); } catch (RuntimeException e) { throw new ControlPlaneException(Kind.INVALID, "effectiveFrom must be yyyy-MM-dd"); }
            String status = in.status() == null ? "unconfirmed" : in.status();
            if (!status.equals("unconfirmed") && !status.equals("confirmed")) throw new ControlPlaneException(Kind.INVALID, "status must be unconfirmed or confirmed");
            if (in.sourceNote() == null || in.sourceNote().isBlank() || in.sourceNote().length() > 500) throw new ControlPlaneException(Kind.INVALID, "sourceNote (the legal source, 1-500 characters) is required");
            if (in.paramsJson() == null || in.paramsJson().isBlank()) throw new ControlPlaneException(Kind.INVALID, "params is required");
            if (code.equals("cm_payroll")) {
                try { com.opeshealth.workforce.application.PayrollParameterJson.parse(0, in.paramsJson()); }
                catch (IllegalArgumentException e) { throw new ControlPlaneException(Kind.INVALID, "invalid cm_payroll parameters: " + e.getMessage()); }
            } else if (!in.paramsJson().trim().startsWith("{")) throw new ControlPlaneException(Kind.INVALID, "params must be a JSON object");
            long id;
            try { id = repo.addStatutorySet(code, from, in.paramsJson(), status, in.sourceNote().trim()); }
            catch (ControlPlaneRepository.DuplicateException e) { throw new ControlPlaneException(Kind.CONFLICT, e.getMessage()); }
            audit.recordPlatform(auditContext(ctx), "CONFIG_UPDATED", null, null, "Statutory parameter set " + code + " effective " + from + " added (" + status + ", set " + id + ")");
            return repo.statutorySets(code).stream().filter(x -> x.id() == id).findFirst().orElseThrow();
        });
    }

    // ---- platform billing terms per contract (W4/W5, D1120-D1129) ---------------------------------------------------------------------
    public record BillingTermsView(String tenantId, String contractReference, Integer graceDays, String afterGraceAction, Instant overdueSince, long version, Instant updatedAt, String updatedBy,
                                   String state, Instant graceEndsAt, boolean unconfigured) {}

    /** Role first (called by the controller before it reads the body). */
    public void requirePlatformAdminRole(TenantContext ctx) { requirePlatformAdmin(ctx); }

    private BillingTermsView termsView(String tenant, java.util.Optional<ControlPlaneRepository.BillingTerms> t) {
        var standing = com.opeshealth.platform.domain.BillingStanding.evaluate(t.map(ControlPlaneRepository.BillingTerms::graceDays).orElse(null), t.map(ControlPlaneRepository.BillingTerms::afterGraceAction).orElse(null),
                t.map(ControlPlaneRepository.BillingTerms::overdueSince).orElse(null), now());
        return new BillingTermsView(tenant, t.map(ControlPlaneRepository.BillingTerms::contractReference).orElse(null), t.map(ControlPlaneRepository.BillingTerms::graceDays).orElse(null),
                t.map(ControlPlaneRepository.BillingTerms::afterGraceAction).orElse(null), t.map(ControlPlaneRepository.BillingTerms::overdueSince).orElse(null), t.map(ControlPlaneRepository.BillingTerms::version).orElse(0L),
                t.map(ControlPlaneRepository.BillingTerms::updatedAt).orElse(null), t.map(ControlPlaneRepository.BillingTerms::updatedBy).orElse(null), standing.state().name(), standing.graceEndsAt(),
                standing.state() == com.opeshealth.platform.domain.BillingStanding.State.UNCONFIGURED);
    }

    public BillingTermsView billingTerms(TenantContext ctx, String tenantId) {
        return run(ctx, () -> termsView(tenantId, repo.billingTerms(tenantId)));
    }

    /** Sets the grace period (days) and what happens after it for ONE signed contract. A null grace or action leaves the term UNCONFIGURED. A written reason is required; audited. */
    public BillingTermsView setBillingTerms(TenantContext ctx, String tenantId, String contractReference, Integer graceDays, String afterGraceAction, long expectedVersion, String reason) {
        requirePlatformAdmin(ctx);
        if (reason == null || reason.isBlank() || reason.length() > 500) throw new ControlPlaneException(Kind.INVALID, "reason (1-500 characters) is required");
        if (graceDays != null && (graceDays < 0 || graceDays > 3650)) throw new ControlPlaneException(Kind.INVALID, "graceDays must be a whole number of days from 0");
        if (afterGraceAction != null && !afterGraceAction.equals("notify_only") && !afterGraceAction.equals("read_only")) throw new ControlPlaneException(Kind.INVALID, "afterGraceAction must be notify_only or read_only");
        if ((graceDays == null) != (afterGraceAction == null)) throw new ControlPlaneException(Kind.INVALID, "set both graceDays and afterGraceAction, or neither (UNCONFIGURED)");
        String contract = contractReference == null || contractReference.isBlank() ? null : contractReference.trim();
        if (contract != null && contract.length() > 120) throw new ControlPlaneException(Kind.INVALID, "contractReference is at most 120 characters");
        return run(ctx, () -> {
            long v = repo.setBillingTerms(tenantId, contract, graceDays, afterGraceAction, expectedVersion, reason.trim(), now());
            if (v == -1) throw new ControlPlaneException(Kind.NOT_FOUND, "tenant not found");
            if (v == -2) throw new ControlPlaneException(Kind.CONFLICT, "the billing terms were changed by someone else (version mismatch)");
            audit.recordPlatform(auditContext(ctx), "CONFIG_UPDATED", null, null, "Billing terms of tenant " + tenantId + " set: contract " + (contract == null ? "-" : contract) + ", grace "
                    + (graceDays == null ? "UNCONFIGURED" : graceDays + " days") + ", after grace " + (afterGraceAction == null ? "UNCONFIGURED" : afterGraceAction) + "; reason: " + reason.trim());
            return termsView(tenantId, repo.billingTerms(tenantId));
        });
    }

    /** Marks the date from which the tenant's platform invoice is overdue (null clears it). Audited. */
    public BillingTermsView setBillingOverdue(TenantContext ctx, String tenantId, Instant overdueSince, String reason) {
        requirePlatformAdmin(ctx);
        if (reason == null || reason.isBlank() || reason.length() > 500) throw new ControlPlaneException(Kind.INVALID, "reason (1-500 characters) is required");
        return run(ctx, () -> {
            long v = repo.setBillingOverdue(tenantId, overdueSince, reason.trim(), now());
            if (v == -1) throw new ControlPlaneException(Kind.NOT_FOUND, "tenant not found");
            audit.recordPlatform(auditContext(ctx), "CONFIG_UPDATED", null, null, "Billing of tenant " + tenantId + (overdueSince == null ? " marked not overdue" : " marked overdue since " + overdueSince) + "; reason: " + reason.trim());
            return termsView(tenantId, repo.billingTerms(tenantId));
        });
    }

    public List<PlanDetail> planDetails(TenantContext ctx) { return run(ctx, repo::planDetails); }

    /** Replaces one plan's entitlements (null limit = unlimited; empty modules = none). Takes effect on the next create (limits) and the next provisioning (modules). */
    public PlanDetail setPlanEntitlements(TenantContext ctx, String planId, EntitlementInput in) {
        String plan = valid(() -> ControlPlane.planId(planId));
        if (in == null) throw new ControlPlaneException(Kind.INVALID, "request body is required");
        Pricing.Entitlements e = valid(() -> Pricing.entitlements(in.maxBeds(), in.maxActiveStaffUsers(), in.maxFacilities(), in.apiModules()));
        return run(ctx, () -> {
            if (!repo.setEntitlements(plan, e)) throw new ControlPlaneException(Kind.NOT_FOUND, "plan not found");
            audit.recordPlatform(auditContext(ctx), "CONFIG_UPDATED", null, null, "Plan " + plan + " entitlements set: max beds " + (e.maxBeds() == null ? "unlimited" : e.maxBeds())
                    + ", max active staff users " + (e.maxActiveStaffUsers() == null ? "unlimited" : e.maxActiveStaffUsers()) + ", max facilities "
                    + (e.maxFacilities() == null ? "unlimited" : e.maxFacilities()) + ", modules " + (e.apiModules().isEmpty() ? "none" : String.join(",", e.apiModules())));
            return repo.planDetails().stream().filter(p -> p.planId().equals(plan)).findFirst().orElseThrow();
        });
    }

    /** Preview of ONE billing period for a tenant's current fee (or a what-if {@code cycle}). Read only: nothing is invoiced or stored. */
    public InvoicePreview invoicePreview(TenantContext ctx, String tenantId, String cycle) {
        requirePlatformAdmin(ctx); // role first: a refused role must see 403, never a validation 400 (AUTHZ-2)
        String t = valid(() -> ControlPlane.tenantId(tenantId));
        BillingCycle override = valid(() -> cycle == null || cycle.isBlank() ? null : parseCycle(cycle));
        return run(ctx, () -> {
            TenantRow row = repo.tenants(t, null, 1).stream().findFirst().orElseThrow(() -> new ControlPlaneException(Kind.NOT_FOUND, "tenant not found"));
            if (row.status() == null || row.monthlyFeeXaf() == null) throw new ControlPlaneException(Kind.NOT_FOUND, "tenant has no subscription");
            BillingCycle c = override != null ? override : BillingCycle.fromDb(row.billingCycle());
            Pricing.Settings settings = repo.pricing().settings();
            PlatformChargeEngine.Snapshot snap = engine == null ? null : engine.snapshot(t);
            LocalDate today = engine == null ? null : engine.today();
            long fee = engine == null ? row.monthlyFeeXaf() : engine.planFee(snap, row, today);
            Pricing.Invoice inv = valid(() -> Pricing.preview(fee, c, settings));
            Pricing.TrialHealth trial = trialOf(t);
            var charges = engine == null ? null : engine.charges(snap, row, inv, settings, today);
            String note = trial.state() == Pricing.TrialState.ACTIVE ? "tenant is on a trial; whether a trial period is invoiced is an owner decision, amounts shown are the list amounts"
                    : charges == null ? "no tax is applied (owner decision)" : charges.taxConfigured() ? "platform tax applied from the price catalogue" : "no platform tax is configured in the price catalogue";
            if (charges != null && !charges.complete()) note += "; INCOMPLETE: " + charges.unpriced().size() + " item(s) have no usable price and are left out (see charges.unpriced)";
            java.util.List<String> missing = new java.util.ArrayList<>(settings.missing());
            if (c == BillingCycle.QUARTERLY && settings.quarterlyDiscountPct() == null || c == BillingCycle.ANNUAL && settings.annualDiscountPct() == null) note += "; UNCONFIGURED: the discount for this billing cycle is not set, none is applied";
            return new InvoicePreview(t, row.planId(), row.status(), inv, trial, note, charges, java.util.List.copyOf(missing));
        });
    }

    private Pricing.TrialHealth trialOf(String tenant) {
        return repo.trial(tenant).map(r -> Pricing.trialHealth(r.status(), r.startedAt(), r.endsAt(), Instant.now(clock))).orElse(Pricing.trialHealth(null, null, null, Instant.now(clock)));
    }

    // ---- first tenant admin (D330) --------------------------------------------------------------------------------------------
    public record FirstAdminInput(String subjectId, String displayName, List<String> facilityIds, String reason) {}

    public record FirstAdminView(String tenantId, String subjectId, List<String> loginRoles, List<String> facilityIds, String status) {}

    /**
     * Creates the FIRST administrator membership of a tenant: one active membership with login role {@code admin}, written for that tenant by the SECURITY DEFINER
     * function of V1073, plus a platform audit entry, in one transaction. Refuses (409) when the tenant already has an active admin. Role first (403), then body (400).
     * No password or credential is accepted: the identity itself is created in the identity provider; this only links its subject id to the tenant.
     */
    public FirstAdminView createFirstAdmin(TenantContext ctx, String tenantId, FirstAdminInput in) {
        requirePlatformAdmin(ctx);
        String t = valid(() -> ControlPlane.tenantId(tenantId));
        if (in == null) throw new ControlPlaneException(Kind.INVALID, "request body is required");
        String subject = in.subjectId() == null ? "" : in.subjectId().trim();
        if (subject.isEmpty() || subject.length() > 120) throw new ControlPlaneException(Kind.INVALID, "subjectId is required (at most 120 characters)");
        String name = in.displayName() == null || in.displayName().isBlank() ? null : in.displayName().trim();
        if (name != null && name.length() > 160) throw new ControlPlaneException(Kind.INVALID, "displayName too long");
        String reason = in.reason() == null || in.reason().isBlank() ? null : in.reason().trim();
        if (reason == null || reason.length() > 500) throw new ControlPlaneException(Kind.INVALID, "reason is required (at most 500 characters)");
        List<String> facilities = new ArrayList<>();
        if (in.facilityIds() == null || in.facilityIds().isEmpty()) facilities.add("*");
        else for (String f : in.facilityIds()) {
            String x = f == null ? "" : f.trim();
            if (x.isEmpty() || x.length() > 64) throw new ControlPlaneException(Kind.INVALID, "invalid facility id");
            if (!facilities.contains(x)) facilities.add(x);
        }
        if (t.equals(ctx.tenantId())) throw new ControlPlaneException(Kind.INVALID, "tenantId is the platform administrator's own tenant");
        return run(ctx, () -> {
            String outcome = repo.createFirstAdmin(t, subject, name, facilities, reason, now());
            switch (outcome) {
                case "created" -> { }
                case "tenant_not_found" -> throw new ControlPlaneException(Kind.NOT_FOUND, "tenant not found");
                case "has_admin" -> throw new ControlPlaneException(Kind.CONFLICT, "the tenant already has an active administrator");
                case "subject_taken" -> throw new ControlPlaneException(Kind.CONFLICT, "this identity is already provisioned");
                case "unknown_facility" -> throw new ControlPlaneException(Kind.INVALID, "unknown facility id");
                default -> throw new IllegalStateException("unexpected outcome");
            }
            audit.recordPlatform(auditContext(ctx), "CONFIG_UPDATED", null, null, "Tenant " + t + " first administrator membership created for subject " + subject
                    + " (login role admin, facilities " + String.join(",", facilities) + "); reason: " + reason);
            return new FirstAdminView(t, subject, List.of("admin"), List.copyOf(facilities), "active");
        });
    }

    // ---- provisioning ---------------------------------------------------------------------------------------------------------
    /**
     * Creates the tenant, its first facility, its registry profile and its subscription in one transaction. No password is accepted or stored: the facility
     * administrator identity is created in the identity provider (TypeScript shipped a default password 'AdminPass2026!'). Tenant feature flags start OFF.
     */
    public TenantView provision(TenantContext ctx, ProvisionInput in) {
        requirePlatformAdmin(ctx);
        valid(() -> toProvision(ctx, in, 0L));   // shape validation before any database work
        TenantView created = run(ctx, () -> {
            String planId = valid(() -> ControlPlane.planId(in.planId()));
            long fee = bandChecked(valid(() -> resolveFee(planId, in.monthlyFeeXaf())));
            Provision p = valid(() -> toProvision(ctx, in, fee));
            Pricing.Settings pricing = repo.pricing().settings();
            PlanDetail plan = repo.planDetails().stream().filter(x -> x.planId().equals(planId)).findFirst()
                    .orElseThrow(() -> new ControlPlaneException(Kind.INVALID, "unknown subscription plan"));
            if (plan.maxFacilities() != null && plan.maxFacilities() < 1) throw new ControlPlaneException(Kind.CONFLICT, "the plan allows no facilities");
            try {
                repo.provision(p);
            } catch (DuplicateException e) {
                throw new ControlPlaneException(Kind.CONFLICT, "tenant id or MINSANTE code already exists");
            } catch (UnknownReferenceException e) {
                throw new ControlPlaneException(Kind.INVALID, "unknown subscription plan");
            }
            // workspace (onboarding): type explicit or from the category; services explicit or the type's defaults. Only drives what is shown.
            String facilityType = valid(() -> facilityTypeOf(in));
            List<String> services = valid(() -> servicesOf(in));
            List<String> stored = repo.setFacilityProfile(p.tenantId(), p.facilityId(), facilityType, services, p.now());
            repo.enableFlags(p.tenantId(), plan.apiModules());   // the plan's included api.<module> switches (empty until the owner configures the plan)
            if (SubscriptionStatus.TRIAL.db().equals(p.status()) && pricing.trialMonths() != null) repo.setTrial(p.tenantId(), p.now(), Pricing.trialEnd(p.now(), pricing.trialMonths()));   // trial length UNCONFIGURED: no end date is invented
            audit.recordPlatform(auditContext(ctx), "FACILITY_PROVISIONED", p.facilityId(), p.facilityName(),
                    "Tenant " + p.tenantId() + " provisioned with first facility " + p.facilityId() + ", plan " + p.planId() + ", status " + p.status() + ", fee " + fee + " XAF "
                            + p.billingCycle() + "; facility type " + facilityType + ", services " + stored + "; plan modules enabled: " + (plan.apiModules().isEmpty() ? "none" : String.join(",", plan.apiModules()))
                            + "; facility administrator identity to be created in the identity provider");
            return view(repo.tenants(p.tenantId(), null, 1).get(0));
        });
        // committed: welcome the facility administrator (asynchronous; a mail problem never fails the provisioning). No password, no token.
        String facility = in.facilityName() == null || in.facilityName().isBlank() ? created.displayName() : in.facilityName().trim();
        com.opeshealth.platform.application.mail.WelcomeMailer.safely(welcomeMailer, new com.opeshealth.platform.application.mail.WelcomeMailer.Welcome(com.opeshealth.platform.application.mail.WelcomeMailer.TENANT_ADMIN, in.adminEmail(), in.adminName(), facility, "admin", "en", created.tenantId()));
        return created;
    }

    static String facilityTypeOf(ProvisionInput in) {
        if (in.facilityType() == null || in.facilityType().isBlank()) return com.opeshealth.platform.domain.Workspaces.typeOfCategory(in.category(), in.displayName());
        if (!com.opeshealth.platform.domain.Workspaces.FACILITY_TYPES.contains(in.facilityType())) throw new ControlPlaneValidationException("unknown facilityType");
        return in.facilityType();
    }

    static final java.util.Set<String> OPTIONAL_SERVICES = java.util.Set.of("consultation", "triage", "emergency", "pharmacy_dispensing", "laboratory", "imaging", "inpatient",
            "theatre", "maternity", "immunisation", "care_plans", "telehealth", "community_outreach");   // = platform.facilities services CHECK (V60760)
    static final java.util.Set<String> COMMON_SERVICES = java.util.Set.of("patient_directory", "staff_hr", "billing", "health_chats", "settings", "reports", "notifications", "profile");

    /** null = the type's defaults (platform.workspace_profile); common services are always on and never stored. */
    static List<String> servicesOf(ProvisionInput in) {
        if (in.services() == null) return null;
        List<String> out = new java.util.ArrayList<>();
        for (String s : in.services()) {
            if (s == null || COMMON_SERVICES.contains(s)) continue;
            if (!OPTIONAL_SERVICES.contains(s)) throw new ControlPlaneValidationException("unknown service: " + s);
            if (!out.contains(s)) out.add(s);
        }
        return out;
    }

    private Provision toProvision(TenantContext ctx, ProvisionInput in, long fee) {
        String plan = ControlPlane.planId(in.planId());
        SubscriptionStatus status = in.status() == null || in.status().isBlank() ? SubscriptionStatus.ACTIVE : parseStatus(in.status());
        if (status == SubscriptionStatus.DEPROVISIONED || status == SubscriptionStatus.SUSPENDED || status == SubscriptionStatus.PAST_DUE)
            throw new ControlPlaneValidationException("a new subscription starts as active, trial or pending");
        if (in.billingCycle() == null || in.billingCycle().isBlank()) throw new ControlPlaneValidationException("billingCycle is required: it is a term of the signed contract, not a default");
        BillingCycle cycle = parseCycle(in.billingCycle());
        String category = ControlPlane.required(in.category(), "category", 40);
        if (!ControlPlane.CATEGORIES.contains(category)) throw new ControlPlaneValidationException("unknown category");
        List<String> modules = in.activeModules() == null ? List.of() : in.activeModules().stream().map(m -> ControlPlane.required(m, "module", 80)).distinct().toList();
        String tenantId = ControlPlane.tenantId(in.tenantId());
        if (tenantId.equals(ctx.tenantId())) throw new ControlPlaneValidationException("tenantId is already the platform administrator's own tenant");
        return new Provision(tenantId, ControlPlane.required(in.displayName(), "displayName", 200), in.demo(),
                ControlPlane.facilityId(in.facilityId() == null || in.facilityId().isBlank() ? "main" : in.facilityId()),
                ControlPlane.required(in.facilityName() == null || in.facilityName().isBlank() ? in.displayName() : in.facilityName(), "facilityName", 200),
                ControlPlane.optional(in.facilityLevel(), "facilityLevel", 40), ControlPlane.required(in.legalEntity() == null || in.legalEntity().isBlank() ? in.displayName() : in.legalEntity(), "legalEntity", 200),
                ControlPlane.required(in.minsanteCode(), "minsanteCode", 40), category, ControlPlane.required(in.region(), "region", 80), ControlPlane.required(in.district(), "district", 80),
                ControlPlane.required(in.address(), "address", 300), ControlPlane.optional(in.directorName(), "directorName", 120),
                in.directorEmail() == null || in.directorEmail().isBlank() ? null : ControlPlane.email(in.directorEmail(), "directorEmail"), ControlPlane.optional(in.directorPhone(), "directorPhone", 40),
                ControlPlane.email(in.adminEmail(), "adminEmail"), ControlPlane.required(in.adminName(), "adminName", 120), ControlPlane.beds(in.bedCapacity()), modules, plan,
                status.db(), fee, cycle.db(), now());
    }

    /** Explicit fee wins; otherwise the plan's configured price; otherwise an error (TypeScript silently used 250000). Must run inside the actor-bound transaction. */
    private long resolveFee(String plan, Long explicit) {
        if (explicit != null) return ControlPlane.fee(explicit, "monthlyFeeXaf");
        Long configured = repo.plans().stream().filter(x -> x.planId().equals(plan)).findFirst().map(Plan::monthlyFeeXaf).orElse(null);
        if (configured == null) throw new ControlPlaneValidationException("monthlyFeeXaf is required: the plan has no configured price");
        return configured;
    }

    // ---- subscriptions --------------------------------------------------------------------------------------------------------
    public TenantView changeSubscription(TenantContext ctx, String tenantId, SubscriptionChange ch) {
        requirePlatformAdmin(ctx);   // AUTHZ-2: role before any validation of the body
        String t = valid(() -> ControlPlane.tenantId(tenantId));
        if (ch == null || (ch.planId() == null && ch.status() == null && ch.monthlyFeeXaf() == null && ch.billingCycle() == null))
            throw new ControlPlaneException(Kind.INVALID, "nothing to change");
        String plan = valid(() -> ch.planId() == null ? null : ControlPlane.planId(ch.planId()));
        SubscriptionStatus status = valid(() -> ch.status() == null ? null : parseStatus(ch.status()));
        BillingCycle cycle = valid(() -> ch.billingCycle() == null ? null : parseCycle(ch.billingCycle()));
        Long fee = valid(() -> ch.monthlyFeeXaf() == null ? null : ControlPlane.fee(ch.monthlyFeeXaf(), "monthlyFeeXaf"));
        String reason = valid(() -> ControlPlane.optional(ch.reason(), "reason", 300));
        if (status == SubscriptionStatus.DEPROVISIONED && reason == null) throw new ControlPlaneException(Kind.INVALID, "reason is required to deprovision a tenant");
        requirePlatformAdmin(ctx);
        if (t.equals(ctx.tenantId()) && (status == SubscriptionStatus.SUSPENDED || status == SubscriptionStatus.DEPROVISIONED))
            throw new ControlPlaneException(Kind.CONFLICT, "the platform administrator's own tenant cannot be suspended or deprovisioned");
        return run(ctx, () -> {
            if (fee != null) bandChecked(fee);
            String prev;
            try {
                prev = repo.updateSubscription(t, plan, status == null ? null : status.db(), fee, cycle == null ? null : cycle.db(), now())
                        .orElseThrow(() -> new ControlPlaneException(Kind.NOT_FOUND, "tenant has no subscription"));
            } catch (DeprovisionedException e) {
                throw new ControlPlaneException(Kind.CONFLICT, "tenant is deprovisioned (final)");
            } catch (UnknownReferenceException e) {
                throw new ControlPlaneException(Kind.INVALID, "unknown subscription plan");
            }
            if (status == SubscriptionStatus.TRIAL && repo.pricing().settings().trialMonths() != null) repo.setTrial(t, now(), Pricing.trialEnd(now(), repo.pricing().settings().trialMonths()));   // set once, never reset
            TenantContext actx = auditContext(ctx);
            TenantRow row = repo.tenants(t, null, 1).get(0);
            String facility = row.facilityIds().isEmpty() ? null : row.facilityIds().get(0);
            String name = row.displayName();
            if (status != null && !status.db().equals(prev)) {
                audit.recordPlatform(actx, "STATUS_TOGGLED", facility, name, "Tenant " + t + " operational status transitioned from \"" + prev + "\" to \"" + status.db() + "\""
                        + (reason == null ? "" : "; reason: " + reason));
            }
            if (plan != null || fee != null || cycle != null) {
                audit.recordPlatform(actx, "SUBSCRIPTION_CHANGE", facility, name, "Tenant " + t + " subscription now plan " + row.planId() + ", fee " + row.monthlyFeeXaf() + " XAF "
                        + row.billingCycle() + (reason == null ? "" : "; reason: " + reason));
            }
            return view(row);
        });
    }

    private static SubscriptionStatus parseStatus(String s) {
        try { return SubscriptionStatus.fromDb(s.trim()); } catch (IllegalArgumentException e) { throw new ControlPlaneValidationException("status must be active, suspended, pending, trial, past_due or deprovisioned"); }
    }

    private static BillingCycle parseCycle(String s) {
        try { return BillingCycle.fromDb(s.trim()); } catch (IllegalArgumentException e) { throw new ControlPlaneValidationException("billingCycle must be monthly, quarterly or annual"); }
    }

    // ---- impersonation --------------------------------------------------------------------------------------------------------
    /**
     * Starts a reason-required, time-boxed support session on a tenant. Needs platform_admin AND a verified MFA step-up. The session row and the platform audit
     * entry commit together; the target tenant's own audit chain also receives IMPERSONATE_TENANT (so the tenant can see it). If that second write fails the
     * session is ended immediately and the error is returned: there is never a live session without both audit rows.
     */
    public Grant startImpersonation(TenantContext ctx, String tenantId, String reason, Integer ttlMinutes) {
        requirePlatformAdmin(ctx);
        if (!ctx.mfaVerified()) throw new ControlPlaneException(Kind.FORBIDDEN, "MFA step-up required");
        String t = valid(() -> ControlPlane.tenantId(tenantId));
        String why = valid(() -> policy.reason(reason));
        var ttl = valid(() -> policy.duration(ttlMinutes));
        if (t.equals(ctx.tenantId())) throw new ControlPlaneException(Kind.INVALID, "cannot impersonate the platform administrator's own tenant");
        Instant started = now();
        Instant expires = started.plus(ttl);
        String id = UUID.randomUUID().toString();
        run(ctx, () -> {
            if (!repo.startImpersonation(id, t, why, started, expires)) throw new ControlPlaneException(Kind.NOT_FOUND, "tenant not found or deprovisioned");
            audit.recordPlatform(auditContext(ctx), "CLINICAL_ACCESS", null, null, "Impersonation session " + id + " started on tenant " + t + " until " + expires + "; reason: " + why);
            return null;
        });
        try {
            TenantContext target = new TenantContext(t, Set.of(TenantContext.ALL_FACILITIES), ctx.actorId(), Set.of(ControlPlane.PLATFORM_ADMIN_ROLE), true);
            audit.record(target, null, "IMPERSONATE_TENANT", id, "Platform administrator opened a time-boxed support session until " + expires + "; reason: " + why, null);
        } catch (RuntimeException e) {
            run(ctx, () -> {
                repo.endImpersonation(id, now());
                audit.recordPlatform(auditContext(ctx), "CLINICAL_ACCESS", null, null, "Impersonation session " + id + " ended at once: target tenant audit entry could not be written");
                return null;
            });
            throw new ControlPlaneException(Kind.CONFLICT, "impersonation refused: the tenant audit entry could not be written");
        }
        return new Grant(id, t, started, expires, policy.grantedRoles());
    }

    public void endImpersonation(TenantContext ctx, String sessionId) {
        UUID.fromString(validUuid(sessionId));
        run(ctx, () -> {
            Session s = repo.session(sessionId).filter(x -> x.adminActor().equals(ctx.actorId()))
                    .orElseThrow(() -> new ControlPlaneException(Kind.NOT_FOUND, "impersonation session not found"));
            if (repo.endImpersonation(s.sessionId(), now())) {
                audit.recordPlatform(auditContext(ctx), "CLINICAL_ACCESS", null, null, "Impersonation session " + s.sessionId() + " on tenant " + s.targetTenantId() + " ended by the administrator");
            }
            return null;
        });
    }

    /**
     * The tenant context an active session grants to the SAME administrator: target tenant, whole tenant, the placeholder granted roles, the administrator as actor
     * (so every action inside is attributed to them, never to a tenant user). Fails closed once the session is expired, ended, unknown, someone else's, or the tenant
     * was deprovisioned. NOT wired into the request filter yet (owner decision).
     */
    public TenantContext resolveImpersonation(TenantContext ctx, String sessionId) {
        validUuid(sessionId);
        return run(ctx, () -> {
            Session s = repo.session(sessionId).filter(x -> x.adminActor().equals(ctx.actorId()))
                    .orElseThrow(() -> new ControlPlaneException(Kind.NOT_FOUND, "impersonation session not found"));
            if (!s.activeAt(Instant.now(clock))) throw new ControlPlaneException(Kind.FORBIDDEN, "impersonation session expired or ended");
            boolean live = repo.tenants(s.targetTenantId(), null, 1).stream().anyMatch(r -> !"deprovisioned".equals(r.status()));
            if (!live) throw new ControlPlaneException(Kind.FORBIDDEN, "tenant is deprovisioned");
            return new TenantContext(s.targetTenantId(), Set.of(TenantContext.ALL_FACILITIES), ctx.actorId(), policy.grantedRoles(), ctx.mfaVerified());
        });
    }

    private static String validUuid(String id) {
        try { UUID.fromString(id); return id; } catch (RuntimeException e) { throw new ControlPlaneException(Kind.NOT_FOUND, "impersonation session not found"); }
    }
}
