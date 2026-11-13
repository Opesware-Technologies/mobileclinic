package com.opeshealth.orders_medication.domain;

import java.math.BigDecimal;

/** Formats numbers the way JavaScript template literals do ({@code 15} not {@code 15.0}) so generated texts stay byte-identical to the TypeScript app. */
final class JsNumber {
    private JsNumber() {}

    static String str(double d) {
        if (Double.isNaN(d)) return "NaN";
        if (Double.isInfinite(d)) return d > 0 ? "Infinity" : "-Infinity";
        return BigDecimal.valueOf(d).stripTrailingZeros().toPlainString();
    }
}
