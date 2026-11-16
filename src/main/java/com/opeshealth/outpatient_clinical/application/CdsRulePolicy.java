package com.opeshealth.outpatient_clinical.application;

import com.opeshealth.outpatient_clinical.domain.ClinicalDecisionSupport.Dehydration;
import com.opeshealth.outpatient_clinical.domain.ClinicalDecisionSupport.Hypoxia;
import com.opeshealth.outpatient_clinical.domain.ClinicalDecisionSupport.Params;
import com.opeshealth.outpatient_clinical.domain.ClinicalDecisionSupport.Sepsis;
import com.opeshealth.outpatient_clinical.domain.ClinicalDecisionSupport.Single;
import com.opeshealth.outpatient_clinical.domain.ClinicalDecisionSupport.Text;
import com.opeshealth.platform.application.RuleFamilyDefinition;
import com.opeshealth.platform.application.RuleJson;
import com.opeshealth.platform.application.RuleJson.ParamsException;
import com.opeshealth.platform.application.RulePolicies;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.Map;

/**
 * The decision-support alert rule family (BR-002) as configurable, versioned data (D1204). Default = {@link Params#legacy()}. The clinician-review notice carried by every
 * alert is a safety invariant in code and is not a parameter.
 */
public class CdsRulePolicy implements RuleFamilyDefinition {
    public static final String FAMILY = "decision_support_alerts";

    @Override public String key() { return FAMILY; }
    @Override public String rule() { return "BR-002"; }
    @Override public Map<String, Object> defaults() { return toMap(Params.legacy()); }
    @Override public void validate(Map<String, Object> params) { parse(params); }

    public record Resolved(Params params, int versionNo, String label) {}

    public static Resolved resolve(RulePolicies policies, TenantContext ctx, Instant at) {
        RulePolicies.Policy p = policies.resolve(ctx, FAMILY, at);
        return new Resolved(p.isDefault() ? Params.legacy() : parse(p.params()), p.versionNo(), p.label());
    }

    public static Resolved resolve(RulePolicies policies, TenantContext ctx) { return resolve(policies, ctx, Instant.now()); }

    // ---- parse --------------------------------------------------------------------------------------------------------------------------------------------------
    public static Params parse(Map<String, Object> raw) {
        RuleJson j = RuleJson.root(raw).only("sepsis", "dehydration", "hypoxia", "hyperglycaemia", "hypertension");
        RuleJson s = j.obj("sepsis").only("tempAbove", "tempBelow", "hrAbove", "rrAbove", "sbpAtMost", "minCriteria", "qsofaSbpAtMost", "qsofaRrAtLeast", "tempText", "hrText", "rrText", "sbpText", "text");
        Sepsis sepsis = new Sepsis(vital(s, "tempAbove", 25, 45), vital(s, "tempBelow", 25, 45), vital(s, "hrAbove", 0, 300), vital(s, "rrAbove", 0, 100), vital(s, "sbpAtMost", 0, 400), count(s, "minCriteria", 1, 4),
                vital(s, "qsofaSbpAtMost", 0, 400), vital(s, "qsofaRrAtLeast", 0, 100), template(s, "tempText"), template(s, "hrText"), template(s, "rrText"), template(s, "sbpText"), text(s.obj("text"), false));
        RuleJson d = j.obj("dehydration").only("paediatricAgeBelow", "youngAgeBelow", "hrAboveYoung", "hrAboveOlder", "hypotensionBase", "hypotensionPerYear", "adultHrAbove", "adultSbpBelow", "minCriteria",
                "paediatricHrText", "paediatricSbpText", "adultHrText", "adultSbpText", "text");
        Dehydration dehydration = new Dehydration(count(d, "paediatricAgeBelow", 0, 150), count(d, "youngAgeBelow", 0, 150), vital(d, "hrAboveYoung", 0, 300), vital(d, "hrAboveOlder", 0, 300), count(d, "hypotensionBase", 0, 300),
                count(d, "hypotensionPerYear", 0, 50), vital(d, "adultHrAbove", 0, 300), vital(d, "adultSbpBelow", 0, 400), count(d, "minCriteria", 1, 2), template(d, "paediatricHrText"), template(d, "paediatricSbpText"),
                template(d, "adultHrText"), template(d, "adultSbpText"), text(d.obj("text"), false));
        RuleJson h = j.obj("hypoxia").only("criticalBelow", "warningBelow", "trigger", "critical", "warning");
        double crit = vital(h, "criticalBelow", 0, 100), warn = vital(h, "warningBelow", 0, 100);
        if (warn < crit) throw new ParamsException(h.path() + ".warningBelow: must not be below criticalBelow");
        Hypoxia hypoxia = new Hypoxia(crit, warn, template(h, "trigger"), text(h.obj("critical"), true), text(h.obj("warning"), true));
        return new Params(sepsis, dehydration, hypoxia, single(j.obj("hyperglycaemia"), 0, 2000), single(j.obj("hypertension"), 0, 400));
    }

