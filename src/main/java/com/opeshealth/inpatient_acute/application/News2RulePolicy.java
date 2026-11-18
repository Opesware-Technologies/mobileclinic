package com.opeshealth.inpatient_acute.application;

import com.opeshealth.inpatient_acute.domain.News2.Cmp;
import com.opeshealth.inpatient_acute.domain.News2.Params;
import com.opeshealth.inpatient_acute.domain.News2.Rule;
import com.opeshealth.platform.application.RuleFamilyDefinition;
import com.opeshealth.platform.application.RuleJson;
import com.opeshealth.platform.application.RuleJson.ParamsException;
import com.opeshealth.platform.application.RulePolicies;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The NEWS2 rule family (BR-003) as configurable, versioned data (D1205): ordered band rules per parameter, the supplemental-oxygen and not-Alert scores, the
 * single-parameter red score and the aggregate cut-offs. Adults-only and the explicit SpO2 scale choice stay in code. The SpO2 scale 2 thresholds are still
 * not supplied (UNSET): this family configures scale 1 only and scale 2 keeps returning NOT_CONFIGURED.
 */
public class News2RulePolicy implements RuleFamilyDefinition {
    public static final String FAMILY = "news2_scoring";

    @Override public String key() { return FAMILY; }
    @Override public String rule() { return "BR-003"; }
    @Override public Map<String, Object> defaults() { return toMap(Params.legacy()); }
    @Override public void validate(Map<String, Object> params) { parse(params); }

    public record Resolved(Params params, int versionNo, String label) {}

    public static Resolved resolve(RulePolicies policies, TenantContext ctx, Instant at) {
        RulePolicies.Policy p = policies.resolve(ctx, FAMILY, at);
        return new Resolved(p.isDefault() ? Params.legacy() : parse(p.params()), p.versionNo(), p.label());
    }

    public static Params parse(Map<String, Object> raw) {
        RuleJson j = RuleJson.root(raw).only("respiration", "spo2Scale1", "systolic", "pulse", "temperature", "supplementalOxygenScore", "notAlertScore", "singleParameterRedScore", "highAtLeast", "mediumAtLeast", "sepsisScreeningAtLeast");
        int high = score(j, "highAtLeast", 1, 50), medium = score(j, "mediumAtLeast", 1, 50);
        if (medium > high) throw new ParamsException("params.mediumAtLeast: must not be above highAtLeast");
        return new Params(rules(j, "respiration"), rules(j, "spo2Scale1"), rules(j, "systolic"), rules(j, "pulse"), rules(j, "temperature"), score(j, "supplementalOxygenScore", 0, 10), score(j, "notAlertScore", 0, 10),
                score(j, "singleParameterRedScore", 1, 10), high, medium, score(j, "sepsisScreeningAtLeast", 1, 50));
    }

    private static int score(RuleJson j, String key, int lo, int hi) {
        int v = j.integer(key);
        if (v < lo || v > hi) throw new ParamsException(j.path() + "." + key + ": must be between " + lo + " and " + hi);
        return v;
    }

    private static List<Rule> rules(RuleJson parent, String key) {
        List<RuleJson> list = parent.list(key);
        if (list.size() > 20) throw new ParamsException(parent.path() + "." + key + ": too many rules (max 20)");
        List<Rule> out = new ArrayList<>();
        for (RuleJson r : list) {
            r.only("cmp", "threshold", "score");
            out.add(new Rule(r.enumOf("cmp", Cmp.class), r.num("threshold"), score(r, "score", 0, 10)));
        }
        return List.copyOf(out);
    }

    public static Map<String, Object> toMap(Params p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("respiration", rules(p.respiration())); m.put("spo2Scale1", rules(p.spo2Scale1())); m.put("systolic", rules(p.systolic())); m.put("pulse", rules(p.pulse())); m.put("temperature", rules(p.temperature()));
        m.put("supplementalOxygenScore", p.supplementalOxygenScore()); m.put("notAlertScore", p.notAlertScore()); m.put("singleParameterRedScore", p.singleParameterRedScore());
        m.put("highAtLeast", p.highAtLeast()); m.put("mediumAtLeast", p.mediumAtLeast()); m.put("sepsisScreeningAtLeast", p.sepsisScreeningAtLeast());
        return m;
    }

    private static List<Object> rules(List<Rule> rules) {
        List<Object> out = new ArrayList<>();
        for (Rule r : rules) out.add(RuleJson.map("cmp", r.cmp().name(), "threshold", RuleJson.n(r.threshold()), "score", r.score()));
        return out;
    }

}
