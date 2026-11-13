package com.opeshealth.orders_medication.domain;

/**
 * Deduction rule (BR-007). The TypeScript engine computed {@code max(0, stock - qty)}: it never went below zero but it hid the missing quantity.
 * The deducted amount is identical ({@code min(onHand, requested)}); the difference is that the shortfall is now reported, not discarded.
 */
public final class Dispensing {
    private Dispensing() {}

    public record Plan(int deduct, int missing) {}

    public static Plan plan(int onHand, int requested) {
        if (requested < 0 || onHand < 0) throw new StockLot.StockValidationException("quantities must be >= 0");
        int deduct = Math.min(onHand, requested);
        return new Plan(deduct, requested - deduct);
    }
}
