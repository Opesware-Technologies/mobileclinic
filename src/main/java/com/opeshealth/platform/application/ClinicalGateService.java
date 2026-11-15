package com.opeshealth.platform.application;

import com.opeshealth.platform.domain.ClinicalGate;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Reads and changes the per-tenant clinical gates (W1). Turning a gate ON needs platform_admin or a clinic admin plus a sign-off reference and a policy version
 * (free text, required). Every change (ON or OFF) is audited and kept in an append-only history. Role is checked BEFORE the body is validated.
 */
public class ClinicalGateService implements ClinicalGates {
    public static final Set<String> CHANGE_ROLES = Set.of("admin", "platform_admin");
    public static final Set<String> READ_ROLES = Set.of("admin", "platform_admin", "saas_admin", "clinician");

    public record State(ClinicalGate gate, boolean enabled, String signoffReference, String policyVersion, String changedBy, Instant changedAt, long version) {}

    public record Change(String id, ClinicalGate gate, boolean fromEnabled, boolean toEnabled, String signoffReference, String policyVersion, String changedBy, Instant changedAt) {}

    public record Page<T>(List<T> items, String nextCursor) {}

    /** Persistence port (tenant-scoped by RLS). */
    public interface Store {
        java.util.Optional<State> find(String tenantId, ClinicalGate gate);
        List<State> all(String tenantId);
        /** Insert (expectedVersion 0) or update when the stored version equals expectedVersion; false = version conflict. */
        boolean save(String tenantId, State next, long expectedVersion);
        void appendHistory(String tenantId, Change change);
        Page<Change> history(String tenantId, String cursor, int limit);
    }

    public static class GateException extends RuntimeException {
        public enum Kind { FORBIDDEN, INVALID, VERSION_CONFLICT, IDEMPOTENCY_CONFLICT }
        private final Kind kind;
        public GateException(Kind kind, String message) { super(message); this.kind = kind; }
        public Kind kind() { return kind; }
    }

    private final TenantScopedTransactions tx;
    private final Store store;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public ClinicalGateService(TenantScopedTransactions tx, Store store, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.store = store; this.idempotency = idempotency; this.clock = clock;
    }

    public ClinicalGateService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    @Override
    public boolean isOn(TenantContext ctx, ClinicalGate gate) {
        return tx.execute(ctx, () -> store.find(ctx.tenantId(), gate).map(State::enabled).orElse(false));
    }

    /** All five gates, OFF where never set. */
    public List<State> list(TenantContext ctx) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            Map<ClinicalGate, State> byGate = new java.util.EnumMap<>(ClinicalGate.class);
            for (State s : store.all(ctx.tenantId())) byGate.put(s.gate(), s);
            List<State> out = new ArrayList<>();
            for (ClinicalGate g : ClinicalGate.values()) out.add(byGate.getOrDefault(g, new State(g, false, null, null, null, null, 0)));
            return out;
        });
    }

    public Page<Change> history(TenantContext ctx, String cursor, int limit) {
        requireRole(ctx, CHANGE_ROLES);
        return tx.execute(ctx, () -> store.history(ctx.tenantId(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    public State set(TenantContext ctx, ClinicalGate gate, Boolean enabledIn, String signoffReference, String policyVersion, long ifMatch, String idempotencyKey) {
        requireRole(ctx, CHANGE_ROLES);                                                       // role BEFORE body validation
        if (gate == null) throw new GateException(GateException.Kind.INVALID, "unknown clinical gate");
        if (enabledIn == null) throw new GateException(GateException.Kind.INVALID, "enabled is required");
        boolean enabled = enabledIn;
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new GateException(GateException.Kind.INVALID, "Idempotency-Key header is required");
        String ref = signoffReference == null ? null : signoffReference.trim();
        String ver = policyVersion == null ? null : policyVersion.trim();
        if (enabled && (ref == null || ref.isEmpty() || ver == null || ver.isEmpty()))
            throw new GateException(GateException.Kind.INVALID, "turning a clinical gate ON requires a sign-off reference and a policy version");
        if ((ref != null && ref.length() > 300) || (ver != null && ver.length() > 80)) throw new GateException(GateException.Kind.INVALID, "sign-off reference or policy version too long");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("gate|" + gate + "|" + enabled + "|" + ref + "|" + ver + "|" + ifMatch);
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new GateException(GateException.Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return store.find(ctx.tenantId(), gate).orElseThrow();                       // tenant-wide setting: no facility to re-check on replay
            }
            State current = store.find(ctx.tenantId(), gate).orElse(null);
            long have = current == null ? 0 : current.version();
            if (have != ifMatch) throw new GateException(GateException.Kind.VERSION_CONFLICT, "the gate was changed by someone else (version " + have + ")");
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            State next = new State(gate, enabled, ref, ver, ctx.actorId(), now, have + 1);
            if (!store.save(ctx.tenantId(), next, have)) throw new GateException(GateException.Kind.VERSION_CONFLICT, "the gate was changed by someone else");
            String id = UUID.randomUUID().toString();
            store.appendHistory(ctx.tenantId(), new Change(id, gate, current != null && current.enabled(), enabled, ref, ver, ctx.actorId(), now));
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", gate.key(), "Clinical gate " + gate.key() + " set " + (enabled ? "ON" : "OFF") + "; sign-off reference " + (ref == null ? "-" : ref)
                    + "; policy version " + (ver == null ? "-" : ver));
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, id);
            return next;
        });
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new GateException(GateException.Kind.FORBIDDEN, "role not permitted");
    }
}
