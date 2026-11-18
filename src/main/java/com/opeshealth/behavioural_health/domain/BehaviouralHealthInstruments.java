package com.opeshealth.behavioural_health.domain;

import com.opeshealth.behavioural_health.domain.BehaviouralHealth.Evaluation;
import com.opeshealth.behavioural_health.domain.BehaviouralHealth.Rule;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Published rules of module 32 (Blueprint 2.21). Each instrument cites its standard and edition; thresholds are those of the publication, not clinic choices. Confidential module: platform staff never read.
 * Inputs are validated (type, range, unknown keys refused) before any rule runs: an invalid input is an {@link IllegalArgumentException} the service maps to 400.
 */
public final class BehaviouralHealthInstruments {
    private BehaviouralHealthInstruments() {}

    public record Instrument(Rule rule, Function<Map<String, Object>, Evaluation> fn) {
        public Evaluation evaluate(Map<String, Object> in) {
            if (in == null) throw new IllegalArgumentException("inputs are required");
            for (String k : in.keySet()) if (!rule.inputs().contains(k)) throw new IllegalArgumentException("unknown input: " + k);
            return fn.apply(in);
        }
    }

    public static final Map<String, Instrument> ALL = new LinkedHashMap<>();

    private static void reg(String code, String title, String standard, String edition, String citation, List<String> inputs, Function<Map<String, Object>, Evaluation> fn) {
        ALL.put(code, new Instrument(new Rule(code, title, standard, edition, citation, List.copyOf(inputs)), fn));
    }

    // ---- input helpers --------------------------------------------------------------------------------------------------------------
    static BigDecimal dec(Map<String, Object> in, String k, double min, double max) {
        Object v = in.get(k);
        if (!(v instanceof Number n)) throw new IllegalArgumentException(k + " must be a number");
        BigDecimal b = new BigDecimal(n.toString());
        if (b.doubleValue() < min || b.doubleValue() > max) throw new IllegalArgumentException(k + " must be between " + min + " and " + max);
        return b;
    }

    static int intg(Map<String, Object> in, String k, int min, int max) {
        Object v = in.get(k);
        if (!(v instanceof Number n) || n.doubleValue() != Math.rint(n.doubleValue())) throw new IllegalArgumentException(k + " must be a whole number");
        int i = n.intValue();
        if (i < min || i > max) throw new IllegalArgumentException(k + " must be between " + min + " and " + max);
        return i;
    }

    static boolean bool(Map<String, Object> in, String k) {
        if (!(in.get(k) instanceof Boolean b)) throw new IllegalArgumentException(k + " must be true or false");
        return b;
    }

    static String str(Map<String, Object> in, String k, String... allowed) {
        if (!(in.get(k) instanceof String s) || s.isBlank()) throw new IllegalArgumentException(k + " is required");
        if (allowed.length > 0 && !List.of(allowed).contains(s)) throw new IllegalArgumentException(k + " must be one of " + List.of(allowed));
        return s;
    }

    static Evaluation ev(int score, String band, List<String> flags, Map<String, Object> details) { return new Evaluation(BigDecimal.valueOf(score), band, flags, details); }

    static BigDecimal r(double v, int scale) { return BigDecimal.valueOf(v).setScale(scale, RoundingMode.HALF_UP); }


    static int one(Map<String, Object> in, String k, int... allowed) {
        int v = intg(in, k, allowed[0], allowed[allowed.length - 1]);
        for (int a : allowed) if (a == v) return v;
        throw new IllegalArgumentException(k + " must be one of " + java.util.Arrays.toString(allowed));
    }

    static LocalDate date(Map<String, Object> in, String k) {
        try { return LocalDate.parse(str(in, k)); } catch (java.time.format.DateTimeParseException e) { throw new IllegalArgumentException(k + " must be a date (yyyy-mm-dd)"); }
    }

    static {

        reg("phq9", "PHQ-9 depression severity", "PHQ-9 (Kroenke, Spitzer, Williams)", "PHQ-9, 2001", "Kroenke K, Spitzer RL, Williams JBW. J Gen Intern Med 2001;16(9):606-613",
                List.of("q1", "q2", "q3", "q4", "q5", "q6", "q7", "q8", "q9"), in -> {
            int t = 0;
            for (int i = 1; i <= 9; i++) t += intg(in, "q" + i, 0, 3);
            String band = t <= 4 ? "minimal" : t <= 9 ? "mild" : t <= 14 ? "moderate" : t <= 19 ? "moderately_severe" : "severe";
            List<String> f = new ArrayList<>();
            if (intg(in, "q9", 0, 3) >= 1) f.add("item9_positive_assess_suicide_risk");
            return ev(t, band, f, Map.of("maxScore", 27));
        });
        reg("gad7", "GAD-7 anxiety severity", "GAD-7 (Spitzer, Kroenke, Williams, Lowe)", "GAD-7, 2006", "Spitzer RL et al. Arch Intern Med 2006;166(10):1092-1097",
                List.of("q1", "q2", "q3", "q4", "q5", "q6", "q7"), in -> {
            int t = 0;
            for (int i = 1; i <= 7; i++) t += intg(in, "q" + i, 0, 3);
            String band = t <= 4 ? "minimal" : t <= 9 ? "mild" : t <= 14 ? "moderate" : "severe";
            List<String> f = new ArrayList<>();
            if (t >= 10) f.add("score_at_or_above_10_further_evaluation");
            return ev(t, band, f, Map.of("maxScore", 21));
        });
        reg("audit_c", "AUDIT-C alcohol screen", "AUDIT-C (Bush et al.)", "AUDIT-C, 1998 (positive: men 4+, women 3+)", "Bush K et al. Arch Intern Med 1998;158(16):1789-1795",
                List.of("q1", "q2", "q3", "sex"), in -> {
            int t = intg(in, "q1", 0, 4) + intg(in, "q2", 0, 4) + intg(in, "q3", 0, 4);
            String sex = str(in, "sex", "male", "female");
            boolean pos = t >= ("male".equals(sex) ? 4 : 3);
            List<String> f = new ArrayList<>();
            if (pos) f.add("positive_screen");
            return ev(t, pos ? "positive" : "negative", f, Map.of("maxScore", 12));
        });
    }
}
