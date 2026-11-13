package com.opeshealth.outpatient_clinical.domain;

import java.math.BigDecimal;

/** Formats numbers the way JavaScript template literals do ({@code 38} not {@code 38.0}) so alert and trigger texts stay byte-identical. */
final class JsNumber {
    private JsNumber() {}

    static String str(double d) {
        if (Double.isNaN(d)) return "NaN";
        if (Double.isInfinite(d)) return d > 0 ? "Infinity" : "-Infinity";
        return BigDecimal.valueOf(d).stripTrailingZeros().toPlainString();
    }
}
