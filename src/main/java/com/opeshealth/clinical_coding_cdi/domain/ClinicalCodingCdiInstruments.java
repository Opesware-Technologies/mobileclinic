package com.opeshealth.clinical_coding_cdi.domain;

import com.opeshealth.clinical_coding_cdi.domain.ClinicalCodingCdi.Evaluation;
import com.opeshealth.clinical_coding_cdi.domain.ClinicalCodingCdi.Rule;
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
 * Published rules of module 54 (Blueprint 2.33). Each instrument cites its standard and edition; thresholds are those of the publication, not clinic choices. Format and chapter checks only: no code-to-diagnosis mapping is performed (the licensed ICD-10 tabular list is not bundled).
 * Inputs are validated (type, range, unknown keys refused) before any rule runs: an invalid input is an {@link IllegalArgumentException} the service maps to 400.
 */
public final class ClinicalCodingCdiInstruments {
    private ClinicalCodingCdiInstruments() {}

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

    /** ICD-10 2019 Volume 1 chapter ranges by category (letter + two digits). */
    static String chapter(String code) {
        String cat = code.substring(0, 3);
        String[][] ranges = {{"A00", "B99", "I"}, {"C00", "D48", "II"}, {"D50", "D89", "III"}, {"E00", "E90", "IV"}, {"F00", "F99", "V"}, {"G00", "G99", "VI"}, {"H00", "H59", "VII"}, {"H60", "H95", "VIII"},
                {"I00", "I99", "IX"}, {"J00", "J99", "X"}, {"K00", "K93", "XI"}, {"L00", "L99", "XII"}, {"M00", "M99", "XIII"}, {"N00", "N99", "XIV"}, {"O00", "O99", "XV"}, {"P00", "P96", "XVI"},
                {"Q00", "Q99", "XVII"}, {"R00", "R99", "XVIII"}, {"S00", "T98", "XIX"}, {"V01", "Y98", "XX"}, {"Z00", "Z99", "XXI"}, {"U00", "U99", "XXII"}};
        for (String[] r : ranges) if (cat.compareTo(r[0]) >= 0 && cat.compareTo(r[1]) <= 0) return r[2];
        throw new IllegalArgumentException("category " + cat + " is outside every ICD-10 chapter range");
    }

    static {

        reg("icd10_code_check", "ICD-10 code format and chapter", "WHO ICD-10 (International Statistical Classification of Diseases and Related Health Problems, 10th revision), Volume 1 code structure and chapters", "ICD-10 2019 version",
                "WHO. ICD-10 Version:2019, Volume 1 (chapter ranges I-XXII); code format letter, two digits, optional point and one or two characters", List.of("code"), in -> {
            String c = str(in, "code").trim().toUpperCase(java.util.Locale.ROOT);
            if (!c.matches("^[A-Z][0-9]{2}(\\.[0-9A-Z]{1,2})?$")) throw new IllegalArgumentException("code is not in ICD-10 format (letter, two digits, optional point and one or two characters)");
            String chap = chapter(c);
            List<String> f = new ArrayList<>();
            char first = c.charAt(0);
            if (first == 'V' || first == 'W' || first == 'X' || first == 'Y') f.add("external_cause_code_not_for_primary_diagnosis");
            if (first == 'U') f.add("special_purpose_code_check_instructions");
            return new Evaluation(null, "chapter_" + chap, f, Map.of("code", c, "chapter", chap, "category", c.substring(0, 3)));
        });
    }
}
