package com.opeshealth.forensic_medico_legal.domain;

import com.opeshealth.forensic_medico_legal.domain.ForensicMedicoLegal.Evaluation;
import com.opeshealth.forensic_medico_legal.domain.ForensicMedicoLegal.Rule;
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
 * Published rules of module 41 (Blueprint 2.29). Each instrument cites its standard and edition; thresholds are those of the publication, not clinic choices. 
 * Inputs are validated (type, range, unknown keys refused) before any rule runs: an invalid input is an {@link IllegalArgumentException} the service maps to 400.
 */
public final class ForensicMedicoLegalInstruments {
    private ForensicMedicoLegalInstruments() {}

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

        reg("glasgow_coma_scale", "Glasgow Coma Scale", "Glasgow Coma Scale (Teasdale and Jennett)", "GCS, 1974 (severity 13-15 mild, 9-12 moderate, 3-8 severe)", "Teasdale G, Jennett B. Lancet 1974;2(7872):81-84",
                List.of("eye", "verbal", "motor"), in -> {
            int e = intg(in, "eye", 1, 4), v = intg(in, "verbal", 1, 5), m = intg(in, "motor", 1, 6);
            int t = e + v + m;
            String band = t >= 13 ? "mild" : t >= 9 ? "moderate" : "severe";
            List<String> f = new ArrayList<>();
            if (t <= 8) f.add("severe_impairment_gcs_8_or_below");
            return ev(t, band, f, Map.of("components", "E" + e + " V" + v + " M" + m));
        });
        reg("injury_severity_score", "Injury Severity Score", "Injury Severity Score (Baker et al.) over AIS body regions", "ISS, 1974 (major trauma above 15; any AIS 6 gives 75)", "Baker SP et al. J Trauma 1974;14(3):187-196",
                List.of("head_neck", "face", "chest", "abdomen", "extremities", "external"), in -> {
            int[] a = {intg(in, "head_neck", 0, 6), intg(in, "face", 0, 6), intg(in, "chest", 0, 6), intg(in, "abdomen", 0, 6), intg(in, "extremities", 0, 6), intg(in, "external", 0, 6)};
            java.util.Arrays.sort(a);
            int iss = a[5] == 6 ? 75 : a[5] * a[5] + a[4] * a[4] + a[3] * a[3];
            List<String> f = new ArrayList<>();
            if (iss > 15) f.add("major_trauma_iss_above_15");
            return ev(iss, iss > 15 ? "major_trauma" : "not_major_trauma", f, Map.of("maxScore", 75));
        });
    }
}
