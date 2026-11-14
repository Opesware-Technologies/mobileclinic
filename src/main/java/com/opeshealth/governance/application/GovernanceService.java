package com.opeshealth.governance.application;

import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.governance.application.GovernanceRepository.Page;
import com.opeshealth.governance.domain.Governance.*;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Terminology concepts, the workflow-rule registry and change requests. Roles are placeholders (D42): write = admin; read = admin|clinician|saas_admin
 * (change requests: admin|saas_admin). Rules are only recorded and toggled: nothing evaluates a rule expression, exactly as in TypeScript.
 */
public class GovernanceService {
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");
    public static final Set<String> CR_READ_ROLES = Set.of("admin", "saas_admin");
    public static final Set<String> WRITE_ROLES = Set.of("admin");

    public record ConceptInput(Domain domain, String primaryCode, CodeSystem primarySystem, String displayEn, String displayFr, String minsanteCategory, List<Mapping> mappings) {}
    public record RuleInput(String ruleCode, String nameEn, String nameFr, int moduleNumber, String triggerEvent, String conditionExpression, String actionType, String actionTarget, boolean enabled) {}
    public record ChangeInput(String title, String waveOrPhase, List<Integer> modulesAffected, boolean additiveOnlyVerified, String backupSnapshotId, String featureFlagKey, String pilotTenantId, String rollbackPlan, boolean submit) {}

    private final TenantScopedTransactions tx;
    private final GovernanceRepository repo;
    private final GovernanceEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public GovernanceService(TenantScopedTransactions tx, GovernanceRepository repo, GovernanceEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    // ---- terminology ------------------------------------------------------------------------------------------------------
    public Concept addConcept(TenantContext ctx, ConceptInput in, String key) {
        requireRole(ctx, WRITE_ROLES);
        return tx.execute(ctx, () -> {
            var replay = replay(ctx, key, "concept|" + in);
            if (replay != null) return repo.findConcept(ctx.tenantId(), replay).orElseThrow();
            Concept c = valid(() -> new Concept(UUID.randomUUID().toString(), in.domain(), in.primaryCode() == null ? null : in.primaryCode().trim(), in.primarySystem(), in.displayEn(), in.displayFr(), in.minsanteCategory(),
                    true, in.mappings(), ctx.actorId(), now(), 1));
            if (repo.conceptExists(ctx.tenantId(), c.primarySystem(), c.primaryCode())) throw new GovernanceException(Kind.INVALID, "this code already exists in the system");
            repo.insertConcept(ctx.tenantId(), c);
            remember(ctx, key, "concept|" + in, c.id());
            return c;
        });
    }

    public Concept getConcept(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.findConcept(ctx.tenantId(), id).orElseThrow(() -> new GovernanceException(Kind.NOT_FOUND, "concept not found")));
    }

