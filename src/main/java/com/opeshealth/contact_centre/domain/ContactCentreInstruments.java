package com.opeshealth.contact_centre.domain;

import com.opeshealth.contact_centre.domain.ContactCentre.Evaluation;
import com.opeshealth.contact_centre.domain.ContactCentre.Rule;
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
 * Published rules of module 49 (Blueprint 2.8). Each instrument cites its standard and edition; thresholds are those of the publication, not clinic choices. 
 * Inputs are validated (type, range, unknown keys refused) before any rule runs: an invalid input is an {@link IllegalArgumentException} the service maps to 400.
 */
public final class ContactCentreInstruments {
    private ContactCentreInstruments() {}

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

        reg("esi_v4", "Emergency Severity Index triage level", "Emergency Severity Index (ESI) Implementation Handbook, algorithm decision points A-D", "ESI v4, AHRQ 2012",
                "Gilboy N et al. Emergency Severity Index (ESI): A Triage Tool for Emergency Department Care, Version 4. AHRQ Publication 12-0014, 2012",
                List.of("requires_immediate_lifesaving_intervention", "high_risk_situation_or_confused_or_severe_pain", "expected_resources", "danger_zone_vitals"), in -> {
            boolean a = bool(in, "requires_immediate_lifesaving_intervention"), b = bool(in, "high_risk_situation_or_confused_or_severe_pain"), dz = bool(in, "danger_zone_vitals");
            int res = intg(in, "expected_resources", 0, 2);
            int level = a ? 1 : b ? 2 : res >= 2 ? 3 : res == 1 ? 4 : 5;
            List<String> f = new ArrayList<>();
            if (level <= 2) f.add("immediate_or_emergent_direct_to_emergency_care");
            if (level >= 3 && dz) f.add("danger_zone_vitals_consider_level_2");
            return ev(level, "esi_level_" + level, f, Map.of("resourcesCategory", res >= 2 ? "many" : res == 1 ? "one" : "none"));
        });
        reg("cincinnati_stroke_scale", "Cincinnati Prehospital Stroke Scale", "Cincinnati Prehospital Stroke Scale (Kothari et al.)", "CPSS, 1999 (facial droop, arm drift, abnormal speech)",
                "Kothari RU et al. Ann Emerg Med 1999;33(4):373-378", List.of("facial_droop", "arm_drift", "abnormal_speech"), in -> {
            int n = (bool(in, "facial_droop") ? 1 : 0) + (bool(in, "arm_drift") ? 1 : 0) + (bool(in, "abnormal_speech") ? 1 : 0);
            List<String> f = new ArrayList<>();
            if (n >= 1) f.add("possible_stroke_activate_emergency_response");
            return ev(n, n >= 1 ? "positive" : "negative", f, Map.of("maxScore", 3));
        });
    }
}
