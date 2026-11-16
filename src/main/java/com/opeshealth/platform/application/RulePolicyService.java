package com.opeshealth.platform.application;

import com.opeshealth.platform.application.RulePolicyException.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Versioned, effective-dated, audited rule policies (D1200-D1210). The thresholds, weights, bands and texts of each rule family are DATA per tenant. Changing one is
 * maker-checker: an admin proposes a new version (the full parameter set, never a patch), a DIFFERENT admin approves it (the database trigger also refuses maker =
 * checker), and it applies from the later of its effective time and its approval time, so no past result is ever re-interpreted. Old versions are kept for ever
 * (insert-only), so the evaluation period can compare policy versions. A tenant with no approved version runs the default: the exact legacy-ported values,
 * labelled "legacy-ported, owner-provisional". Safety and legal invariants (emergency care never blocked, audit, tenant isolation) are in code and are not parameters.
 * The role is checked BEFORE the body or the path is judged.
 */
public class RulePolicyService implements RulePolicies {
    public static final Set<String> CHANGE_ROLES = Set.of("admin", "platform_admin");
    public static final Set<String> READ_ROLES = Set.of("admin", "platform_admin", "saas_admin", "clinician");
    public static final String STATUS_DRAFT = "draft", STATUS_APPROVED = "approved", STATUS_REJECTED = "rejected";

    public record Version(String id, String family, int versionNo, String label, String signoffReference, Instant effectiveFrom, Map<String, Object> params, String status, String maker,
                          Instant proposedAt, String checker, Instant decidedAt, String decisionNote) {
        /** The instant the version starts to apply: never before it was approved. */
        public Instant appliesFrom() { return decidedAt == null || decidedAt.isBefore(effectiveFrom) ? effectiveFrom : decidedAt; }
    }

    public record FamilyView(String family, String rule, int activeVersionNo, String activeLabel, int latestVersionNo, int pendingProposals) {}

    public record Detail(String family, String rule, Policy active, Map<String, Object> activeParams, Map<String, Object> defaults, String defaultLabel, int latestVersionNo) {}

    public record Page<T>(List<T> items, String nextCursor) {}

    /** Persistence port (tenant-scoped by RLS; the tenant is also in every predicate). */
    public interface Store {
        int latestVersionNo(String tenantId, String family);
        int pendingCount(String tenantId, String family);
        void insert(String tenantId, Version v);
        Optional<Version> find(String tenantId, String id, boolean forUpdate);
        /** @return false when the row was already decided */
        boolean decide(String tenantId, String id, String status, String checker, Instant at, String note);
        Page<Version> page(String tenantId, String family, String cursor, int limit);
        /** The approved version in force at {@code at}: the greatest applies-from not after {@code at}, ties by the higher version number. */
        Optional<Version> effective(String tenantId, String family, Instant at);
    }

    private final TenantScopedTransactions tx;
    private final Store store;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private final Supplier<List<RuleFamilyDefinition>> families;
    private AuditRecorder audit = AuditRecorder.NONE;

    public RulePolicyService(TenantScopedTransactions tx, Store store, IdempotencyKeys idempotency, Clock clock, Supplier<List<RuleFamilyDefinition>> families) {
        this.tx = tx; this.store = store; this.idempotency = idempotency; this.clock = clock; this.families = families;
    }

    public RulePolicyService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    private Optional<RuleFamilyDefinition> definition(String family) { return families.get().stream().filter(f -> f.key().equals(family)).findFirst(); }

    private RuleFamilyDefinition require(String family) {
        return definition(family).orElseThrow(() -> new RulePolicyException(Kind.NOT_FOUND, "unknown rule family"));
    }

    // ---- resolution (used by the rule services; any authenticated rule path may resolve, no role needed: it only reads the tenant's own policy) ----------------------
    @Override
    public Policy resolve(TenantContext ctx, String family, Instant at) {
        return tx.execute(ctx, () -> store.effective(ctx.tenantId(), family, at)
                .map(v -> new Policy(family, v.versionNo(), v.label(), v.params())).orElseGet(() -> Policy.defaultFor(family)));
    }

