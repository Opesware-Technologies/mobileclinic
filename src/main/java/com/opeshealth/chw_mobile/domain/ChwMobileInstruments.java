package com.opeshealth.chw_mobile.domain;

import com.opeshealth.chw_mobile.domain.ChwMobile.Evaluation;
import com.opeshealth.chw_mobile.domain.ChwMobile.Rule;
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
 * Published rules of module 44 (Blueprint 2.28). Each instrument cites its standard and edition; thresholds are those of the publication, not clinic choices. 
 * Inputs are validated (type, range, unknown keys refused) before any rule runs: an invalid input is an {@link IllegalArgumentException} the service maps to 400.
 */
public final class ChwMobileInstruments {
    private ChwMobileInstruments() {}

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

        reg("muac_6_59_months", "MUAC acute malnutrition screen, children 6-59 months", "WHO child growth standards: MUAC cut-offs (WHO/UNICEF joint statement)", "WHO/UNICEF 2009 (SAM below 115 mm, MAM 115 to below 125 mm; bilateral oedema = SAM)",
                "WHO/UNICEF. WHO child growth standards and the identification of severe acute malnutrition in infants and children. Joint statement 2009", List.of("muac_mm", "bilateral_pitting_oedema"), in -> {
            int mm = intg(in, "muac_mm", 50, 300);
            boolean oed = bool(in, "bilateral_pitting_oedema");
            String band = oed || mm < 115 ? "severe_acute_malnutrition" : mm < 125 ? "moderate_acute_malnutrition" : "normal";
            List<String> f = new ArrayList<>();
            if (oed || mm < 115) f.add("sam_refer_for_therapeutic_care");
            else if (mm < 125) f.add("mam_refer_for_supplementary_feeding");
            return ev(mm, band, f, Map.of("oedema", oed));
        });
        reg("fast_breathing_imci", "Fast breathing in children under 5", "WHO IMCI / iCCM: fast breathing cut-offs by age", "WHO IMCI chart booklet 2014 (under 2 months 60+, 2-11 months 50+, 12-59 months 40+ breaths per minute)",
                "WHO. Integrated Management of Childhood Illness: chart booklet, 2014", List.of("age_months", "breaths_per_minute"), in -> {
            int age = intg(in, "age_months", 0, 59), rate = intg(in, "breaths_per_minute", 5, 150);
            int cut = age < 2 ? 60 : age < 12 ? 50 : 40;
            boolean fast = rate >= cut;
            List<String> f = new ArrayList<>();
            if (fast) f.add("fast_breathing_assess_for_pneumonia_and_refer");
            return ev(rate, fast ? "fast_breathing" : "normal_rate", f, Map.of("cutOffPerMinute", cut));
        });
    }
}
