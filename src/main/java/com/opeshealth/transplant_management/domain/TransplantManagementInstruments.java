package com.opeshealth.transplant_management.domain;

import com.opeshealth.transplant_management.domain.TransplantManagement.Evaluation;
import com.opeshealth.transplant_management.domain.TransplantManagement.Rule;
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
 * Published rules of module 38 (Blueprint 2.18). Each instrument cites its standard and edition; thresholds are those of the publication, not clinic choices. 
 * Inputs are validated (type, range, unknown keys refused) before any rule runs: an invalid input is an {@link IllegalArgumentException} the service maps to 400.
 */
public final class TransplantManagementInstruments {
    private TransplantManagementInstruments() {}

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

    static java.util.Set<String> antigens(String s) {
        java.util.Set<String> out = new java.util.TreeSet<>();
        for (String p : s.split(",")) if (!p.isBlank()) out.add(p.trim().toUpperCase(java.util.Locale.ROOT));
        return out;
    }

    static {

        reg("abo_hla_match", "Donor-recipient ABO compatibility and HLA mismatch count", "OPTN Policy (ABO blood type compatibility for organ allocation); HLA A, B, DR antigen mismatch (UNOS 0-6 mismatch grading)",
                "OPTN Policies (verify current version); HLA 6-antigen mismatch convention", "OPTN Policy 5 (organ allocation, ABO); Terasaki PI et al. Clin Transpl 1990 (HLA matching)",
                List.of("donor_abo", "recipient_abo", "donor_hla_a", "donor_hla_b", "donor_hla_dr", "recipient_hla_a", "recipient_hla_b", "recipient_hla_dr"), in -> {
            String d = str(in, "donor_abo", "O", "A", "B", "AB"), rc = str(in, "recipient_abo", "O", "A", "B", "AB");
            boolean identical = d.equals(rc);
            boolean compatible = identical || "O".equals(d) || "AB".equals(rc);
            int mm = 0;
            Map<String, Object> det = new LinkedHashMap<>();
            for (String locus : new String[] {"a", "b", "dr"}) {
                Set<String> donor = antigens(str(in, "donor_hla_" + locus)), rec = antigens(str(in, "recipient_hla_" + locus));
                if (donor.isEmpty() || donor.size() > 2 || rec.isEmpty() || rec.size() > 2) throw new IllegalArgumentException("each HLA locus needs one or two antigens");
                int n = 0;
                for (String x : donor) if (!rec.contains(x)) n++;
                det.put("mismatch_" + locus, n);
                mm += n;
            }
            det.put("aboRelation", identical ? "identical" : compatible ? "compatible" : "incompatible");
            List<String> f = new ArrayList<>();
            if (!compatible) f.add("abo_incompatible");
            return ev(mm, identical ? "abo_identical" : compatible ? "abo_compatible" : "abo_incompatible", f, det);
        });
    }
}
