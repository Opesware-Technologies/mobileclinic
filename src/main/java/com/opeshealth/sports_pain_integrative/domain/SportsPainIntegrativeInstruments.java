package com.opeshealth.sports_pain_integrative.domain;

import com.opeshealth.sports_pain_integrative.domain.SportsPainIntegrative.Evaluation;
import com.opeshealth.sports_pain_integrative.domain.SportsPainIntegrative.Rule;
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
 * Published rules of module 37 (Blueprint 2.26). Each instrument cites its standard and edition; thresholds are those of the publication, not clinic choices. 
 * Inputs are validated (type, range, unknown keys refused) before any rule runs: an invalid input is an {@link IllegalArgumentException} the service maps to 400.
 */
public final class SportsPainIntegrativeInstruments {
    private SportsPainIntegrativeInstruments() {}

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

        reg("pain_nrs", "Numeric Rating Scale pain intensity", "Numeric Rating Scale 0-10; severity cut-points (Serlin et al.)", "Serlin 1995 (mild 1-4, moderate 5-6, severe 7-10)",
                "Serlin RC et al. Pain 1995;61(2):277-284", List.of("rating"), in -> {
            int n = intg(in, "rating", 0, 10);
            String band = n == 0 ? "no_pain" : n <= 4 ? "mild" : n <= 6 ? "moderate" : "severe";
            List<String> f = new ArrayList<>();
            if (n >= 7) f.add("severe_pain");
            return ev(n, band, f, Map.of("maxScore", 10));
        });
        reg("oswestry_odi", "Oswestry Disability Index (low back pain)", "Oswestry Disability Index (Fairbank and Pynsent)", "ODI version 2.1a, 2000 (percentage bands 20, 40, 60, 80)",
                "Fairbank JCT, Pynsent PB. Spine 2000;25(22):2940-2953", List.of("pain_intensity", "personal_care", "lifting", "walking", "sitting", "standing", "sleeping", "sex_life", "social_life", "travelling"), in -> {
            int t = 0;
            t += intg(in, "pain_intensity", 0, 5); t += intg(in, "personal_care", 0, 5); t += intg(in, "lifting", 0, 5); t += intg(in, "walking", 0, 5); t += intg(in, "sitting", 0, 5); t += intg(in, "standing", 0, 5); t += intg(in, "sleeping", 0, 5); t += intg(in, "sex_life", 0, 5); t += intg(in, "social_life", 0, 5); t += intg(in, "travelling", 0, 5);
            double pct = t * 100.0 / 50.0;
            String band = pct <= 20 ? "minimal_disability" : pct <= 40 ? "moderate_disability" : pct <= 60 ? "severe_disability" : pct <= 80 ? "crippled" : "bed_bound_or_exaggerating";
            return new Evaluation(r(pct, 1), band, new ArrayList<>(), Map.of("rawScore", t, "maxRaw", 50));
        });
    }
}
