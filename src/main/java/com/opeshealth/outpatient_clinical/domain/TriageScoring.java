package com.opeshealth.outpatient_clinical.domain;

import static com.opeshealth.outpatient_clinical.domain.JsNumber.str;
import static com.opeshealth.outpatient_clinical.domain.Vitals.has;

import java.util.ArrayList;
import java.util.List;

/**
 * Automated triage score (checklist 5/20; BR-001). EXACT port of {@code offlineDb.calculateAutomatedTriageScore}
 * (src/db/offlineSqlEngine.ts:1746-1925), verified against thousands of golden vectors generated from the TypeScript code
 * (ClinicalRulesParityTest). No threshold, weight or text has been changed. CLINICAL-RISK: owner clinical review pending.
 *
 * <p>W1 defect fixes (D1005, D1006): the emergency override reads coded conditions, not English trigger text; a recorded 0 is a recorded value (only null/NaN mean
 * "not recorded"). Known quirks kept on purpose (docs/CLINICAL_REVIEW_TODO.md): age is not used (no paediatric ranges); a pain score of 0..10 is not validated here.
 * Presentation (CSS classes) is deliberately NOT part of this domain result: the frontend derives it from {@link Acuity}.
 */
public final class TriageScoring {
    private TriageScoring() {}

    public enum Acuity { EMERGENCY, URGENT, ROUTINE;
        public String db() { return name().toLowerCase(); }
    }

    /** Coded critical conditions. The emergency override reads THESE codes, never the English text of a trigger (W1 defect fix, D1005). */
    public enum Condition { CRITICAL_HYPOXEMIA, HYPERTENSIVE_CRISIS, CIRCULATORY_SHOCK, HYPERPYREXIA, HYPERGLYCEMIC_CRISIS }

    public record Result(int score, Acuity acuity, String label, List<String> triggers, String rationale, String recommendedAction, List<Condition> conditions) {
        public Result(int score, Acuity acuity, String label, List<String> triggers, String rationale, String recommendedAction) {
            this(score, acuity, label, triggers, rationale, recommendedAction, List.of());
        }
    }

    /** Comparison used by a band rule. */
    public enum Cmp { GE, GT, LE, LT;
        boolean test(double v, double t) { return switch (this) { case GE -> v >= t; case GT -> v > t; case LE -> v <= t; case LT -> v < t; }; }
    }

    /** One band: when the value satisfies {@code cmp threshold} it adds {@code points}, optionally raises a coded critical {@code condition}, and adds {@code text} ({v} = the value). */
    public record Rule(Cmp cmp, double threshold, int points, Condition condition, String text) {}

    /** The texts of one acuity outcome. */
    public record Outcome(String label, String rationale, String action) {}

    /** Result when no vitals were recorded: pain at or above {@code painAtLeast} is urgent (score {@code urgentScore}), anything else routine (score {@code routineScore}). */
    public record NoVitals(int painAtLeast, int urgentScore, String urgentLabel, String urgentTrigger, String urgentRationale, String urgentAction,
                           int routineScore, String routineLabel, String routineTrigger, String routineRationale, String routineAction) {}

    /**
     * Everything configurable in the triage score (BR-001). Each vital has an ORDERED list of rules and the FIRST match wins (the else-if chain of the TypeScript);
     * pain is the same shape. {@code emergencyScoreAtLeast} / {@code urgentScoreAtLeast} are the aggregate cut-offs. NOT configurable (a safety invariant in code): any
     * coded critical condition forces EMERGENCY, whatever the score.
     */
    public record Params(List<Rule> systolicBp, List<Rule> heartRate, List<Rule> spO2, List<Rule> temperature, List<Rule> glucose, List<Rule> respiratoryRate, List<Rule> pain,
                         int emergencyScoreAtLeast, int urgentScoreAtLeast, Outcome emergency, String emergencyEmptyTrigger, Outcome urgent, Outcome routine, String routineTrigger, NoVitals noVitals) {

        /** The legacy-ported default (version 0, "legacy-ported, owner-provisional"): every number and text is exactly the TypeScript value. */
        public static Params legacy() {
            return LEGACY;
        }
    }

