package com.opeshealth.orders_medication.application;

import com.opeshealth.orders_medication.application.OrderingRepository.Page;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.domain.Ordering;
import com.opeshealth.orders_medication.domain.Ordering.CdsRule;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Module 10, Clinical decision support (D1342-D1345): the clinic-authored rule catalogue (drug-drug, drug-allergy, drug-condition, critical value, preventive reminder). The catalogue starts EMPTY and a
 * threshold starts UNSET (null): NO rule, interaction pair or limit is defined by the platform. Every content edit keeps the earlier version (append-only revisions, audited); editing an active rule
 * returns it to draft so a change is never live unreviewed. The only evaluation built is the arithmetic comparison of a value against the CLINIC'S OWN configured critical-value bounds; with no active
 * rule the answer says {@code configured = false} and never claims the value is safe. The existing BR-002/BR-003/BR-008/BR-009 ports (vitals CDS, NEWS2, dosing) are untouched.
 */
public class CdsRuleService extends OrderingSupport {
    public static final Set<String> ADMIN_ROLES = Set.of("admin");
    public static final Set<String> EVALUATE_ROLES = Set.of("admin", "clinician");
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");
    private static final Pattern PARAM_NAME = Pattern.compile("^[a-z][a-z0-9_]{0,39}$");

    public record RuleInput(String facilityId, String kind, String name, String severity, String message, Map<String, String> params) {}
    public record UpdateInput(String name, String severity, String message, Map<String, String> params) {}
    public record Alert(String ruleId, String name, String severity, String message, String direction) {}
    /** {@code configured} is false when the clinic has no active critical-value rule for the analyte: nothing was checked, and nothing is implied about the value. */
    public record Evaluation(boolean configured, List<Alert> alerts) {}

    public CdsRuleService(TenantScopedTransactions tx, OrderingRepository repo, StockEvents events, IdempotencyKeys idempotency, Clock clock) { super(tx, repo, events, idempotency, clock); }

    public CdsRuleService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    public CdsRule create(TenantContext ctx, RuleInput in, String key) {
        requireRole(ctx, ADMIN_ROLES);
        requireKey(key);
        return tx.execute(ctx, () -> idempotentCreate(ctx, key, "cdc|" + in, id -> repo.findRule(ctx.tenantId(), id, false), CdsRule::id, CdsRule::facilityId, () -> {
            String facility = requireText(in.facilityId(), "facilityId", 64);
            requireFacility(ctx, facility);
            Instant now = now();
            CdsRule r = new CdsRule(UUID.randomUUID().toString(), facility, oneOf(in.kind(), Ordering.CDS_KINDS, "kind"), requireText(in.name(), "name", 200), oneOf(in.severity(), Ordering.SEVERITIES, "severity"),
                    optionalText(in.message(), "message", 1000), params(in.params()), "draft", 1, ctx.actorId(), ctx.actorId(), now, now, 1);
            repo.insertRule(ctx.tenantId(), r);
            record(ctx, facility, "UPDATE_SYSTEM_CONFIG", r.id(), "Decision-support rule " + r.id() + " created (draft)", "cds_rule", "orders_medication.cds_rule.created");
            return r;
        }));
    }

    public CdsRule update(TenantContext ctx, String id, long ifMatch, UpdateInput in) {
        requireRole(ctx, ADMIN_ROLES);
        return tx.execute(ctx, () -> {
            CdsRule b = load(ctx, id, ifMatch);
            if (b.status().equals("retired")) throw new StockException(Kind.CONFLICT, "a retired rule cannot be edited");
            Instant now = now();
            repo.insertRuleRevision(ctx.tenantId(), b, ctx.actorId(), now);
            CdsRule n = new CdsRule(id, b.facilityId(), b.kind(), requireText(in.name(), "name", 200), oneOf(in.severity(), Ordering.SEVERITIES, "severity"), optionalText(in.message(), "message", 1000), params(in.params()),
                    "draft", b.contentRev() + 1, b.createdBy(), ctx.actorId(), b.createdAt(), now, b.version());
            saved(repo.updateRule(ctx.tenantId(), n, ifMatch), "rule");
            record(ctx, b.facilityId(), "UPDATE_SYSTEM_CONFIG", id, "Decision-support rule " + id + " edited to content revision " + n.contentRev() + " (back to draft)", "cds_rule", "orders_medication.cds_rule.updated");
            return repo.findRule(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    /** A critical-value rule needs its analyte and at least one bound; any other kind needs its message. An UNSET threshold can never be activated. */
    public CdsRule activate(TenantContext ctx, String id, long ifMatch) {
        requireRole(ctx, ADMIN_ROLES);
        return tx.execute(ctx, () -> {
            CdsRule b = load(ctx, id, ifMatch);
            if (!b.status().equals("draft")) throw new StockException(Kind.CONFLICT, "only a draft rule can be activated (it is " + b.status() + ")");
            if (b.kind().equals("critical_value")) {
                if (blank(b.params().get("analyte"))) throw new StockException(Kind.NOT_CONFIGURED, "the analyte is UNSET: set it before activation");
                BigDecimal low = number(b.params().get("low")), high = number(b.params().get("high"));
                if (low == null && high == null) throw new StockException(Kind.NOT_CONFIGURED, "both bounds are UNSET: set at least one before activation");
                if (low != null && high != null && low.compareTo(high) > 0) throw new StockException(Kind.INVALID, "low cannot be greater than high");
            } else if (blank(b.message())) {
                throw new StockException(Kind.NOT_CONFIGURED, "the rule message is empty: write it before activation");
            }
            return move(ctx, b, "active", ifMatch, "activated");
        });
    }

    public CdsRule retire(TenantContext ctx, String id, long ifMatch) {
        requireRole(ctx, ADMIN_ROLES);
        return tx.execute(ctx, () -> {
            CdsRule b = load(ctx, id, ifMatch);
            if (b.status().equals("retired")) throw new StockException(Kind.CONFLICT, "the rule is already retired");
            return move(ctx, b, "retired", ifMatch, "retired");
        });
    }

    public CdsRule get(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            CdsRule r = repo.findRule(ctx.tenantId(), id, false).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "rule not found"));
            requireFacility(ctx, r.facilityId());
            return r;
        });
    }

