package com.opeshealth.inpatient_acute.domain.paediatrics;

import java.util.List;

/**
 * LMS growth z-score arithmetic (module 24). The method is Cole TJ, Green PJ, "Smoothing reference centile curves: the LMS method and penalized likelihood", Stat Med 1992;11:1305-1319,
 * as applied by the WHO Child Growth Standards (WHO 2006, Technical Report "WHO Child Growth Standards: Methods and development", Geneva 2006; and WHO Reference 2007 for 5-19 years):
 * <pre>  z = ((y / M)^L - 1) / (L * S)   for L != 0,        z = ln(y / M) / S   for L = 0.</pre>
 * Optional restricted adjustment beyond +/-3 SD (WHO 2006 Methods, "Computation of z-scores outside +/-3 SD", used for weight-for-age and BMI-for-age): with SDk = M (1 + L S k)^(1/L),
 * z > 3  gives  3 + (y - SD3) / (SD3 - SD2);   z &lt; -3  gives  -3 + (y - SD-3) / (SD-2 - SD-3).
 * NO L, M or S value lives in the source: the tables are imported by the clinic (docs/CERTIFICATION_REGISTER.md rows PAED-001..PAED-005).
 */
public final class Lms {
    private Lms() {}

    public record Row(double x, double l, double m, double s) {}

    public record Point(double l, double m, double s, boolean interpolated) {}

    public static final class OutOfRange extends RuntimeException {
        public OutOfRange(String message) { super(message); }
    }

    /** Validates an imported table: at least 2 rows, x strictly increasing and non-negative, M and S positive, all values finite. Returns the problem or null. */
    public static String validate(List<Row> rows) {
        if (rows == null || rows.size() < 2) return "at least 2 rows are required";
        if (rows.size() > 20000) return "too many rows (max 20000)";
        double prev = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            if (!Double.isFinite(r.x()) || !Double.isFinite(r.l()) || !Double.isFinite(r.m()) || !Double.isFinite(r.s())) return "row " + (i + 1) + " has a value that is not a finite number";
            if (r.x() < 0) return "row " + (i + 1) + ": age must be 0 or more";
            if (r.x() <= prev) return "row " + (i + 1) + ": age must be strictly increasing";
            if (r.m() <= 0) return "row " + (i + 1) + ": M must be positive";
            if (r.s() <= 0) return "row " + (i + 1) + ": S must be positive";
            prev = r.x();
        }
        return null;
    }

    /** The L, M, S at age x: an exact row, or the linear interpolation of the two neighbouring rows. Outside the table is refused (never extrapolated). */
    public static Point at(List<Row> rows, double x) {
        if (rows.isEmpty()) throw new OutOfRange("the reference table is empty");
        Row first = rows.get(0), last = rows.get(rows.size() - 1);
        if (x < first.x() || x > last.x()) throw new OutOfRange("age " + x + " is outside the imported table (" + first.x() + " to " + last.x() + ")");
        int lo = 0, hi = rows.size() - 1;
        while (hi - lo > 1) {
            int mid = (lo + hi) >>> 1;
            if (rows.get(mid).x() <= x) lo = mid; else hi = mid;
        }
        Row a = rows.get(lo), b = rows.get(hi);
        if (x == a.x()) return new Point(a.l(), a.m(), a.s(), false);
        if (x == b.x()) return new Point(b.l(), b.m(), b.s(), false);
        double f = (x - a.x()) / (b.x() - a.x());
        return new Point(a.l() + f * (b.l() - a.l()), a.m() + f * (b.m() - a.m()), a.s() + f * (b.s() - a.s()), true);
    }

    public static double z(Point p, double y, boolean tailAdjustment) {
        if (!(y > 0) || !Double.isFinite(y)) throw new IllegalArgumentException("the measurement must be a positive number");
        double z = raw(p, y);
        if (!tailAdjustment || Math.abs(z) <= 3) return z;
        if (z > 3) {
            double sd3 = sd(p, 3), sd2 = sd(p, 2);
            return 3 + (y - sd3) / (sd3 - sd2);
        }
        double sd3n = sd(p, -3), sd2n = sd(p, -2);
        return -3 + (y - sd3n) / (sd2n - sd3n);
    }

    static double raw(Point p, double y) {
        if (p.l() == 0) return Math.log(y / p.m()) / p.s();
        return (Math.pow(y / p.m(), p.l()) - 1) / (p.l() * p.s());
    }

    /** The measurement at k standard deviations (the inverse of {@link #raw}). */
    public static double sd(Point p, int k) {
        if (p.l() == 0) return p.m() * Math.exp(p.s() * k);
        return p.m() * Math.pow(1 + p.l() * p.s() * k, 1 / p.l());
    }
}