    private static Rule r(Cmp c, double t, int p, Condition k, String text) { return new Rule(c, t, p, k, text); }

    private static final Params LEGACY = new Params(
            List.of(r(Cmp.GE, 200, 4, Condition.HYPERTENSIVE_CRISIS, "Hypertensive Urgency/Crisis: SBP {v} mmHg (≥200)"), r(Cmp.GE, 170, 3, null, "Severe Hypertension: SBP {v} mmHg (≥170)"),
                    r(Cmp.GE, 145, 1, null, "Stage 1-2 Hypertension: SBP {v} mmHg (≥145)"), r(Cmp.LT, 80, 4, Condition.CIRCULATORY_SHOCK, "Circulatory Shock / Severe Hypotension: SBP {v} mmHg (<80)"),
                    r(Cmp.LT, 90, 2, null, "Hypotension: SBP {v} mmHg (<90)")),
            List.of(r(Cmp.GE, 135, 3, null, "Severe Tachycardia: HR {v} bpm (≥135)"), r(Cmp.GE, 115, 2, null, "Marked Tachycardia: HR {v} bpm (≥115)"), r(Cmp.GE, 100, 1, null, "Mild Tachycardia: HR {v} bpm (≥100)"),
                    r(Cmp.LT, 45, 3, null, "Severe Bradycardia: HR {v} bpm (<45)"), r(Cmp.LT, 55, 1, null, "Bradycardia: HR {v} bpm (<55)")),
            List.of(r(Cmp.LT, 90, 4, Condition.CRITICAL_HYPOXEMIA, "Critical Hypoxemia: SpO2 {v}% (<90%)"), r(Cmp.LE, 93, 2, null, "Moderate Hypoxemia: SpO2 {v}% (90-93%)"),
                    r(Cmp.LE, 95, 1, null, "Sub-optimal Oxygenation: SpO2 {v}% (94-95%)")),
            List.of(r(Cmp.GE, 39.5, 3, Condition.HYPERPYREXIA, "Hyperpyrexia: Temp {v}°C (≥39.5°C)"), r(Cmp.GE, 38.5, 2, null, "High Fever / Sepsis Risk: Temp {v}°C (≥38.5°C)"),
                    r(Cmp.GE, 37.8, 1, null, "Low-Grade Pyrexia: Temp {v}°C (≥37.8°C)"), r(Cmp.LT, 35.0, 3, null, "Hypothermia: Temp {v}°C (<35.0°C)")),
            List.of(r(Cmp.LT, 50, 4, null, "Severe Hypoglycemia: Glucose {v} mg/dL (<50)"), r(Cmp.GE, 350, 3, Condition.HYPERGLYCEMIC_CRISIS, "Hyperglycemic Crisis: Glucose {v} mg/dL (≥350)"),
                    r(Cmp.GE, 220, 2, null, "Marked Hyperglycemia: Glucose {v} mg/dL (≥220)")),
            List.of(r(Cmp.GE, 32, 3, null, "Severe Tachypnea: Resp {v} bpm (≥32)"), r(Cmp.GE, 24, 1, null, "Tachypnea: Resp {v} bpm (≥24)"), r(Cmp.LT, 9, 4, null, "Severe Bradypnea / Respiratory Failure: Resp {v} bpm (<9)")),
            List.of(r(Cmp.GE, 8, 2, null, "Intense Pain: {v}/10"), r(Cmp.GE, 5, 1, null, "Moderate Pain: {v}/10")),
            4, 2,
            new Outcome("Immediate / Red Priority", "Critical vital sign deviation indicating acute physiological decompensation or life threat.", "Immediate MD evaluation, rapid stabilization, and prepare transfer/resuscitation if required."),
            "Composite MEWS critical threshold reached",
            new Outcome("Urgent / Yellow Priority", "Abnormal vital signs present requiring expedited clinical review within 30-45 minutes.", "Prioritize in consultation queue and monitor vital signs every 30 minutes."),
            new Outcome("Routine / Green Priority", "Stable physiological baseline suitable for standard outpatient field consultation.", "Proceed through standard mobile clinic intake and nurse pre-consultation."),
            "Vital signs within normal physiological limits",
            new NoVitals(8, 4, "Urgent Priority", "Severe Pain Score: {v}/10", "Severe acute discomfort with unassessed vital signs. Immediate clinical review warranted.", "Expedite pre-consultation intake and prioritize pain management.",
                    1, "Routine Consultation", "Awaiting vital sign entry", "Standard outpatient presentation with no acute distress reported.", "Proceed through standard mobile clinic triage workflow."));

