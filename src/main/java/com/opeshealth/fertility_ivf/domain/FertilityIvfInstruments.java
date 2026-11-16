package com.opeshealth.fertility_ivf.domain;

import com.opeshealth.fertility_ivf.domain.FertilityIvf.Evaluation;
import com.opeshealth.fertility_ivf.domain.FertilityIvf.Rule;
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
 * Published rules of module 36 (Blueprint 2.10). Each instrument cites its standard and edition; thresholds are those of the publication, not clinic choices. 
 * Inputs are validated (type, range, unknown keys refused) before any rule runs: an invalid input is an {@link IllegalArgumentException} the service maps to 400.
 */
public final class FertilityIvfInstruments {
    private FertilityIvfInstruments() {}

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

        reg("semen_analysis_who6", "Semen analysis against WHO lower reference limits", "WHO Laboratory manual for the examination and processing of human semen", "6th edition, 2021 (5th centile lower reference limits)",
                "WHO. Laboratory manual for the examination and processing of human semen, 6th ed. Geneva 2021; Table: lower reference limits",
                List.of("volume_ml", "concentration_million_per_ml", "total_motility_pct", "progressive_motility_pct", "vitality_pct", "normal_forms_pct"), in -> {
            double vol = dec(in, "volume_ml", 0, 20).doubleValue(), conc = dec(in, "concentration_million_per_ml", 0, 1000).doubleValue();
            double tm = dec(in, "total_motility_pct", 0, 100).doubleValue(), pm = dec(in, "progressive_motility_pct", 0, 100).doubleValue();
            double vit = dec(in, "vitality_pct", 0, 100).doubleValue(), nf = dec(in, "normal_forms_pct", 0, 100).doubleValue();
            double total = vol * conc;
            List<String> f = new ArrayList<>();
            if (vol < 1.4) f.add("volume_below_lower_reference_limit");
            if (total < 39) f.add("total_count_below_lower_reference_limit");
            if (conc < 16) f.add("concentration_below_lower_reference_limit");
            if (tm < 42) f.add("total_motility_below_lower_reference_limit");
            if (pm < 30) f.add("progressive_motility_below_lower_reference_limit");
            if (vit < 54) f.add("vitality_below_lower_reference_limit");
            if (nf < 4) f.add("normal_forms_below_lower_reference_limit");
            return new Evaluation(r(total, 1), f.isEmpty() ? "all_at_or_above_lower_reference_limits" : "one_or_more_below_lower_reference_limit", f,
                    Map.of("totalSpermNumberMillion", r(total, 1), "limits", "volume 1.4 mL, total number 39 million, concentration 16 million/mL, total motility 42 %, progressive 30 %, vitality 54 %, normal forms 4 %"));
        });
        reg("gestational_age_naegele", "Gestational age and expected date of delivery from LMP", "Naegele's rule (LMP + 280 days); ACOG methods for estimating the due date", "ACOG Committee Opinion 700, 2017",
                "ACOG Committee Opinion No. 700: Methods for Estimating the Due Date. Obstet Gynecol 2017;129:e150-e154", List.of("lmp_date", "as_of_date"), in -> {
            LocalDate lmp = date(in, "lmp_date"), asOf = date(in, "as_of_date");
            long days = ChronoUnit.DAYS.between(lmp, asOf);
            if (days < 0 || days > 320) throw new IllegalArgumentException("as_of_date must be 0 to 320 days after lmp_date");
            LocalDate edd = lmp.plusDays(280);
            List<String> f = new ArrayList<>();
            String band = days < 259 ? "preterm_or_earlier" : days < 294 ? "term_window" : "post_term";
            if (days >= 294) f.add("42_weeks_or_more");
            return new Evaluation(BigDecimal.valueOf(days), band, f, Map.of("weeks", days / 7, "daysRemainder", days % 7, "expectedDeliveryDate", edd.toString()));
        });
    }
}
