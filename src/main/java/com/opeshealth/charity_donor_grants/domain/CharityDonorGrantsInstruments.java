package com.opeshealth.charity_donor_grants.domain;

import com.opeshealth.charity_donor_grants.domain.CharityDonorGrants.Evaluation;
import com.opeshealth.charity_donor_grants.domain.CharityDonorGrants.Rule;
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
 * Published rules of module 57 (Blueprint 2.33). Each instrument cites its standard and edition; thresholds are those of the publication, not clinic choices. Tolerances and fund names are inputs; the module ships none.
 * Inputs are validated (type, range, unknown keys refused) before any rule runs: an invalid input is an {@link IllegalArgumentException} the service maps to 400.
 */
public final class CharityDonorGrantsInstruments {
    private CharityDonorGrantsInstruments() {}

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

        reg("restricted_fund_position", "Restricted fund position", "Fund accounting for restricted resources: IPSAS 23 Revenue from Non-Exchange Transactions (conditions and restrictions) and FASB ASC 958-205 (net assets with donor restrictions)",
                "IPSAS 23 (2006; superseded by IPSAS 47 for periods from 1 January 2026) and ASC 958; verify applicable framework", "IPSASB IPSAS 23 paras 44-55; FASB ASC 958-205-45",
                List.of("opening_balance", "receipts", "expenditures"), in -> {
            BigDecimal o = dec(in, "opening_balance", 0, 1e13), rc = dec(in, "receipts", 0, 1e13), x = dec(in, "expenditures", 0, 1e13);
            BigDecimal closing = o.add(rc).subtract(x).setScale(2, RoundingMode.HALF_UP);
            List<String> f = new ArrayList<>();
            if (closing.signum() < 0) f.add("overspent_restricted_fund");
            return new Evaluation(closing, closing.signum() < 0 ? "overspent" : closing.signum() == 0 ? "fully_utilised" : "funds_available", f, Map.of("totalAvailable", o.add(rc).setScale(2, RoundingMode.HALF_UP)));
        });
        reg("grant_burn_rate", "Grant spend against elapsed period", "Grant monitoring by planned versus actual expenditure (burn rate); tolerance is a grantor or clinic input", "Uniform Guidance 2 CFR 200.329 monitoring principle (verify grantor terms)",
                "2 CFR 200.329 Monitoring and reporting program performance; grantor agreement terms govern", List.of("grant_amount", "spent_to_date", "elapsed_period_pct", "tolerance_pct"), in -> {
            double g = dec(in, "grant_amount", 0.01, 1e13).doubleValue(), s = dec(in, "spent_to_date", 0, 1e13).doubleValue(), el = dec(in, "elapsed_period_pct", 0, 100).doubleValue(), tol = dec(in, "tolerance_pct", 0, 100).doubleValue();
            double spentPct = s * 100.0 / g;
            double gap = spentPct - el;
            List<String> f = new ArrayList<>();
            String band = gap > tol ? "overspending" : gap < -tol ? "underspending" : "within_tolerance";
            if (spentPct > 100) f.add("spent_exceeds_grant_amount");
            if (!"within_tolerance".equals(band)) f.add(band + "_against_plan");
            return new Evaluation(r(gap, 2), band, f, Map.of("spentPercent", r(spentPct, 2)));
        });
    }
}