    public Page<CdsRule> list(TenantContext ctx, String kind, String status, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        if (kind != null) oneOf(kind, Ordering.CDS_KINDS, "kind");
        if (status != null) oneOf(status, Set.of("draft", "active", "retired"), "status");
        return tx.execute(ctx, () -> repo.pageRules(ctx.tenantId(), ctx.allowedFacilityIds(), kind, status, cursor, CpoeService.clamp(limit)));
    }

    /** Compares a value with the clinic's own active critical-value bounds for the analyte. Strictly below low or strictly above high raises that rule's alert. Writes nothing. */
    public Evaluation evaluateCriticalValue(TenantContext ctx, String facilityId, String analyte, BigDecimal value) {
        requireRole(ctx, EVALUATE_ROLES);
        return tx.execute(ctx, () -> {
            String facility = requireText(facilityId, "facilityId", 64);
            requireFacility(ctx, facility);
            String a = requireText(analyte, "analyte", 200);
            if (value == null) throw new StockException(Kind.INVALID, "value is required");
            List<Alert> alerts = new ArrayList<>();
            boolean configured = false;
            for (CdsRule r : repo.activeRules(ctx.tenantId(), facility, "critical_value")) {
                if (!a.equalsIgnoreCase(String.valueOf(r.params().get("analyte")).trim())) continue;
                configured = true;
                BigDecimal low = number(r.params().get("low")), high = number(r.params().get("high"));
                if (low != null && value.compareTo(low) < 0) alerts.add(new Alert(r.id(), r.name(), r.severity(), r.message(), "below_low"));
                else if (high != null && value.compareTo(high) > 0) alerts.add(new Alert(r.id(), r.name(), r.severity(), r.message(), "above_high"));
            }
            return new Evaluation(configured, alerts);
        });
    }

    private CdsRule move(TenantContext ctx, CdsRule b, String status, long ifMatch, String verb) {
        CdsRule n = new CdsRule(b.id(), b.facilityId(), b.kind(), b.name(), b.severity(), b.message(), b.params(), status, b.contentRev(), b.createdBy(), ctx.actorId(), b.createdAt(), now(), b.version());
        saved(repo.updateRule(ctx.tenantId(), n, ifMatch), "rule");
        record(ctx, b.facilityId(), "UPDATE_SYSTEM_CONFIG", b.id(), "Decision-support rule " + b.id() + " " + verb, "cds_rule", "orders_medication.cds_rule." + verb);
        return repo.findRule(ctx.tenantId(), b.id(), false).orElseThrow();
    }

    private CdsRule load(TenantContext ctx, String id, long ifMatch) {
        CdsRule r = repo.findRule(ctx.tenantId(), id, true).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "rule not found"));
        requireFacility(ctx, r.facilityId());
        checkVersion(r.version(), ifMatch, "rule");
        return r;
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    private static BigDecimal number(String s) {
        if (blank(s)) return null;
        try { return new BigDecimal(s.trim()); } catch (NumberFormatException e) { throw new StockException(Kind.INVALID, "a threshold must be a decimal number"); }
    }

    private static Map<String, String> params(Map<String, String> in) {
        Map<String, String> out = new LinkedHashMap<>();
        if (in == null) return out;
        if (in.size() > 20) throw new StockException(Kind.INVALID, "a rule has at most 20 parameters");
        for (var e : in.entrySet()) {
            if (e.getKey() == null || !PARAM_NAME.matcher(e.getKey()).matches()) throw new StockException(Kind.INVALID, "a parameter name is lower-case letters, digits and underscores");
            String v = e.getValue();
            if (v != null && v.length() > 200) throw new StockException(Kind.INVALID, "a parameter value is too long");
            out.put(e.getKey(), v == null || v.isBlank() ? null : v.trim());      // null = UNSET
        }
        return out;
    }
}
