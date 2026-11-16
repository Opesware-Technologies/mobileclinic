package com.opeshealth.orders_medication.application;

import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.domain.DosingSuggestions;
import com.opeshealth.orders_medication.domain.DosingSuggestions.Regimen;
import com.opeshealth.orders_medication.domain.PediatricDose;
import com.opeshealth.orders_medication.domain.PrescribingGuard;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.ClinicalGates;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.ClinicalGate;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Weight-based dosing suggestions (BR-008) and the paediatric dose arithmetic (BR-009), behind the per-tenant gates {@code dosing_suggestions} and
 * {@code paediatric_auto_dose} (default OFF, FEATURE_NOT_ENABLED). The regimen comes from the clinic's mapping of a DRUG IDENTIFIER (empty by default: a drug with no
 * mapping is refused as NOT_CONFIGURED, never guessed from its name). The weight is always the measured weight. Both results carry the clinician-review notice and
 * the guard status NOT_CONFIGURED: this is not a safety guard.
 */
public class DosingService {
    public static final Set<String> USE_ROLES = Set.of("admin", "clinician");
    public static final Set<String> MAP_ROLES = Set.of("admin");
    public static final String NOTICE = "Clinician review required. This is a suggestion, not a prescription or an order. No prescribing safety guard is active.";

    public record MapEntry(String drugId, Regimen regimen, String signoffReference, String updatedBy, Instant updatedAt, long version) {}
    public record MapPage(List<MapEntry> items, String nextCursor) {}

    public interface MapRepository {
        Optional<MapEntry> find(String tenantId, String drugId);
        MapPage list(String tenantId, String cursor, int limit);
        boolean save(String tenantId, MapEntry next, long expectedVersion);
    }

    public record SuggestInput(String drugId, Double weightKg, Integer ageYears, String form, String unit, String freqTds, String contraindicatedChild) {}
    public record SuggestionResult(DosingSuggestions.Suggestion suggestion, Regimen regimen, boolean pediatric, String guard, String notice, int policyVersion, String policyLabel) {}
    public record DoseResult(PediatricDose.Result dose, String guard, String notice) {}

    private final TenantScopedTransactions tx;
    private final MapRepository map;
    private final Clock clock;
    private ClinicalGates gates = ClinicalGates.ALL_OFF;
    private AuditRecorder audit = AuditRecorder.NONE;
    private com.opeshealth.platform.application.RulePolicies policies = com.opeshealth.platform.application.RulePolicies.LEGACY;

    public DosingService(TenantScopedTransactions tx, MapRepository map, Clock clock) { this.tx = tx; this.map = map; this.clock = clock; }

    public DosingService withGates(ClinicalGates gates) { this.gates = java.util.Objects.requireNonNull(gates, "gates"); return this; }
    public DosingService withRulePolicies(com.opeshealth.platform.application.RulePolicies policies) { this.policies = java.util.Objects.requireNonNull(policies, "policies"); return this; }
    public DosingService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    public SuggestionResult suggest(TenantContext ctx, SuggestInput in) {
        requireRole(ctx, USE_ROLES);
        gates.require(ctx, ClinicalGate.DOSING_SUGGESTIONS);
        double w = measuredWeight(in.weightKg());
        if (in.ageYears() == null || in.ageYears() < 0 || in.ageYears() > 150) throw new StockException(Kind.INVALID, "age in years is required (0-150); it is never assumed");
        if (blank(in.drugId()) || blank(in.form()) || blank(in.unit()) || blank(in.freqTds()) || blank(in.contraindicatedChild()))
            throw new StockException(Kind.INVALID, "drugId, form, unit, freqTds and contraindicatedChild are required");
        var rules = DosingRulePolicy.resolve(policies, ctx, Instant.now(clock));          // D1206: the tenant's approved, effective version (default = legacy-ported)
        boolean paed = DosingSuggestions.isPediatricPatient(in.ageYears(), w, rules.params());
        if (paed) gates.require(ctx, ClinicalGate.PAEDIATRIC_AUTO_DOSE);              // the paediatric regimens are BR-009 territory
        return tx.execute(ctx, () -> {
            Regimen r = map.find(ctx.tenantId(), in.drugId()).map(MapEntry::regimen).orElseThrow(() ->
                    new StockException(Kind.NOT_CONFIGURED, "no dosing regimen is configured for this drug identifier (UNSET); a clinician must prescribe by their own judgement"));
            var s = DosingSuggestions.suggest(r, in.form(), in.unit(), w, in.ageYears(), paed, new DosingSuggestions.Texts(in.freqTds(), in.contraindicatedChild()), rules.params());
            return new SuggestionResult(s, r, paed, PrescribingGuard.Outcome.NOT_CONFIGURED.name(), NOTICE, rules.versionNo(), rules.label());
        });
    }

    /** Weight x dose-per-kg; both numbers are supplied by the clinician for this patient and drug (no default, no estimate). */
    public DoseResult paediatricDose(TenantContext ctx, Double weightKg, Double mgPerKg, Double concentrationMgPerMl) {
        requireRole(ctx, USE_ROLES);
        gates.require(ctx, ClinicalGate.PAEDIATRIC_AUTO_DOSE);
        double w = measuredWeight(weightKg);
        if (mgPerKg == null || !(mgPerKg > 0) || Double.isInfinite(mgPerKg)) throw new StockException(Kind.INVALID, "mgPerKg is required and must be a positive number chosen by the prescriber");
        if (concentrationMgPerMl != null && (!(concentrationMgPerMl > 0) || Double.isInfinite(concentrationMgPerMl))) throw new StockException(Kind.INVALID, "concentrationMgPerMl must be a positive number");
        return new DoseResult(PediatricDose.calculate(w, mgPerKg, concentrationMgPerMl), PrescribingGuard.Outcome.NOT_CONFIGURED.name(), NOTICE);
    }

    public MapPage list(TenantContext ctx, String cursor, int limit) {
        requireRole(ctx, USE_ROLES);
        return tx.execute(ctx, () -> map.list(ctx.tenantId(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    public MapEntry put(TenantContext ctx, String drugId, Regimen regimen, String signoffReference, long ifMatch) {
        requireRole(ctx, MAP_ROLES);
        if (blank(drugId) || drugId.length() > 120 || regimen == null || blank(signoffReference) || signoffReference.length() > 300)
            throw new StockException(Kind.INVALID, "drugId, regimen and a sign-off reference are required");
        return tx.execute(ctx, () -> {
            long have = map.find(ctx.tenantId(), drugId).map(MapEntry::version).orElse(0L);
            if (have != ifMatch) throw new StockException(Kind.VERSION_CONFLICT, "the mapping was changed by someone else (version " + have + ")");
            MapEntry next = new MapEntry(drugId, regimen, signoffReference.trim(), ctx.actorId(), Instant.now(clock).truncatedTo(ChronoUnit.MICROS), have + 1);
            if (!map.save(ctx.tenantId(), next, have)) throw new StockException(Kind.VERSION_CONFLICT, "the mapping was changed by someone else");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", drugId, "Dosing regimen mapping for drug " + drugId + " set to " + regimen + "; sign-off reference " + next.signoffReference());
            return next;
        });
    }

    private static double measuredWeight(Double w) {
        if (w == null || w.isNaN() || w.isInfinite() || w <= 0 || w > 500) throw new StockException(Kind.INVALID, "the measured weight in kg is required (>0); it is never estimated from age or sex");
        return w;
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new StockException(Kind.FORBIDDEN, "role not permitted");
    }
}
