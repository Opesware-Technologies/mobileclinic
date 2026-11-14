package com.opeshealth.orders_medication.domain;

/**
 * BR-009 pediatric dose arithmetic, ported 1:1 from {@code calculatePediatricDose} (src/lib/pediatricDose.ts).
 *
 * <p>CLINICAL-RISK: this is a PURE ARITHMETIC helper with NO safety limits. There is no maximum dose, no minimum weight and no input validation: negative,
 * zero, NaN and infinite inputs flow through exactly as they do in JavaScript. {@code concentrationMgPerMl} that is null, 0 or NaN (JavaScript falsy)
 * yields no millilitre figure. It must never be the only barrier before a dose reaches a patient; see {@link PrescribingGuard} (a placeholder, not wired).
 */
public final class PediatricDose {
    private PediatricDose() {}

    /** @param ml null when no usable concentration was given (TypeScript {@code undefined}) */
    public record Result(double mg, Double ml) {}

    public static Result calculate(double weightKg, double mgPerKg, Double concentrationMgPerMl) {
        double mg = weightKg * mgPerKg;
        boolean truthy = concentrationMgPerMl != null && concentrationMgPerMl != 0 && !Double.isNaN(concentrationMgPerMl);   // JavaScript truthiness of a number
        return new Result(mg, truthy ? mg / concentrationMgPerMl : null);
    }
}
