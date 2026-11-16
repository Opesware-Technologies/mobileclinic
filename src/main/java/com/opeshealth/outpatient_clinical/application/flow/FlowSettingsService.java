package com.opeshealth.outpatient_clinical.application.flow;

import static com.opeshealth.outpatient_clinical.application.flow.FlowSupport.*;

import com.opeshealth.outpatient_clinical.domain.flow.FlowSetting;
import com.opeshealth.outpatient_clinical.domain.flow.FlowSetting.Key;
import com.opeshealth.outpatient_clinical.domain.flow.FlowSetting.Scope;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/** Versioned, audited clinic settings for modules 2, 3 and 7 (D1300). Admin only; every key is UNSET until a decision reference is recorded. */
public class FlowSettingsService {
    public record Item(Key key, String value, String decisionReference, String updatedBy, Instant updatedAt, long version) {}

    private final TenantScopedTransactions tx;
    private final FlowSettingsRepository repo;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public FlowSettingsService(TenantScopedTransactions tx, FlowSettingsRepository repo, Clock clock) { this.tx = tx; this.repo = repo; this.clock = clock; }

    public FlowSettingsService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    /** Inside a caller's transaction: the stored value, or empty = UNSET. */
    Optional<String> value(String tenantId, Key key) { return repo.find(tenantId, key).map(FlowSetting::value); }

    Optional<Integer> intValue(String tenantId, Key key) { return value(tenantId, key).map(Integer::parseInt); }

    /** Role check on its own, so a controller can refuse before it parses path or body. */
    public void authorizeConfig(TenantContext ctx) { requireRole(ctx, CONFIG_ROLES); }

    public List<Item> list(TenantContext ctx, Scope scope, java.util.Set<String> readRoles) {
        requireRole(ctx, readRoles);
        return tx.execute(ctx, () -> {
            var stored = repo.all(ctx.tenantId());
            return Arrays.stream(Key.values()).filter(k -> k.scope() == scope).map(k -> stored.stream().filter(s -> s.key() == k).findFirst()
                    .map(s -> new Item(k, s.value(), s.decisionReference(), s.updatedBy(), s.updatedAt(), s.version())).orElse(new Item(k, null, null, null, null, 0))).toList();
        });
    }

    public Item put(TenantContext ctx, Scope scope, Key key, String value, String decisionReference, long ifMatch) {
        requireRole(ctx, CONFIG_ROLES);
        if (key == null || key.scope() != scope) throw new Failure(Failure.Kind.NOT_FOUND, "unknown setting");
        String v;
        try { v = key.normalise(value); } catch (IllegalArgumentException e) { throw invalid(e.getMessage()); }
        String ref = required(decisionReference, 300, "decisionReference");
        return tx.execute(ctx, () -> {
            long have = repo.find(ctx.tenantId(), key).map(FlowSetting::version).orElse(0L);
            checkVersion(have, ifMatch);
            FlowSetting next = new FlowSetting(key, v, ref, ctx.actorId(), micros(Instant.now(clock)), have + 1);
            if (!repo.save(ctx.tenantId(), next, have)) throw new Failure(Failure.Kind.VERSION_CONFLICT, "setting changed concurrently");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", key.db(), "Flow setting " + key.db() + " set to " + v + " (version " + next.version() + "); decision reference " + ref);
            return new Item(key, v, ref, next.updatedBy(), next.updatedAt(), next.version());
        });
    }
}
