package com.opeshealth.orders_medication.domain;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * C-14 pharmacist verification and dispense safety rules. Pure: no I/O and no clinical value. Severities come from the clinic's imported medication-safety dataset; which severities need an override
 * reason is clinic configuration ({@code opes.pharmacy.override-severities}, default every severity: verification required).
 */
public final class DispenseSafety {
    private DispenseSafety() {}

    /** An alert shown to the pharmacist. {@code key} is stable for the same finding (type + codes), so an override given on the review page matches it at verification. */
    public record Alert(String key, String type, String severity, String message, boolean overrideRequired) {}
    public record Override(String alertKey, String reason) {}

    /** Stable key of a finding: the same type and the same set of codes give the same key, whatever the order. */
    public static String key(String type, List<String> codes) {
        var sorted = new TreeSet<>(codes == null ? List.<String>of() : codes);
        return "a-" + UUID.nameUUIDFromBytes((type + "|" + String.join(",", sorted)).getBytes(StandardCharsets.UTF_8)).toString().substring(0, 18);
    }

    /** True when the severity needs a reason; "*" in the configured set means every severity. */
    public static boolean overrideRequired(String severity, Set<String> requiredSeverities) {
        return requiredSeverities.contains("*") || requiredSeverities.contains(severity == null ? "" : severity.toLowerCase());
    }

    /**
     * The alerts that still need a reason: every override-required alert without a non-blank reason (at least {@code minReasonLength} characters). An override for an alert that is not shown is
     * refused (a stale page), so the pharmacist always overrides what the server currently sees.
     */
    public static List<String> missingOverrides(List<Alert> alerts, List<Override> overrides, int minReasonLength) {
        Map<String, String> given = new java.util.HashMap<>();
        for (Override o : overrides == null ? List.<Override>of() : overrides) if (o != null && o.alertKey() != null) given.put(o.alertKey(), o.reason());
        List<String> missing = new ArrayList<>();
        for (Alert a : alerts) {
            if (!a.overrideRequired()) continue;
            String r = given.get(a.key());
            if (r == null || r.isBlank() || r.trim().length() < minReasonLength) missing.add(a.key());
        }
        return missing;
    }

    public static List<String> unknownOverrides(List<Alert> alerts, List<Override> overrides) {
        Set<String> shown = new java.util.HashSet<>();
        for (Alert a : alerts) shown.add(a.key());
        List<String> out = new ArrayList<>();
        for (Override o : overrides == null ? List.<Override>of() : overrides) if (o == null || o.alertKey() == null || !shown.contains(o.alertKey())) out.add(o == null ? null : o.alertKey());
        return out;
    }

    /** The undo window: open while {@code now} is before {@code dispensedAt + window}. A zero window disables undo. */
    public static boolean voidable(Instant dispensedAt, Instant now, Duration window) {
        return !window.isZero() && !window.isNegative() && now.isBefore(dispensedAt.plus(window));
    }

    /** Barcodes are compared after trimming; GS1 scanners may add a leading "]C1"/"]E0" symbology identifier, which is ignored. */
    public static String normaliseBarcode(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.length() > 3 && s.charAt(0) == ']') s = s.substring(3);
        return s.isEmpty() ? null : s;
    }
}
