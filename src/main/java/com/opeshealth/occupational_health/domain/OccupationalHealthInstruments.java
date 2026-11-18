package com.opeshealth.occupational_health.domain;

import com.opeshealth.occupational_health.domain.OccupationalHealth.Evaluation;
import com.opeshealth.occupational_health.domain.OccupationalHealth.Rule;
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
 * Published rules of module 40 (Blueprint 2.27). Each instrument cites its standard and edition; thresholds are those of the publication, not clinic choices. 
 * Inputs are validated (type, range, unknown keys refused) before any rule runs: an invalid input is an {@link IllegalArgumentException} the service maps to 400.
 */
public final class OccupationalHealthInstruments {
    private OccupationalHealthInstruments() {}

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

        reg("noise_dose_niosh", "Noise dose against the NIOSH recommended exposure limit", "NIOSH Criteria for a Recommended Standard: Occupational Noise Exposure (REL 85 dBA, 3 dB exchange rate)", "NIOSH Publication 98-126, 1998",
                "NIOSH. Criteria for a Recommended Standard: Occupational Noise Exposure. DHHS (NIOSH) Publication No. 98-126, 1998", List.of("level_dba", "duration_hours"), in -> {
            double l = dec(in, "level_dba", 60, 140).doubleValue(), h = dec(in, "duration_hours", 0, 24).doubleValue();
            double allowed = 8.0 / Math.pow(2, (l - 85) / 3.0);
            double dose = 100.0 * h / allowed;
            List<String> f = new ArrayList<>();
            if (dose >= 100) f.add("dose_at_or_above_100_percent_of_REL");
            return new Evaluation(r(dose, 1), dose >= 100 ? "at_or_above_rel" : "below_rel", f, Map.of("allowedHours", r(allowed, 2)));
        });
        reg("noise_dose_osha", "Noise dose against the OSHA permissible exposure limit", "OSHA 29 CFR 1910.95 Table G-16 (PEL 90 dBA, 5 dB exchange rate; action level 50 percent dose)", "29 CFR 1910.95 (current CFR; verify)",
                "OSHA 29 CFR 1910.95 Occupational noise exposure, Table G-16 and Appendix A", List.of("level_dba", "duration_hours"), in -> {
            double l = dec(in, "level_dba", 80, 140).doubleValue(), h = dec(in, "duration_hours", 0, 24).doubleValue();
            double allowed = 8.0 / Math.pow(2, (l - 90) / 5.0);
            double dose = 100.0 * h / allowed;
            List<String> f = new ArrayList<>();
            if (dose >= 100) f.add("dose_at_or_above_100_percent_of_PEL");
            else if (dose >= 50) f.add("dose_at_or_above_action_level_50_percent");
            return new Evaluation(r(dose, 1), dose >= 100 ? "at_or_above_pel" : dose >= 50 ? "at_or_above_action_level" : "below_action_level", f, Map.of("allowedHours", r(allowed, 2)));
        });
        reg("osha_standard_threshold_shift", "Audiometric standard threshold shift", "OSHA 29 CFR 1910.95(g)(10) standard threshold shift (average 2000, 3000, 4000 Hz shift of 10 dB or more)", "29 CFR 1910.95 (current CFR; verify)",
                "OSHA 29 CFR 1910.95(g)(10) and (g)(8)", List.of("baseline_2k", "baseline_3k", "baseline_4k", "current_2k", "current_3k", "current_4k"), in -> {
            double b = (dec(in, "baseline_2k", -10, 120).doubleValue() + dec(in, "baseline_3k", -10, 120).doubleValue() + dec(in, "baseline_4k", -10, 120).doubleValue()) / 3.0;
            double c = (dec(in, "current_2k", -10, 120).doubleValue() + dec(in, "current_3k", -10, 120).doubleValue() + dec(in, "current_4k", -10, 120).doubleValue()) / 3.0;
            double shift = c - b;
            boolean sts = shift >= 10.0 - 1e-9;
            List<String> f = new ArrayList<>();
            if (sts) f.add("standard_threshold_shift");
            return new Evaluation(r(shift, 1), sts ? "standard_threshold_shift" : "no_standard_threshold_shift", f, Map.of("baselineAverage", r(b, 1), "currentAverage", r(c, 1)));
        });
    }
}