    private static Single single(RuleJson j, double lo, double hi) {
        j.only("threshold", "trigger", "text");
        return new Single(vital(j, "threshold", lo, hi), template(j, "trigger"), text(j.obj("text"), true));
    }

    private static double vital(RuleJson j, String key, double lo, double hi) {
        double v = j.num(key);
        if (v < lo || v > hi) throw new ParamsException(j.path() + "." + key + ": must be between " + lo + " and " + hi);
        return v;
    }

    private static int count(RuleJson j, String key, int lo, int hi) {
        int v = j.integer(key);
        if (v < lo || v > hi) throw new ParamsException(j.path() + "." + key + ": must be between " + lo + " and " + hi);
        return v;
    }

    private static String template(RuleJson j, String key) {
        String s = j.str(key);
        if (s.isBlank()) throw new ParamsException(j.path() + "." + key + ": must not be empty");
        return s;
    }

    private static Text text(RuleJson j, boolean messageHasValue) {
        j.only("title", "message", "recommendation");
        String msg = template(j, "message");
        if (messageHasValue && !msg.contains("{v}")) throw new ParamsException(j.path() + ".message: must contain {v} (the measured value)");
        return new Text(template(j, "title"), msg, template(j, "recommendation"));
    }

    // ---- render -------------------------------------------------------------------------------------------------------------------------------------------------
    public static Map<String, Object> toMap(Params p) {
        Sepsis s = p.sepsis();
        Dehydration d = p.dehydration();
        Hypoxia h = p.hypoxia();
        return RuleJson.map(
                "sepsis", RuleJson.map("tempAbove", RuleJson.n(s.tempAbove()), "tempBelow", RuleJson.n(s.tempBelow()), "hrAbove", RuleJson.n(s.hrAbove()), "rrAbove", RuleJson.n(s.rrAbove()), "sbpAtMost", RuleJson.n(s.sbpAtMost()),
                        "minCriteria", s.minCriteria(), "qsofaSbpAtMost", RuleJson.n(s.qsofaSbpAtMost()), "qsofaRrAtLeast", RuleJson.n(s.qsofaRrAtLeast()), "tempText", s.tempText(), "hrText", s.hrText(), "rrText", s.rrText(),
                        "sbpText", s.sbpText(), "text", text(s.text())),
                "dehydration", RuleJson.map("paediatricAgeBelow", d.paediatricAgeBelow(), "youngAgeBelow", d.youngAgeBelow(), "hrAboveYoung", RuleJson.n(d.hrAboveYoung()), "hrAboveOlder", RuleJson.n(d.hrAboveOlder()),
                        "hypotensionBase", d.hypotensionBase(), "hypotensionPerYear", d.hypotensionPerYear(), "adultHrAbove", RuleJson.n(d.adultHrAbove()), "adultSbpBelow", RuleJson.n(d.adultSbpBelow()), "minCriteria", d.minCriteria(),
                        "paediatricHrText", d.paediatricHrText(), "paediatricSbpText", d.paediatricSbpText(), "adultHrText", d.adultHrText(), "adultSbpText", d.adultSbpText(), "text", text(d.text())),
                "hypoxia", RuleJson.map("criticalBelow", RuleJson.n(h.criticalBelow()), "warningBelow", RuleJson.n(h.warningBelow()), "trigger", h.trigger(), "critical", text(h.critical()), "warning", text(h.warning())),
                "hyperglycaemia", single(p.hyperglycaemia()), "hypertension", single(p.hypertension()));
    }

    private static Map<String, Object> single(Single s) { return RuleJson.map("threshold", RuleJson.n(s.threshold()), "trigger", s.trigger(), "text", text(s.text())); }

    private static Map<String, Object> text(Text t) { return RuleJson.map("title", t.title(), "message", t.message(), "recommendation", t.recommendation()); }
}
