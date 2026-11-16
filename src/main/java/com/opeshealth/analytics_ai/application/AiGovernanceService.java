package com.opeshealth.analytics_ai.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.DocumentStoreException;
import com.opeshealth.platform.application.DocumentStoreException.Kind;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Module 84 AI services, governance only (D1620-D1629): a human's ACCEPT / EDIT / REJECT of an AI suggestion with a sign-off reference, and clinic-entered
 * model-monitoring metrics. No model is called here; both logs are insert-only. Flag api.ai_services (default OFF) answers 404 before anything else.
 */
public class AiGovernanceService {
    public static final Set<String> DECISIONS = Set.of("ACCEPT", "EDIT", "REJECT");
    static final Set<String> WRITE_DECISION_ROLES = Set.of("admin", "clinician");
    static final Set<String> MONITOR_ROLES = Set.of("admin");
    static final Set<String> READ_ROLES = Set.of("admin");

    public record Decision(UUID id, String facilityId, String suggestionRef, String decision, String editedText, String reason, String signoffReference, String decidedBy, Instant createdAt, String requestHash) {}
    public record Monitoring(UUID id, String facilityId, String modelName, String modelVersion, String metricName, BigDecimal metricValue, Integer sampleSize, LocalDate periodStart, LocalDate periodEnd,
                             String notes, String recordedBy, Instant createdAt, String requestHash) {}
    public record Page<T>(List<T> items, String nextCursor) {}

    public interface Store {
        Optional<Decision> findDecisionByKey(String tenantId, String key);
        void insert(String tenantId, String key, Decision d);
        Page<Decision> listDecisions(String tenantId, String suggestionRef, String cursor, int limit);
        Optional<Decision> findDecision(String tenantId, UUID id);
        Optional<Monitoring> findMonitoringByKey(String tenantId, String key);
        void insert(String tenantId, String key, Monitoring m);
        Page<Monitoring> listMonitoring(String tenantId, String cursor, int limit);
    }

    private final TenantFeatureFlags flags;
    private final TenantScopedTransactions tx;
    private final Store store;
    private final AuditRecorder audit;

    public AiGovernanceService(TenantFeatureFlags flags, TenantScopedTransactions tx, Store store, AuditRecorder audit) {
        this.flags = flags; this.tx = tx; this.store = store; this.audit = audit;
    }

    /** Kill switch first (404), then the role; the body is judged only after both. */
    private void gate(TenantContext ctx, Set<String> roles) {
        if (!flags.isEnabled(ctx, "api.ai_services")) throw new DocumentStoreException(Kind.NOT_FOUND, "ai_services API not enabled for this tenant");
        if (ctx.roles().stream().noneMatch(roles::contains)) throw new AiAccessException("role not permitted");
    }

    private static String t(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static String need(String s, String name, int max) {
        String v = t(s);
        if (v == null) throw new DocumentStoreException(Kind.INVALID, name + " is required");
        if (v.length() > max) throw new DocumentStoreException(Kind.INVALID, name + " is too long");
        return v;
    }
    private static String opt(String s, String name, int max) {
        String v = t(s);
        if (v != null && v.length() > max) throw new DocumentStoreException(Kind.INVALID, name + " is too long");
        return v;
    }
    private static String key(String k) {
        if (k == null || k.isBlank()) throw new DocumentStoreException(Kind.INVALID, "Idempotency-Key header is required");
        if (k.length() > 120) throw new DocumentStoreException(Kind.INVALID, "Idempotency-Key is too long");
        return k;
    }
    private static LocalDate day(String s) {
        try { return s == null || s.isBlank() ? null : LocalDate.parse(s.trim()); } catch (java.time.format.DateTimeParseException e) { throw new DocumentStoreException(Kind.INVALID, "dates must be YYYY-MM-DD"); }
    }
    private static void facility(TenantContext ctx, String f) {
        if (f != null && !ctx.canAccessFacility(f)) throw new DocumentStoreException(Kind.FACILITY_FORBIDDEN, "facility not permitted");
    }

    public Decision decide(TenantContext ctx, String idemKey, String facilityId, String suggestionRef, String decision, String editedText, String reason, String signoff) {
        gate(ctx, WRITE_DECISION_ROLES);
        String k = key(idemKey);
        String fac = opt(facilityId, "facilityId", 64), ref = need(suggestionRef, "suggestionRef", 200), dec = decision == null ? null : decision.trim().toUpperCase();
        if (dec == null || !DECISIONS.contains(dec)) throw new DocumentStoreException(Kind.INVALID, "decision must be ACCEPT, EDIT or REJECT");
        String edited = opt(editedText, "editedText", 4000), why = opt(reason, "reason", 1000), sign = need(signoff, "signoffReference", 300);
        if (dec.equals("EDIT") && edited == null) throw new DocumentStoreException(Kind.INVALID, "editedText is required for EDIT");
        if (!dec.equals("EDIT") && edited != null) throw new DocumentStoreException(Kind.INVALID, "editedText is only allowed for EDIT");
        if (dec.equals("REJECT") && why == null) throw new DocumentStoreException(Kind.INVALID, "reason is required for REJECT");
        facility(ctx, fac);
        String hash = IdempotencyKeys.sha256("decision|" + fac + "|" + ref + "|" + dec + "|" + edited + "|" + why + "|" + sign);
        return tx.execute(ctx, () -> {
            var prior = store.findDecisionByKey(ctx.tenantId(), k);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new DocumentStoreException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return prior.get();
            }
            Decision d = new Decision(UUID.randomUUID(), fac, ref, dec, edited, why, sign, ctx.actorId(), Instant.now(), hash);
            store.insert(ctx.tenantId(), k, d);
            audit.record(ctx, fac, "UPDATE_SYSTEM_CONFIG", d.id().toString(), "AI suggestion " + dec + "; sign-off reference " + sign);
            return d;
        });
    }