    public Page<Concept> concepts(TenantContext ctx, Domain domain, CodeSystem system, String q, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.concepts(ctx.tenantId(), domain, system, q == null || q.isBlank() ? null : q.trim(), cursor, bounded(limit)));
    }

    // ---- workflow rules ---------------------------------------------------------------------------------------------------
    public Rule registerRule(TenantContext ctx, RuleInput in, String key) {
        requireRole(ctx, WRITE_ROLES);
        return tx.execute(ctx, () -> {
            var replay = replay(ctx, key, "rule|" + in);
            if (replay != null) return repo.findRule(ctx.tenantId(), replay, false).orElseThrow();
            Rule r = valid(() -> new Rule(UUID.randomUUID().toString(), in.ruleCode() == null ? null : in.ruleCode().trim(), in.nameEn(), in.nameFr(), in.moduleNumber(), in.triggerEvent(), in.conditionExpression(), in.actionType(),
                    in.actionTarget(), in.enabled(), null, 0, ctx.actorId(), now(), 1));
            if (repo.ruleCodeExists(ctx.tenantId(), r.ruleCode())) throw new GovernanceException(Kind.INVALID, "a rule with this code already exists");
            repo.insertRule(ctx.tenantId(), r);
            remember(ctx, key, "rule|" + in, r.id());
            return r;
        });
    }

    public Rule toggleRule(TenantContext ctx, String id) {
        requireRole(ctx, WRITE_ROLES);
        return tx.execute(ctx, () -> {
            Rule before = repo.findRule(ctx.tenantId(), id, true).orElseThrow(() -> new GovernanceException(Kind.NOT_FOUND, "rule not found"));
            if (!repo.saveRule(ctx.tenantId(), before, before.toggled())) throw new GovernanceException(Kind.VERSION_CONFLICT, "rule changed concurrently");
            events.publish(ctx, null, id, "workflow_rule", "governance.rule.toggled", "{\"ruleId\":\"" + id + "\",\"enabled\":" + !before.enabled() + "}");
            return repo.findRule(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    public Rule getRule(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.findRule(ctx.tenantId(), id, false).orElseThrow(() -> new GovernanceException(Kind.NOT_FOUND, "rule not found")));
    }

    public Page<Rule> rules(TenantContext ctx, Boolean enabled, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.rules(ctx.tenantId(), enabled, cursor, bounded(limit)));
    }

    // ---- change requests --------------------------------------------------------------------------------------------------
    public ChangeRequest requestChange(TenantContext ctx, ChangeInput in, String key) {
        requireRole(ctx, WRITE_ROLES);
        return tx.execute(ctx, () -> {
            var replay = replay(ctx, key, "change|" + in);
            if (replay != null) return repo.findChange(ctx.tenantId(), replay, false).orElseThrow();
            Instant now = now();
            int year = now.atZone(ZoneOffset.UTC).getYear();
            long seq = repo.nextSequence(ctx.tenantId(), "change-request", year, 1);
            ChangeRequest c = valid(() -> new ChangeRequest(UUID.randomUUID().toString(), "CR-" + year + "-WAVE-" + String.format("%03d", seq), in.title(), in.waveOrPhase(), in.modulesAffected(), in.additiveOnlyVerified(),
                    blank(in.backupSnapshotId()), blank(in.featureFlagKey()), blank(in.pilotTenantId()), in.rollbackPlan(), in.submit() ? CrStatus.PENDING_APPROVAL : CrStatus.DRAFT, ctx.actorId(), null, null, now, 1));
            repo.insertChange(ctx.tenantId(), c);
            events.publish(ctx, null, c.id(), "change_request", "governance.change_request.logged", "{\"changeRequestId\":\"" + c.id() + "\",\"number\":\"" + c.crNumber() + "\"}");
            remember(ctx, key, "change|" + in, c.id());
            return c;
        });
    }

    public ChangeRequest transitionChange(TenantContext ctx, String id, CrStatus to) {
        requireRole(ctx, WRITE_ROLES);
        return tx.execute(ctx, () -> {
            ChangeRequest before = repo.findChange(ctx.tenantId(), id, true).orElseThrow(() -> new GovernanceException(Kind.NOT_FOUND, "change request not found"));
            ChangeRequest after = valid(() -> before.transition(to, ctx.actorId(), now()));
            if (!repo.saveChange(ctx.tenantId(), before, after)) throw new GovernanceException(Kind.VERSION_CONFLICT, "change request changed concurrently");
            events.publish(ctx, null, id, "change_request", "governance.change_request." + to.db(), "{\"changeRequestId\":\"" + id + "\"}");
            return repo.findChange(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    public ChangeRequest getChange(TenantContext ctx, String id) {
        requireRole(ctx, CR_READ_ROLES);
        return tx.execute(ctx, () -> repo.findChange(ctx.tenantId(), id, false).orElseThrow(() -> new GovernanceException(Kind.NOT_FOUND, "change request not found")));
    }

    public Page<ChangeRequest> changes(TenantContext ctx, CrStatus status, String cursor, int limit) {
        requireRole(ctx, CR_READ_ROLES);
        return tx.execute(ctx, () -> repo.changes(ctx.tenantId(), status, cursor, bounded(limit)));
    }

    // ---- helpers ----------------------------------------------------------------------------------------------------------
    private String replay(TenantContext ctx, String key, String material) {
        if (key == null || idempotency == null) return null;
        var prior = idempotency.find(ctx.tenantId(), key);
        if (prior.isEmpty()) return null;
        if (!prior.get().requestHash().equals(IdempotencyKeys.sha256(material))) throw new GovernanceException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
        return prior.get().resultId();
    }

    private void remember(TenantContext ctx, String key, String material, String resultId) {
        if (key != null && idempotency != null) idempotency.remember(ctx.tenantId(), key, IdempotencyKeys.sha256(material), resultId);
    }

    private static <T> T valid(java.util.function.Supplier<T> s) {
        try {
            return s.get();
        } catch (GovernanceValidationException e) {
            throw new GovernanceException(Kind.INVALID, e.getMessage());
        }
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static int bounded(int l) { return Math.max(1, Math.min(l, 200)); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new GovernanceException(Kind.FORBIDDEN, "role not permitted");
    }
}
