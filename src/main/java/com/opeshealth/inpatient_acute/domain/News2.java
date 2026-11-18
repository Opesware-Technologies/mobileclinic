package com.opeshealth.inpatient_acute.domain;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * National Early Warning Score 2 (checklist 19/21; BR-003). EXACT port of {@code calculateNews2Score} (src/db/wave2Engine.ts:43-84), verified
 * against golden vectors generated from the TypeScript code. The aggregate {@link #score} is unchanged; the
 * single-parameter red-score trigger is the separate {@link #evaluate} (W1), used only behind the per-tenant gate news2_scoring.
 */
public final class News2 {
    private News2() {}

    public enum Avpu { A, V, P, U }

    public enum Risk { LOW, MEDIUM, HIGH;
        public String db() { return name().toLowerCase(); }
    }

    public record Input(double respiratoryRate, double spo2Pct, boolean onSupplementalO2, double systolicBp, double heartRate, double temperatureCelsius, Avpu avpuLevel) {}

    public record Result(int score, Risk riskLevel, boolean sepsisScreeningRequired) {}

    /** The clinician's explicit choice of SpO2 scale. SCALE_2 thresholds are clinical-lead data that is not yet supplied (UNSET), so it is refused, never guessed. */
    public enum SpO2Scale { SCALE_1, SCALE_2 }

    public static class ScaleNotConfiguredException extends RuntimeException {
        public ScaleNotConfiguredException(SpO2Scale scale) { super("the NEWS2 " + scale + " thresholds are not configured (UNSET); the clinical lead must supply them"); }
    }

    /** Parameter scores keyed respiration, spo2, oxygen, systolic, pulse, temperature, consciousness. */
    public record Detailed(int score, Risk riskLevel, boolean sepsisScreeningRequired, boolean singleParameterRed, List<String> redParameters, Map<String, Integer> parameterScores) {}

    /** Comparison of a band rule. */
    public enum Cmp { GE, GT, LE, LT;
        boolean test(double v, double t) { return switch (this) { case GE -> v >= t; case GT -> v > t; case LE -> v <= t; case LT -> v < t; }; }
    }

    /** One band: when the value satisfies {@code cmp threshold} the parameter scores {@code score}. The first matching rule of an ordered list wins; none = 0. */
    public record Rule(Cmp cmp, double threshold, int score) {}

    /**
     * Everything configurable in NEWS2 (BR-003): the ordered band rules of the five measured parameters, the score of supplemental oxygen and of a patient who is not Alert,
     * the single-parameter red score, and the aggregate cut-offs. Adults only and the explicit SpO2 scale choice are NOT parameters (checked in code).
     */
    public record Params(List<Rule> respiration, List<Rule> spo2Scale1, List<Rule> systolic, List<Rule> pulse, List<Rule> temperature, int supplementalOxygenScore, int notAlertScore,
                         int singleParameterRedScore, int highAtLeast, int mediumAtLeast, int sepsisScreeningAtLeast) {
        /** The legacy-ported default (version 0, "legacy-ported, owner-provisional"). */
        public static Params legacy() { return LEGACY; }
    }

    private static Rule r(Cmp c, double t, int s) { return new Rule(c, t, s); }

    private static final Params LEGACY = new Params(
            List.of(r(Cmp.LE, 8, 3), r(Cmp.GE, 25, 3), r(Cmp.GE, 21, 2), r(Cmp.LE, 11, 1)),
            List.of(r(Cmp.LE, 91, 3), r(Cmp.LE, 93, 2), r(Cmp.LE, 95, 1)),
            List.of(r(Cmp.LE, 90, 3), r(Cmp.GE, 220, 3), r(Cmp.LE, 100, 2), r(Cmp.LE, 110, 1)),
            List.of(r(Cmp.LE, 40, 3), r(Cmp.GE, 131, 3), r(Cmp.GE, 111, 2), r(Cmp.LE, 50, 1), r(Cmp.GE, 91, 1)),
            List.of(r(Cmp.LE, 35.0, 3), r(Cmp.GE, 39.1, 2), r(Cmp.LE, 36.0, 1), r(Cmp.GE, 38.1, 1)),
            2, 3, 3, 7, 5, 5);

    private static int band(List<Rule> rules, double v) {
        for (Rule rule : rules) if (rule.cmp().test(v, rule.threshold())) return rule.score();
        return 0;
    }

    /** The legacy-ported default policy. */
    public static Detailed evaluate(Input in, SpO2Scale scale) { return evaluate(in, scale, LEGACY); }

    /**
     * W1 (D1010): published single-parameter red-score trigger (any single parameter scoring the red score) added to the aggregate rule. ADULTS ONLY (checked by the
     * caller; there is no paediatric reuse) and the SpO2 scale is an explicit choice. Bands, cut-offs and scores come from {@code p} (D1204).
     */
    public static Detailed evaluate(Input in, SpO2Scale scale, Params p) {
        if (scale == null) throw new IllegalArgumentException("the SpO2 scale must be chosen explicitly");
        if (scale != SpO2Scale.SCALE_1) throw new ScaleNotConfiguredException(scale);
        Map<String, Integer> m = parameterScores(in, p);
        int total = m.values().stream().mapToInt(Integer::intValue).sum();
        List<String> red = m.entrySet().stream().filter(e -> e.getValue() == p.singleParameterRedScore()).map(Map.Entry::getKey).toList();
        Risk risk = total >= p.highAtLeast() ? Risk.HIGH : total >= p.mediumAtLeast() ? Risk.MEDIUM : Risk.LOW;
        return new Detailed(total, risk, total >= p.sepsisScreeningAtLeast(), !red.isEmpty(), red, m);
    }

    static Map<String, Integer> parameterScores(Input in) { return parameterScores(in, LEGACY); }

    static Map<String, Integer> parameterScores(Input in, Params p) {
        Map<String, Integer> m = new LinkedHashMap<>();
        m.put("respiration", band(p.respiration(), in.respiratoryRate()));
        m.put("spo2", band(p.spo2Scale1(), in.spo2Pct()));
        m.put("oxygen", in.onSupplementalO2() ? p.supplementalOxygenScore() : 0);
        m.put("systolic", band(p.systolic(), in.systolicBp()));
        m.put("pulse", band(p.pulse(), in.heartRate()));
        m.put("temperature", band(p.temperature(), in.temperatureCelsius()));
        m.put("consciousness", in.avpuLevel() != Avpu.A ? p.notAlertScore() : 0);
        return m;
    }

    public static Result score(Input in) { return score(in, LEGACY); }

    public static Result score(Input in, Params p) {
        int score = parameterScores(in, p).values().stream().mapToInt(Integer::intValue).sum();
        Risk risk = score >= p.highAtLeast() ? Risk.HIGH : score >= p.mediumAtLeast() ? Risk.MEDIUM : Risk.LOW;
        return new Result(score, risk, score >= p.sepsisScreeningAtLeast());
    }
}
