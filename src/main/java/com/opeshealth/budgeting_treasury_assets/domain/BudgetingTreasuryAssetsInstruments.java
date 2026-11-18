package com.opeshealth.budgeting_treasury_assets.domain;

import com.opeshealth.budgeting_treasury_assets.domain.BudgetingTreasuryAssets.Evaluation;
import com.opeshealth.budgeting_treasury_assets.domain.BudgetingTreasuryAssets.Rule;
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
 * Published rules of module 56 (Blueprint 2.33). Each instrument cites its standard and edition; thresholds are those of the publication, not clinic choices. Rates, lives and amounts are inputs; the module ships none.
 * Inputs are validated (type, range, unknown keys refused) before any rule runs: an invalid input is an {@link IllegalArgumentException} the service maps to 400.
 */
public final class BudgetingTreasuryAssetsInstruments {
    private BudgetingTreasuryAssetsInstruments() {}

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

        reg("straight_line_depreciation", "Straight-line depreciation of a fixed asset", "IAS 16 Property, Plant and Equipment, paragraphs 50-62 (straight-line method)", "IAS 16 (IFRS Foundation, as amended; verify current)",
                "IFRS Foundation. IAS 16 Property, Plant and Equipment, paras 6, 50-62", List.of("cost", "residual_value", "useful_life_years", "years_elapsed"), in -> {
            BigDecimal cost = dec(in, "cost", 0, 1e13), residual = dec(in, "residual_value", 0, 1e13), life = dec(in, "useful_life_years", 0.01, 200), years = dec(in, "years_elapsed", 0, 200);
            if (residual.compareTo(cost) > 0) throw new IllegalArgumentException("residual_value cannot exceed cost");
            BigDecimal depreciable = cost.subtract(residual);
            BigDecimal annual = depreciable.divide(life, 4, RoundingMode.HALF_UP);
            BigDecimal accumulated = annual.multiply(years).min(depreciable).setScale(2, RoundingMode.HALF_UP);
            BigDecimal carrying = cost.subtract(accumulated).setScale(2, RoundingMode.HALF_UP);
            List<String> f = new ArrayList<>();
            boolean done = accumulated.compareTo(depreciable.setScale(2, RoundingMode.HALF_UP)) >= 0;
            if (done) f.add("fully_depreciated");
            return new Evaluation(carrying, done ? "fully_depreciated" : "in_service", f, Map.of("annualCharge", annual.setScale(2, RoundingMode.HALF_UP), "accumulatedDepreciation", accumulated));
        });
        reg("declining_balance_depreciation", "Diminishing-balance depreciation of a fixed asset", "IAS 16 paragraph 62 (diminishing balance method), fixed rate = 1 - (residual / cost)^(1 / life)", "IAS 16 (IFRS Foundation, as amended; verify current)",
                "IFRS Foundation. IAS 16 para 62; fixed-percentage formula per standard cost-accounting texts", List.of("cost", "residual_value", "useful_life_years", "years_elapsed"), in -> {
            double cost = dec(in, "cost", 0.01, 1e13).doubleValue(), residual = dec(in, "residual_value", 0.01, 1e13).doubleValue(), life = dec(in, "useful_life_years", 0.01, 200).doubleValue(), years = dec(in, "years_elapsed", 0, 200).doubleValue();
            if (residual > cost) throw new IllegalArgumentException("residual_value cannot exceed cost");
            double rate = 1.0 - Math.pow(residual / cost, 1.0 / life);
            double carrying = Math.max(residual, cost * Math.pow(1.0 - rate, years));
            List<String> f = new ArrayList<>();
            boolean done = years >= life;
            if (done) f.add("fully_depreciated");
            return new Evaluation(r(carrying, 2), done ? "fully_depreciated" : "in_service", f, Map.of("annualRatePercent", r(rate * 100, 4)));
        });
        reg("budget_variance", "Budget versus actual variance", "IPSAS 24 Presentation of Budget Information in Financial Statements (variance between final budget and actual)", "IPSAS 24 (IPSASB, 2006; verify current)",
                "IPSASB. IPSAS 24 Presentation of Budget Information in Financial Statements, paras 14-15", List.of("budget", "actual", "kind"), in -> {
            BigDecimal b = dec(in, "budget", 0, 1e13), a = dec(in, "actual", 0, 1e13);
            String kind = str(in, "kind", "expense", "income");
            BigDecimal variance = a.subtract(b).setScale(2, RoundingMode.HALF_UP);
            List<String> f = new ArrayList<>();
            boolean adverse = "expense".equals(kind) ? variance.signum() > 0 : variance.signum() < 0;
            if (adverse) f.add("adverse_variance");
            BigDecimal pct = b.signum() == 0 ? BigDecimal.ZERO : variance.multiply(BigDecimal.valueOf(100)).divide(b, 2, RoundingMode.HALF_UP);
            return new Evaluation(variance, adverse ? "adverse" : variance.signum() == 0 ? "on_budget" : "favourable", f, Map.of("variancePercentOfBudget", pct));
        });
    }
}
