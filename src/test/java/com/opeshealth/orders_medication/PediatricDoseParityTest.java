package com.opeshealth.orders_medication;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.orders_medication.domain.PediatricDose;
import com.opeshealth.orders_medication.domain.PrescribingGuard;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** PARITY with TypeScript BR-009 (golden vectors produced by src/lib/pediatricDose.golden.test.ts), a mutation check, and the placeholder guard. */
class PediatricDoseParityTest {
    private static JsonNode vectors;

    @BeforeAll
    static void load() throws Exception {
        try (InputStream in = PediatricDoseParityTest.class.getResourceAsStream("/golden/pediatric-dose-vectors.json")) {
            assertThat(in).isNotNull();
            vectors = JsonMapper.builder().build().readTree(in).get("vectors");
        }
    }

    private static Double num(JsonNode n) { return n == null || n.isNull() ? null : (n.asString().equals("-0") ? Double.valueOf(-0.0) : Double.valueOf(n.asString())); }

    /** Bit-exact equality (distinguishes -0 from 0); all NaNs are equal. */
    private static boolean same(Double a, Double b) {
        if (a == null || b == null) return a == b;
        if (a.isNaN() && b.isNaN()) return true;
        return Double.doubleToLongBits(a) == Double.doubleToLongBits(b);
    }

    interface Calc { PediatricDose.Result apply(double w, double m, Double c); }

    private static int mismatches(Calc calc) {
        int bad = 0;
        for (JsonNode v : vectors) {
            var r = calc.apply(num(v.get("weightKg")), num(v.get("mgPerKg")), num(v.get("concentration")));
            if (!same(r.mg(), num(v.get("mg"))) || !same(r.ml(), num(v.get("ml")))) bad++;
        }
        return bad;
    }

    @Test
    void everyVectorMatchesTypeScriptExactly() {
        assertThat(vectors.size()).isGreaterThan(2000);
        assertThat(mismatches(PediatricDose::calculate)).isZero();
    }

    @Test
    void deliberateMutationsAreCaught() {
        // mutant 1: null-check instead of JavaScript truthiness (0 and NaN would produce a ml figure)
        assertThat(mismatches((w, m, c) -> { double mg = w * m; return new PediatricDose.Result(mg, c == null ? null : mg / c); })).isPositive();
        // mutant 2: wrong operator
        assertThat(mismatches((w, m, c) -> { double mg = w + m; return new PediatricDose.Result(mg, c == null || c == 0 || c.isNaN() ? null : mg / c); })).isPositive();
        // mutant 3: silent clamp of negatives (a defect the TypeScript does not have)
        assertThat(mismatches((w, m, c) -> { double mg = Math.max(0, w * m); return new PediatricDose.Result(mg, c == null || c == 0 || c.isNaN() ? null : mg / c); })).isPositive();
    }

    @Test
    void documentsThatThereAreNoSafetyLimits() {
        assertThat(PediatricDose.calculate(1000, 1000, null)).isEqualTo(new PediatricDose.Result(1_000_000, null));
        assertThat(PediatricDose.calculate(-5, 10, 2.0)).isEqualTo(new PediatricDose.Result(-50, -25.0));
        assertThat(PediatricDose.calculate(10, 10, 0.0).ml()).isNull();
    }

    @Test
    void defaultGuardIsFailOpenAndLogsEveryCall() {
        List<LogRecord> seen = new ArrayList<>();
        Logger log = Logger.getLogger("com.opeshealth.orders_medication.domain.LoggingNoGuard");
        Handler h = new Handler() { public void publish(LogRecord r) { seen.add(r); } public void flush() {} public void close() {} };
        log.addHandler(h);
        try {
            var v = PrescribingGuard.noGuard().check("med-1", 12.0, 1_000_000.0);   // an absurd dose is NOT blocked: no guard exists yet
            assertThat(v.outcome()).isEqualTo(PrescribingGuard.Outcome.NOT_CONFIGURED);
            assertThat(v.reason()).isEqualTo(PrescribingGuard.NO_GUARD_REASON).startsWith("NOT_CONFIGURED");
            assertThat(PrescribingGuard.Outcome.values()).containsExactly(PrescribingGuard.Outcome.NOT_CONFIGURED);   // it can never report ALLOWED
            assertThat(PrescribingGuard.noGuard().check(null, null, Double.NaN).outcome()).isEqualTo(PrescribingGuard.Outcome.NOT_CONFIGURED);
            assertThat(seen).hasSize(2);
            assertThat(seen.get(0).getLevel()).isEqualTo(java.util.logging.Level.WARNING);
        } finally {
            log.removeHandler(h);
        }
    }
}
