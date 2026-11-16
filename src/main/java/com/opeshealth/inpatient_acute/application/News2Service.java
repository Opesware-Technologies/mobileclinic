package com.opeshealth.inpatient_acute.application;

import com.opeshealth.inpatient_acute.application.InpatientException.Kind;
import com.opeshealth.inpatient_acute.domain.News2;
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
 * NEWS2 scoring (BR-003) behind the per-tenant gate {@code news2_scoring} (default OFF => FEATURE_NOT_ENABLED). Adults only (16 years and over; owner baseline item 3), pregnancy excluded (the pregnancy status must be RECORDED by the caller from the patient record, it is never inferred from sex, age or anything else; missing = refused); the SpO2 scale is chosen
 * explicitly by the clinician. The published single-parameter red-score trigger (any single parameter scoring 3) is reported. Which responder is called and how fast per
 * trigger is clinic data (UNSET until the clinical and nursing leads fill it): the result carries it only when configured, otherwise {@code responseConfigured=false}.
 */
public class News2Service {
    public static final Set<String> USE_ROLES = Set.of("admin", "clinician");
    public static final Set<String> CONFIG_ROLES = Set.of("admin");
    public static final int ADULT_AGE_YEARS = 16;
    public static final Set<String> PREGNANCY_STATUSES = Set.of("PREGNANT", "NOT_PREGNANT");
    public static final List<String> TRIGGER_CODES = List.of("LOW", "RED_SINGLE_PARAMETER", "MEDIUM", "HIGH");

    public record Level(String triggerCode, String responder, String responseTime, String signoffReference, String updatedBy, Instant updatedAt, long version) {}

    public interface LevelRepository {
        Optional<Level> find(String tenantId, String triggerCode);
        List<Level> all(String tenantId);
        boolean save(String tenantId, Level next, long expectedVersion);
    }

    public record Input(Integer ageYears, Double respiratoryRate, Double spo2Pct, String spo2Scale, Boolean onSupplementalO2, Double systolicBp, Double heartRate, Double temperatureCelsius, String avpu, String pregnancyStatus) {}

    /** {@code response} is null when the clinic has not configured that trigger (UNSET). */
    public record Evaluation(News2.Detailed detail, String triggerCode, Level response, boolean responseConfigured, String notice, int policyVersion, String policyLabel) {}

    public static final String NOTICE = "Clinician review required. NEWS2 is a decision-support score, not an order.";

    private final TenantScopedTransactions tx;
    private final LevelRepository levels;
    private final Clock clock;
    private ClinicalGates gates = ClinicalGates.ALL_OFF;
    private AuditRecorder audit = AuditRecorder.NONE;
    private com.opeshealth.platform.application.RulePolicies policies = com.opeshealth.platform.application.RulePolicies.LEGACY;

    public News2Service(TenantScopedTransactions tx, LevelRepository levels, Clock clock) { this.tx = tx; this.levels = levels; this.clock = clock; }