    public Monitoring monitor(TenantContext ctx, String idemKey, String facilityId, String modelName, String modelVersion, String metricName, BigDecimal value, Integer sampleSize,
                              String periodStart, String periodEnd, String notes) {
        gate(ctx, MONITOR_ROLES);
        String k = key(idemKey);
        String fac = opt(facilityId, "facilityId", 64), model = need(modelName, "modelName", 120), ver = opt(modelVersion, "modelVersion", 60), metric = need(metricName, "metricName", 80), n = opt(notes, "notes", 1000);
        if (value == null) throw new DocumentStoreException(Kind.INVALID, "metricValue is required");
        if (value.abs().compareTo(new BigDecimal("999999999999")) > 0) throw new DocumentStoreException(Kind.INVALID, "metricValue out of range");
        if (sampleSize != null && sampleSize < 0) throw new DocumentStoreException(Kind.INVALID, "sampleSize must not be negative");
        LocalDate from = day(periodStart), to = day(periodEnd);
        if (from == null || to == null || to.isBefore(from)) throw new DocumentStoreException(Kind.INVALID, "periodStart and periodEnd are required and periodEnd must not precede periodStart");
        facility(ctx, fac);
        String hash = IdempotencyKeys.sha256("monitor|" + fac + "|" + model + "|" + ver + "|" + metric + "|" + value.stripTrailingZeros().toPlainString() + "|" + sampleSize + "|" + from + "|" + to + "|" + n);
        return tx.execute(ctx, () -> {
            var prior = store.findMonitoringByKey(ctx.tenantId(), k);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new DocumentStoreException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return prior.get();
            }
            Monitoring m = new Monitoring(UUID.randomUUID(), fac, model, ver, metric, value, sampleSize, from, to, n, ctx.actorId(), Instant.now(), hash);
            store.insert(ctx.tenantId(), k, m);
            audit.record(ctx, fac, "UPDATE_SYSTEM_CONFIG", m.id().toString(), "AI model monitoring metric " + metric + " recorded for " + model);
            return m;
        });
    }

    public Page<Decision> listDecisions(TenantContext ctx, String suggestionRef, String cursor, int limit) {
        gate(ctx, READ_ROLES);
        var p = tx.execute(ctx, () -> store.listDecisions(ctx.tenantId(), t(suggestionRef), t(cursor), Math.max(1, Math.min(limit, 200))));
        return new Page<>(p.items().stream().filter(d -> d.facilityId() == null || ctx.canAccessFacility(d.facilityId())).toList(), p.nextCursor());
    }

    public Decision getDecision(TenantContext ctx, UUID id) {
        gate(ctx, READ_ROLES);
        return tx.execute(ctx, () -> store.findDecision(ctx.tenantId(), id)).filter(d -> d.facilityId() == null || ctx.canAccessFacility(d.facilityId()))
                .orElseThrow(() -> new DocumentStoreException(Kind.NOT_FOUND, "AI decision not found"));
    }

    public Page<Monitoring> listMonitoring(TenantContext ctx, String cursor, int limit) {
        gate(ctx, READ_ROLES);
        var p = tx.execute(ctx, () -> store.listMonitoring(ctx.tenantId(), t(cursor), Math.max(1, Math.min(limit, 200))));
        return new Page<>(p.items().stream().filter(m -> m.facilityId() == null || ctx.canAccessFacility(m.facilityId())).toList(), p.nextCursor());
    }
}
