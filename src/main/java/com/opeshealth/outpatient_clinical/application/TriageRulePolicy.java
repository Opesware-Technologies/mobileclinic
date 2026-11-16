package com.opeshealth.outpatient_clinical.application;

import com.opeshealth.outpatient_clinical.domain.TriageScoring;
import com.opeshealth.outpatient_clinical.domain.TriageScoring.Cmp;
import com.opeshealth.outpatient_clinical.domain.TriageScoring.Condition;
import com.opeshealth.outpatient_clinical.domain.TriageScoring.NoVitals;
import com.opeshealth.outpatient_clinical.domain.TriageScoring.Outcome;
import com.opeshealth.outpatient_clinical.domain.TriageScoring.Params;
import com.opeshealth.outpatient_clinical.domain.TriageScoring.Rule;
import com.opeshealth.platform.application.RuleFamilyDefinition;
import com.opeshealth.platform.application.RuleJson;
import com.opeshealth.platform.application.RuleJson.ParamsException;
import com.opeshealth.platform.application.RulePolicies;
import com.opeshealth.platform.domain.TenantContext;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The triage score rule family (BR-001) as configurable, versioned data (D1200-D1203). The default is {@link Params#legacy()}; a tenant's approved version replaces the
 * thresholds, weights, cut-offs and texts. The coded-condition emergency override stays in {@link TriageScoring} (a safety invariant).
 */
public class TriageRulePolicy implements RuleFamilyDefinition {
    public static final String FAMILY = "triage_scoring";

    @Override public String key() { return FAMILY; }
    @Override public String rule() { return "BR-001"; }
    @Override public Map<String, Object> defaults() { return toMap(Params.legacy()); }
    @Override public void validate(Map<String, Object> params) { parse(params); }

    /** The parameters in force for the tenant and the policy label to report; falls back to the legacy-ported default. */
    public static Resolved resolve(RulePolicies policies, TenantContext ctx) { return resolve(policies, ctx, java.time.Instant.now()); }

    /** The parameters that were in force at {@code at} (history is retained, so any past result can be reproduced). */
    public static Resolved resolve(RulePolicies policies, TenantContext ctx, java.time.Instant at) {
        RulePolicies.Policy p = policies.resolve(ctx, FAMILY, at);
        return new Resolved(p.isDefault() ? Params.legacy() : parse(p.params()), p.versionNo(), p.label());
    }

    public record Resolved(Params params, int versionNo, String label) {}

    // ---- parse --------------------------------------------------------------------------------------------------------------------------------------------------
    public static Params parse(Map<String, Object> raw) {
        RuleJson j = RuleJson.root(raw).only("systolicBp", "heartRate", "spO2", "temperature", "glucose", "respiratoryRate", "pain", "emergencyScoreAtLeast", "urgentScoreAtLeast",
                "emergency", "emergencyEmptyTrigger", "urgent", "routine", "routineTrigger", "noVitals");
        int emergency = j.integer("emergencyScoreAtLeast"), urgent = j.integer("urgentScoreAtLeast");
        if (urgent < 1 || emergency < urgent || emergency > 100) throw new ParamsException("params: urgentScoreAtLeast must be at least 1 and not above emergencyScoreAtLeast (max 100)");
        Params p = new Params(rules(j, "systolicBp", false), rules(j, "heartRate", false), rules(j, "spO2", false), rules(j, "temperature", false), rules(j, "glucose", false), rules(j, "respiratoryRate", false),
                rules(j, "pain", true), emergency, urgent, outcome(j.obj("emergency")), text(j, "emergencyEmptyTrigger"), outcome(j.obj("urgent")), outcome(j.obj("routine")), text(j, "routineTrigger"), noVitals(j.obj("noVitals")));
        return p;
    }

    private static String text(RuleJson j, String key) {
        String s = j.str(key);
        if (s.isBlank()) throw new ParamsException(j.path() + "." + key + ": must not be empty");
        return s;
    }

    private static Outcome outcome(RuleJson j) {
        j.only("label", "rationale", "action");
        return new Outcome(text(j, "label"), text(j, "rationale"), text(j, "action"));
    }

    private static NoVitals noVitals(RuleJson j) {
        j.only("painAtLeast", "urgentScore", "urgentLabel", "urgentTrigger", "urgentRationale", "urgentAction", "routineScore", "routineLabel", "routineTrigger", "routineRationale", "routineAction");
        int pain = j.integer("painAtLeast");
        if (pain < 0 || pain > 10) throw new ParamsException(j.path() + ".painAtLeast: must be 0-10");
        return new NoVitals(pain, score(j, "urgentScore"), text(j, "urgentLabel"), text(j, "urgentTrigger"), text(j, "urgentRationale"), text(j, "urgentAction"),
                score(j, "routineScore"), text(j, "routineLabel"), text(j, "routineTrigger"), text(j, "routineRationale"), text(j, "routineAction"));
    }

    private static int score(RuleJson j, String key) {
        int v = j.integer(key);
        if (v < 0 || v > 100) throw new ParamsException(j.path() + "." + key + ": must be 0-100");
        return v;
    }

    private static List<Rule> rules(RuleJson parent, String key, boolean pain) {
        List<Rule> out = new ArrayList<>();
        List<RuleJson> list = parent.list(key);
        if (list.size() > 20) throw new ParamsException(parent.path() + "." + key + ": too many rules (max 20)");
        for (RuleJson r : list) {
            r.only("cmp", "threshold", "points", "condition", "text");
            double t = r.num("threshold");
            if (pain && (t < 0 || t > 10)) throw new ParamsException(r.path() + ".threshold: a pain score threshold must be 0-10");
            int points = r.integer("points");
            if (points < 0 || points > 20) throw new ParamsException(r.path() + ".points: must be 0-20");
            String txt = text(r, "text");
            if (!txt.contains("{v}")) throw new ParamsException(r.path() + ".text: must contain {v} (the measured value)");
            out.add(new Rule(r.enumOf("cmp", Cmp.class), t, points, r.enumOrNull("condition", Condition.class), txt));
        }
        return List.copyOf(out);
    }

    // ---- render -------------------------------------------------------------------------------------------------------------------------------------------------
    public static Map<String, Object> toMap(Params p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("systolicBp", rules(p.systolicBp())); m.put("heartRate", rules(p.heartRate())); m.put("spO2", rules(p.spO2())); m.put("temperature", rules(p.temperature()));
        m.put("glucose", rules(p.glucose())); m.put("respiratoryRate", rules(p.respiratoryRate())); m.put("pain", rules(p.pain()));
        m.put("emergencyScoreAtLeast", p.emergencyScoreAtLeast()); m.put("urgentScoreAtLeast", p.urgentScoreAtLeast());
        m.put("emergency", outcome(p.emergency())); m.put("emergencyEmptyTrigger", p.emergencyEmptyTrigger()); m.put("urgent", outcome(p.urgent())); m.put("routine", outcome(p.routine()));
        m.put("routineTrigger", p.routineTrigger());
        NoVitals n = p.noVitals();
        m.put("noVitals", RuleJson.map("painAtLeast", n.painAtLeast(), "urgentScore", n.urgentScore(), "urgentLabel", n.urgentLabel(), "urgentTrigger", n.urgentTrigger(), "urgentRationale", n.urgentRationale(),
                "urgentAction", n.urgentAction(), "routineScore", n.routineScore(), "routineLabel", n.routineLabel(), "routineTrigger", n.routineTrigger(), "routineRationale", n.routineRationale(), "routineAction", n.routineAction()));
        return m;
    }

    private static List<Object> rules(List<Rule> rules) {
        List<Object> out = new ArrayList<>();
        for (Rule r : rules) out.add(RuleJson.map("cmp", r.cmp().name(), "threshold", RuleJson.n(r.threshold()), "points", r.points(), "condition", r.condition() == null ? null : r.condition().name(), "text", r.text()));
        return out;
    }

    private static Map<String, Object> outcome(Outcome o) { return RuleJson.map("label", o.label(), "rationale", o.rationale(), "action", o.action()); }

}
