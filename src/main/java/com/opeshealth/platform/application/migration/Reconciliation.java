package com.opeshealth.platform.application.migration;

import com.opeshealth.platform.application.IdempotencyKeys;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Shared reconciliation framework for legacy-export importers (each module owns its importer and its mapping; this holds only the module-neutral report
 * shape and the checksum). Every source record ends in exactly one of three outcomes (imported, skipped because it already exists, rejected with a reason),
 * so {@code source == imported + skippedExisting + rejected} always holds, and an order-independent SHA-256 over the canonical text of the source side is
 * compared with the same canonical text read back from the database (a dry run reconciles the parsed records with themselves).
 */
public final class Reconciliation {
    private Reconciliation() {}

    public static final int MAX_RECORDS = 10_000;
    public static final int MAX_REPORTED_REJECTIONS = 200;
    public static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{1,120}");

    public record Rejection(String id, String reason) {}

    public record EntityReport(String entity, int source, int imported, int skippedExisting, int rejected, List<Rejection> rejections,
                               String sourceChecksum, String targetChecksum, boolean checksumMatch) {}

    /** {@code warnings}: cross-record findings that are not a per-record rejection (e.g. an invoice whose payments do not add up to what the legacy data says was paid). */
    public record Report(String runId, String module, boolean dryRun, String facilityId, List<EntityReport> entities, boolean reconciled, List<String> warnings) {
        public Report(String runId, String module, boolean dryRun, String facilityId, List<EntityReport> entities, boolean reconciled) {
            this(runId, module, dryRun, facilityId, entities, reconciled, List.of());
        }
    }

    /** Accumulates the outcome of one entity type while the importer walks its records. */
    public static final class EntityRun {
        private final String entity;
        private final int source;
        private final List<Rejection> rejections = new ArrayList<>();
        private final List<String> sourceLines = new ArrayList<>();
        private final List<String> targetLines = new ArrayList<>();
        private int imported;
        private int skipped;

        public EntityRun(String entity, int source) { this.entity = entity; this.source = source; }

        public void reject(String id, String reason) { rejections.add(new Rejection(id, reason == null || reason.isBlank() ? "invalid record" : readable(reason))); }

        /** Already present (or repeated inside this file): accounted for; both sides carry the same line so the checksum is unaffected. */
        public void skip(String sourceLine, String targetLine) { skipped++; sourceLines.add(sourceLine); targetLines.add(targetLine); }

        public void imported(String sourceLine, String targetLine) { imported++; sourceLines.add(sourceLine); targetLines.add(targetLine); }

        public int importedCount() { return imported; }

        public EntityReport finish() {
            String s = checksum(sourceLines), t = checksum(targetLines);
            return new EntityReport(entity, source, imported, skipped, rejections.size(),
                    List.copyOf(rejections.subList(0, Math.min(rejections.size(), MAX_REPORTED_REJECTIONS))), s, t, s.equals(t));
        }
    }

    public static boolean reconciled(List<EntityReport> entities) {
        return entities.stream().allMatch(e -> e.checksumMatch() && e.source() == e.imported() + e.skippedExisting() + e.rejected());
    }

    /** Order-independent: SHA-256 over the sorted per-record SHA-256 hashes. */
    public static String checksum(List<String> lines) {
        List<String> hashes = new ArrayList<>();
        for (String l : lines) hashes.add(IdempotencyKeys.sha256(l));
        Collections.sort(hashes);
        return IdempotencyKeys.sha256(String.join("\n", hashes));
    }

    private static final Pattern ENUM_MISS = Pattern.compile("No enum constant (?:[\\w$]+\\.)*([\\w$]+)\\.([\\w$]+)");

    /** {@code Enum.valueOf} failures name internal classes; the report shows the vocabulary and the offending value instead ("invalid value 'BOAT' for Category"). */
    static String readable(String reason) {
        java.util.regex.Matcher m = ENUM_MISS.matcher(reason);
        return m.find() ? "invalid value '" + m.group(2) + "' for " + m.group(1) : reason;
    }

    public static <T> List<T> nz(List<T> l) { return l == null ? List.of() : l; }

    public static String n(Object o) { return o == null ? "" : String.valueOf(o); }

    public static String blank(String s) { return s == null || s.isBlank() ? null : s; }

    public static void len(String s, int max, String field) {
        if (s != null && s.length() > max) throw new IllegalArgumentException(field + " is longer than " + max + " characters");
    }

    public static void required(String s, String field) {
        if (s == null || s.isBlank()) throw new IllegalArgumentException(field + " is required");
    }

    public static void validId(String id) {
        if (id == null || !ID.matcher(id).matches()) throw new IllegalArgumentException("invalid id");
    }

    /** Fails closed on oversize input so one request cannot hold a transaction open indefinitely. */
    public static void checkSizes(List<?>... lists) {
        for (List<?> l : lists) if (l != null && l.size() > MAX_RECORDS) throw new IllegalArgumentException("at most " + MAX_RECORDS + " records per entity per run; split the export");
    }
}
