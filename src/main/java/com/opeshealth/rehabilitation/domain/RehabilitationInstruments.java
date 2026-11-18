package com.opeshealth.rehabilitation.domain;

import com.opeshealth.rehabilitation.domain.Rehabilitation.Evaluation;
import com.opeshealth.rehabilitation.domain.Rehabilitation.Rule;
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
 * Published rules of module 33 (Blueprint 2.25). Each instrument cites its standard and edition; thresholds are those of the publication, not clinic choices. 
 * Inputs are validated (type, range, unknown keys refused) before any rule runs: an invalid input is an {@link IllegalArgumentException} the service maps to 400.
 */
public final class RehabilitationInstruments {
    private RehabilitationInstruments() {}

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

        reg("barthel_index", "Barthel Index of activities of daily living", "Barthel Index (Mahoney and Barthel); banding Shah et al.", "Barthel Index 1965; modified banding 1989",
                "Mahoney FI, Barthel DW. Md State Med J 1965;14:61-65; Shah S, Vanclay F, Cooper B. J Clin Epidemiol 1989;42(8):703-709", List.of("feeding", "bathing", "grooming", "dressing", "bowels", "bladder", "toilet", "transfers", "mobility", "stairs"), in -> {
            int t = 0;
            t += one(in, "feeding", 0, 5, 10);
            t += one(in, "bathing", 0, 5);
            t += one(in, "grooming", 0, 5);
            t += one(in, "dressing", 0, 5, 10);
            t += one(in, "bowels", 0, 5, 10);
            t += one(in, "bladder", 0, 5, 10);
            t += one(in, "toilet", 0, 5, 10);
            t += one(in, "transfers", 0, 5, 10, 15);
            t += one(in, "mobility", 0, 5, 10, 15);
            t += one(in, "stairs", 0, 5, 10);
            String band = t <= 20 ? "total_dependence" : t <= 60 ? "severe_dependence" : t <= 90 ? "moderate_dependence" : t <= 99 ? "slight_dependence" : "independent";
            return ev(t, band, new ArrayList<>(), Map.of("maxScore", 100));
        });
        reg("timed_up_and_go", "Timed Up and Go fall-risk screen", "Timed Up and Go (Podsiadlo and Richardson); CDC STEADI", "TUG 1991; STEADI 2017 (12 seconds or more)",
                "Podsiadlo D, Richardson S. J Am Geriatr Soc 1991;39(2):142-148; CDC STEADI algorithm 2017", List.of("seconds"), in -> {
            BigDecimal s = dec(in, "seconds", 0, 600);
            boolean risk = s.compareTo(BigDecimal.valueOf(12)) >= 0;
            List<String> f = new ArrayList<>();
            if (risk) f.add("increased_fall_risk");
            return new Evaluation(s, risk ? "increased_fall_risk" : "lower_fall_risk", f, Map.of("thresholdSeconds", 12));
        });
    }
}