    /** The legacy-ported default policy. Production code passes the tenant's policy explicitly ({@link #score(Vitals, int, Params)}). */
    public static Result score(Vitals vitals, int painScore) { return score(vitals, painScore, LEGACY); }

    private static final class Acc { int score; final List<String> triggers = new ArrayList<>(); final List<Condition> conditions = new ArrayList<>(); }

    private static void apply(List<Rule> rules, double v, Acc a) {
        for (Rule rule : rules) {
            if (rule.cmp().test(v, rule.threshold())) {
                a.score += rule.points();
                if (rule.condition() != null) a.conditions.add(rule.condition());
                a.triggers.add(rule.text().replace("{v}", str(v)));
                return;
            }
        }
    }

    public static Result score(Vitals vitals, int painScore, Params p) {
        if (vitals == null) {
            NoVitals n = p.noVitals();
            if (painScore >= n.painAtLeast()) {
                return new Result(n.urgentScore(), Acuity.URGENT, n.urgentLabel(), List.of(n.urgentTrigger().replace("{v}", String.valueOf(painScore))), n.urgentRationale(), n.urgentAction());
            }
            return new Result(n.routineScore(), Acuity.ROUTINE, n.routineLabel(), List.of(n.routineTrigger()), n.routineRationale(), n.routineAction());
        }
        Acc a = new Acc();
        if (has(vitals.systolicBp())) apply(p.systolicBp(), vitals.systolicBp(), a);
        if (has(vitals.heartRate())) apply(p.heartRate(), vitals.heartRate(), a);
        if (has(vitals.spO2Percent())) apply(p.spO2(), vitals.spO2Percent(), a);
        if (has(vitals.temperatureC())) apply(p.temperature(), vitals.temperatureC(), a);
        if (has(vitals.bloodGlucoseMgDl())) apply(p.glucose(), vitals.bloodGlucoseMgDl(), a);
        if (has(vitals.respiratoryRate())) apply(p.respiratoryRate(), vitals.respiratoryRate(), a);
        apply(p.pain(), painScore, a);

        boolean overrideEmergency = !a.conditions.isEmpty();                                   // safety invariant, in code: a coded critical condition is always an emergency
        if (a.score >= p.emergencyScoreAtLeast() || overrideEmergency) {
            Outcome o = p.emergency();
            return new Result(a.score, Acuity.EMERGENCY, o.label(), a.triggers.isEmpty() ? List.of(p.emergencyEmptyTrigger()) : List.copyOf(a.triggers), o.rationale(), o.action(), List.copyOf(a.conditions));
        }
        if (a.score >= p.urgentScoreAtLeast() || !a.triggers.isEmpty()) {
            Outcome o = p.urgent();
            return new Result(a.score, Acuity.URGENT, o.label(), List.copyOf(a.triggers), o.rationale(), o.action());
        }
        Outcome o = p.routine();
        return new Result(a.score, Acuity.ROUTINE, o.label(), List.of(p.routineTrigger()), o.rationale(), o.action());
    }
}
