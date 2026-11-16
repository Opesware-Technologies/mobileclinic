package com.opeshealth.clinical_nutrition.domain;

import com.opeshealth.clinical_nutrition.domain.ClinicalNutrition.Evaluation;
import com.opeshealth.clinical_nutrition.domain.ClinicalNutrition.Rule;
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
 * Published rules of module 34 (Blueprint 2.25). Each instrument cites its standard and edition; thresholds are those of the publication, not clinic choices. 
 * Inputs are validated (type, range, unknown keys refused) before any rule runs: an invalid input is an {@link IllegalArgumentException} the service maps to 400.
 */
public final class ClinicalNutritionInstruments {
    private ClinicalNutritionInstruments() {}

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

        reg("must", "MUST malnutrition screening", "MUST (BAPEN Malnutrition Universal Screening Tool)", "BAPEN MUST, 2003 (reviewed 2011)", "Elia M. Screening for malnutrition: a multidisciplinary responsibility. BAPEN 2003",
                List.of("weight_kg", "height_cm", "unplanned_weight_loss_pct", "acutely_ill_no_intake_over_5_days"), in -> {
            BigDecimal kg = dec(in, "weight_kg", 1, 500), cm = dec(in, "height_cm", 30, 250), loss = dec(in, "unplanned_weight_loss_pct", 0, 100);
            double m = cm.doubleValue() / 100.0;
            double bmi = kg.doubleValue() / (m * m);
            int bmiScore = bmi > 20 ? 0 : bmi >= 18.5 ? 1 : 2;
            int lossScore = loss.doubleValue() < 5 ? 0 : loss.doubleValue() <= 10 ? 1 : 2;
            int acute = bool(in, "acutely_ill_no_intake_over_5_days") ? 2 : 0;
            int t = bmiScore + lossScore + acute;
            String band = t == 0 ? "low_risk" : t == 1 ? "medium_risk" : "high_risk";
            List<String> f = new ArrayList<>();
            if (t >= 2) f.add("high_risk_refer_dietitian_or_nutrition_support");
            return ev(t, band, f, Map.of("bmi", r(bmi, 1), "bmiScore", bmiScore, "weightLossScore", lossScore, "acuteDiseaseScore", acute));
        });
        reg("bmi_who", "Adult BMI classification", "WHO BMI classification", "WHO Technical Report Series 894 (2000)", "WHO. Obesity: preventing and managing the global epidemic. WHO TRS 894, 2000",
                List.of("weight_kg", "height_cm"), in -> {
            BigDecimal kg = dec(in, "weight_kg", 1, 500), cm = dec(in, "height_cm", 30, 250);
            double m = cm.doubleValue() / 100.0;
            double bmi = kg.doubleValue() / (m * m);
            String band = bmi < 18.5 ? "underweight" : bmi < 25 ? "normal_range" : bmi < 30 ? "pre_obese" : bmi < 35 ? "obese_class_1" : bmi < 40 ? "obese_class_2" : "obese_class_3";
            List<String> f = new ArrayList<>();
            if (bmi < 18.5) f.add("underweight");
            return new Evaluation(r(bmi, 1), band, f, Map.of("adultsOnly", true));
        });
    }
}