    public News2Service withGates(ClinicalGates gates) { this.gates = java.util.Objects.requireNonNull(gates, "gates"); return this; }
    public News2Service withRulePolicies(com.opeshealth.platform.application.RulePolicies policies) { this.policies = java.util.Objects.requireNonNull(policies, "policies"); return this; }
    public News2Service withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    public Evaluation evaluate(TenantContext ctx, Input in) {
        requireRole(ctx, USE_ROLES);
        gates.require(ctx, ClinicalGate.NEWS2_SCORING);
        if (in.ageYears() == null || in.ageYears() < 0 || in.ageYears() > 150) throw new InpatientException(Kind.INVALID, "age in years is required");
        if (in.ageYears() < ADULT_AGE_YEARS) throw new InpatientException(Kind.INVALID, "NEWS2 is for adults (16 years and over) only; it is not used for children");
        if (in.pregnancyStatus() == null || !PREGNANCY_STATUSES.contains(in.pregnancyStatus()))
            throw new InpatientException(Kind.INVALID, "pregnancyStatus (PREGNANT or NOT_PREGNANT) must be supplied from the recorded patient data; it is never inferred, so NEWS2 is refused without it");
        if ("PREGNANT".equals(in.pregnancyStatus())) throw new InpatientException(Kind.INVALID, "NEWS2 is not validated in pregnancy and is not used for pregnant patients; use the obstetric early-warning process");
        News2.SpO2Scale scale;
        try {
            scale = in.spo2Scale() == null ? null : News2.SpO2Scale.valueOf(in.spo2Scale());
        } catch (IllegalArgumentException e) {
            scale = null;
        }
        if (scale == null) throw new InpatientException(Kind.INVALID, "spo2Scale (SCALE_1 or SCALE_2) must be chosen explicitly by the clinician");
        News2.Avpu avpu;
        try {
            avpu = in.avpu() == null ? null : News2.Avpu.valueOf(in.avpu());
        } catch (IllegalArgumentException e) {
            avpu = null;
        }
        if (avpu == null || in.onSupplementalO2() == null) throw new InpatientException(Kind.INVALID, "avpu (A, V, P, U) and onSupplementalO2 are required");
        for (Double d : new Double[] {in.respiratoryRate(), in.spo2Pct(), in.systolicBp(), in.heartRate(), in.temperatureCelsius()})
            if (d == null || d.isNaN() || d.isInfinite() || d < 0) throw new InpatientException(Kind.INVALID, "every NEWS2 parameter must be recorded (a missing value is never assumed normal)");
        var rules = News2RulePolicy.resolve(policies, ctx, Instant.now(clock));          // D1205: the tenant's approved, effective version (default = legacy-ported)
        News2.Detailed detail;
        try {
            detail = News2.evaluate(new News2.Input(in.respiratoryRate(), in.spo2Pct(), in.onSupplementalO2(), in.systolicBp(), in.heartRate(), in.temperatureCelsius(), avpu), scale, rules.params());
        } catch (News2.ScaleNotConfiguredException e) {
            throw new InpatientException(Kind.NOT_CONFIGURED, e.getMessage());
        }
        String trigger = detail.riskLevel() == News2.Risk.HIGH ? "HIGH" : detail.riskLevel() == News2.Risk.MEDIUM ? "MEDIUM" : detail.singleParameterRed() ? "RED_SINGLE_PARAMETER" : "LOW";
        Level response = tx.execute(ctx, () -> levels.find(ctx.tenantId(), trigger).orElse(null));
        return new Evaluation(detail, trigger, response, response != null, NOTICE, rules.versionNo(), rules.label());
    }

    public List<Level> levels(TenantContext ctx) {
        requireRole(ctx, USE_ROLES);
        return tx.execute(ctx, () -> levels.all(ctx.tenantId()));
    }

    public Level putLevel(TenantContext ctx, String triggerCode, String responder, String responseTime, String signoffReference, long ifMatch) {
        requireRole(ctx, CONFIG_ROLES);
        if (!TRIGGER_CODES.contains(triggerCode)) throw new InpatientException(Kind.INVALID, "triggerCode must be one of " + TRIGGER_CODES);
        if (blank(responder) || blank(responseTime) || blank(signoffReference) || responder.length() > 200 || responseTime.length() > 200 || signoffReference.length() > 300)
            throw new InpatientException(Kind.INVALID, "responder, responseTime and a sign-off reference are required");
        return tx.execute(ctx, () -> {
            long have = levels.find(ctx.tenantId(), triggerCode).map(Level::version).orElse(0L);
            if (have != ifMatch) throw new InpatientException(Kind.VERSION_CONFLICT, "the escalation level was changed by someone else (version " + have + ")");
            Level next = new Level(triggerCode, responder.trim(), responseTime.trim(), signoffReference.trim(), ctx.actorId(), Instant.now(clock).truncatedTo(ChronoUnit.MICROS), have + 1);
            if (!levels.save(ctx.tenantId(), next, have)) throw new InpatientException(Kind.VERSION_CONFLICT, "the escalation level was changed by someone else");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", triggerCode, "NEWS2 escalation level " + triggerCode + " configured; sign-off reference " + next.signoffReference());
            return next;
        });
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new InpatientException(Kind.FORBIDDEN, "role not permitted");
    }
}