    // ---- reads ---------------------------------------------------------------------------------------------------------------------------------------------------
    public List<FamilyView> list(TenantContext ctx) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            List<FamilyView> out = new ArrayList<>();
            for (RuleFamilyDefinition f : families.get()) {
                Policy p = resolve(ctx, f.key(), Instant.now(clock));
                out.add(new FamilyView(f.key(), f.rule(), p.versionNo(), p.label(), store.latestVersionNo(ctx.tenantId(), f.key()), store.pendingCount(ctx.tenantId(), f.key())));
            }
            return out;
        });
    }

    public Detail get(TenantContext ctx, String family) {
        requireRole(ctx, READ_ROLES);
        RuleFamilyDefinition def = require(family);
        return tx.execute(ctx, () -> {
            Policy p = resolve(ctx, family, Instant.now(clock));
            return new Detail(family, def.rule(), p, p.isDefault() ? def.defaults() : p.params(), def.defaults(), RuleFamilyDefinition.LEGACY_LABEL, store.latestVersionNo(ctx.tenantId(), family));
        });
    }

    public Page<Version> versions(TenantContext ctx, String family, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        require(family);
        return tx.execute(ctx, () -> store.page(ctx.tenantId(), family, cursor, Math.max(1, Math.min(limit, 200))));
    }

    // ---- maker-checker --------------------------------------------------------------------------------------------------------------------------------------------
    /** Proposes the full parameter set of a new version. {@code ifMatch} is the family's latest version number the caller saw (0 = none yet). */
    public Version propose(TenantContext ctx, String family, String label, Instant effectiveFrom, String signoffReference, Map<String, Object> params, long ifMatch, String idempotencyKey) {
        requireRole(ctx, CHANGE_ROLES);                                                       // role BEFORE the path or body is judged
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new RulePolicyException(Kind.INVALID, "Idempotency-Key header is required");
        RuleFamilyDefinition def = require(family);
        String lab = label == null ? "" : label.trim(), ref = signoffReference == null ? "" : signoffReference.trim();
        if (lab.isEmpty() || lab.length() > 200) throw new RulePolicyException(Kind.INVALID, "label is required (max 200 characters)");
        if (ref.isEmpty() || ref.length() > 300) throw new RulePolicyException(Kind.INVALID, "sign-off reference is required (max 300 characters)");
        if (RulePolicies.DEFAULT_LABEL.equalsIgnoreCase(lab)) throw new RulePolicyException(Kind.INVALID, "that label is reserved for the default legacy-ported policy");
        try {
            def.validate(params);
        } catch (RuleJson.ParamsException e) {
            throw new RulePolicyException(Kind.INVALID, e.getMessage());
        }
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("rule-policy|" + family + "|" + lab + "|" + effectiveFrom + "|" + ref + "|" + params + "|" + ifMatch);
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new RulePolicyException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return store.find(ctx.tenantId(), prior.get().resultId(), false).orElseThrow();
            }
            int latest = store.latestVersionNo(ctx.tenantId(), family);
            if (latest != ifMatch) throw new RulePolicyException(Kind.VERSION_CONFLICT, "the policy changed (latest version " + latest + "); read it and propose again");
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            Version v = new Version(UUID.randomUUID().toString(), family, latest + 1, lab, ref, effectiveFrom == null ? now : effectiveFrom.truncatedTo(ChronoUnit.MICROS), params, STATUS_DRAFT, ctx.actorId(), now, null, null, null);
            store.insert(ctx.tenantId(), v);
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", v.id(), "Proposed rule policy " + family + " version " + v.versionNo() + "; sign-off reference " + ref);
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, v.id());
            return v;
        });
    }

    public Version approve(TenantContext ctx, String family, String id, String note, long ifMatch, String idempotencyKey) {
        return decide(ctx, family, id, STATUS_APPROVED, note, ifMatch, idempotencyKey);
    }

    public Version reject(TenantContext ctx, String family, String id, String reason, long ifMatch, String idempotencyKey) {
        requireRole(ctx, CHANGE_ROLES);
        if (reason == null || reason.isBlank()) throw new RulePolicyException(Kind.INVALID, "a reason is required to reject a proposal");
        return decide(ctx, family, id, STATUS_REJECTED, reason, ifMatch, idempotencyKey);
    }

    private Version decide(TenantContext ctx, String family, String id, String status, String note, long ifMatch, String idempotencyKey) {
        requireRole(ctx, CHANGE_ROLES);
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new RulePolicyException(Kind.INVALID, "Idempotency-Key header is required");
        require(family);
        String n = note == null || note.isBlank() ? null : note.trim();
        if (n != null && n.length() > 1000) throw new RulePolicyException(Kind.INVALID, "note too long (max 1000 characters)");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("rule-policy-" + status + "|" + family + "|" + id + "|" + n + "|" + ifMatch);
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new RulePolicyException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return store.find(ctx.tenantId(), prior.get().resultId(), false).orElseThrow();
            }
            Version v = store.find(ctx.tenantId(), id, true).filter(x -> x.family().equals(family)).orElseThrow(() -> new RulePolicyException(Kind.NOT_FOUND, "proposal not found"));
            if (v.versionNo() != ifMatch) throw new RulePolicyException(Kind.VERSION_CONFLICT, "the proposal is version " + v.versionNo());
            if (!STATUS_DRAFT.equals(v.status())) throw new RulePolicyException(Kind.VERSION_CONFLICT, "the proposal was already decided");
            if (v.maker().equals(ctx.actorId())) throw new RulePolicyException(Kind.SEPARATION_OF_DUTIES, "the person who proposed a rule policy cannot decide it; ask another admin");
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            if (!store.decide(ctx.tenantId(), id, status, ctx.actorId(), now, n)) throw new RulePolicyException(Kind.VERSION_CONFLICT, "the proposal was already decided");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", id, (STATUS_APPROVED.equals(status) ? "Approved" : "Rejected") + " rule policy " + family + " version " + v.versionNo() + " proposed by another user");
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, id);
            return store.find(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new RulePolicyException(Kind.FORBIDDEN, "role not permitted");
    }
}
