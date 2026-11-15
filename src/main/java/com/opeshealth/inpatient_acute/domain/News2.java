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

    /**
     * W1 (D1010): published single-parameter red-score trigger (any single parameter scoring 3) added to the unchanged aggregate rule. ADULTS ONLY (checked by the
     * caller; there is no paediatric reuse) and the SpO2 scale is an explicit choice.
     */
    public static Detailed evaluate(Input in, SpO2Scale scale) {
        if (scale == null) throw new IllegalArgumentException("the SpO2 scale must be chosen explicitly");
        if (scale != SpO2Scale.SCALE_1) throw new ScaleNotConfiguredException(scale);
        Map<String, Integer> p = parameterScores(in);
        int total = p.values().stream().mapToInt(Integer::intValue).sum();
        List<String> red = p.entrySet().stream().filter(e -> e.getValue() == 3).map(Map.Entry::getKey).toList();
        Risk risk = total >= 7 ? Risk.HIGH : total >= 5 ? Risk.MEDIUM : Risk.LOW;
        return new Detailed(total, risk, total >= 5, !red.isEmpty(), red, p);
    }

    static Map<String, Integer> parameterScores(Input in) {
        Map<String, Integer> m = new LinkedHashMap<>();
        double rr = in.respiratoryRate();
        m.put("respiration", rr <= 8 || rr >= 25 ? 3 : rr >= 21 ? 2 : rr <= 11 ? 1 : 0);
        double sp = in.spo2Pct();
        m.put("spo2", sp <= 91 ? 3 : sp <= 93 ? 2 : sp <= 95 ? 1 : 0);
        m.put("oxygen", in.onSupplementalO2() ? 2 : 0);
        double sbp = in.systolicBp();
        m.put("systolic", sbp <= 90 || sbp >= 220 ? 3 : sbp <= 100 ? 2 : sbp <= 110 ? 1 : 0);
        double hr = in.heartRate();
        m.put("pulse", hr <= 40 || hr >= 131 ? 3 : hr >= 111 ? 2 : hr <= 50 || hr >= 91 ? 1 : 0);
        double t = in.temperatureCelsius();
        m.put("temperature", t <= 35.0 ? 3 : t >= 39.1 ? 2 : t <= 36.0 || t >= 38.1 ? 1 : 0);
        m.put("consciousness", in.avpuLevel() != Avpu.A ? 3 : 0);
        return m;
    }

    public static Result score(Input in) {
        int score = parameterScores(in).values().stream().mapToInt(Integer::intValue).sum();
        Risk risk = score >= 7 ? Risk.HIGH : score >= 5 ? Risk.MEDIUM : Risk.LOW;
        return new Result(score, risk, score >= 5);
    }
}
