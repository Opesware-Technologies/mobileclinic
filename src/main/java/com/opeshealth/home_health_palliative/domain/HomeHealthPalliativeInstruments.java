package com.opeshealth.home_health_palliative.domain;

import com.opeshealth.home_health_palliative.domain.HomeHealthPalliative.Evaluation;
import com.opeshealth.home_health_palliative.domain.HomeHealthPalliative.Rule;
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
 * Published rules of module 39 (Blueprint 2.27). Each instrument cites its standard and edition; thresholds are those of the publication, not clinic choices. 
 * Inputs are validated (type, range, unknown keys refused) before any rule runs: an invalid input is an {@link IllegalArgumentException} the service maps to 400.
 */
public final class HomeHealthPalliativeInstruments {
    private HomeHealthPalliativeInstruments() {}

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

        reg("palliative_performance_scale", "Palliative Performance Scale", "Palliative Performance Scale version 2 (Victoria Hospice Society; Anderson et al.)", "PPSv2, 2006 (levels 0-100 in steps of 10)",
                "Anderson F et al. J Palliat Care 1996;12(1):5-11; Victoria Hospice Society PPSv2 2006", List.of("level"), in -> {
            int l = intg(in, "level", 0, 100);
            if (l % 10 != 0) throw new IllegalArgumentException("level must be a multiple of 10");
            String band = l >= 70 ? "stable" : l >= 40 ? "transitional" : l >= 10 ? "end_stage" : "death";
            List<String> f = new ArrayList<>();
            if (l <= 30 && l > 0) f.add("level_30_or_below_review_goals_of_care");
            return ev(l, band, f, Map.of("scale", "PPSv2"));
        });
        reg("ecog_performance_status", "ECOG performance status", "ECOG Performance Status (Oken et al.)", "ECOG-ACRIN, 1982 (grades 0-5)", "Oken MM et al. Am J Clin Oncol 1982;5(6):649-655",
                List.of("grade"), in -> {
            int g = intg(in, "grade", 0, 5);
            String[] names = {"fully_active", "restricted_strenuous_activity", "ambulatory_capable_of_self_care", "limited_self_care", "completely_disabled", "dead"};
            List<String> f = new ArrayList<>();
            if (g >= 3 && g < 5) f.add("grade_3_or_4_limited_self_care");
            return ev(g, names[g], f, Map.of("maxScore", 5));
        });
    }
}
