package com.opeshealth.research_ctms.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Asynchronous category export jobs (flag {@code api.export_jobs}): the status machine, the clinic privacy configuration, small-cell suppression of aggregate counts and the short-lived signed download reference.
 * Pure. Ports the TypeScript {@code /api/exports/jobs} worker of server.ts with these differences (defects there): no defaulted IRB protocol or k, jobs expire and drop their payload, jobs can be cancelled, and the
 * download reference expires and is bound to tenant, job and requester (the TypeScript token was a permanent HMAC of job and uid).
 */
public final class CategoryExports {
    private CategoryExports() {}

    public enum Status {
        QUEUED, RUNNING, SUCCEEDED, FAILED, EXPIRED, CANCELLED;

        public String db() { return name().toLowerCase(Locale.ROOT); }

        public static Status fromDb(String s) { return valueOf(s.toUpperCase(Locale.ROOT)); }

        public boolean canMoveTo(Status next) {
            return switch (this) {
                case QUEUED -> next == RUNNING || next == CANCELLED || next == FAILED;
                case RUNNING -> next == SUCCEEDED || next == FAILED || next == CANCELLED;
                case SUCCEEDED -> next == EXPIRED;
                case FAILED, EXPIRED, CANCELLED -> false;
            };
        }

        public boolean terminal() { return this == FAILED || this == EXPIRED || this == CANCELLED; }
    }

    /** The five TypeScript research categories (ResearchExportCategory in src/types/index.ts). */
    public static final Set<String> CATEGORIES = Set.of("clinical_medicine_research", "ai_machine_learning_training", "drug_betterment_pharmacology", "epidemiological_surveillance", "health_economics_supply_chain");
    /** The TypeScript domains. */
    public static final Set<String> DOMAINS = Set.of("all_combined", "clinical_encounters", "patients_cohort", "pharmacy_dispensations");
    /** {@code fhir}: a FHIR R4 Bundle (type collection) of the released records, see {@link ResearchFhirBundle}; only datasets with a FHIR mapping accept it. */
    public static final Set<String> FORMATS = Set.of("json", "csv", "fhir");

    /** Failure codes stored on a failed job. None of them stores or returns any record. */
    public static final class Failure {
        private Failure() {}
        public static final String NO_RECORDS = "NO_RECORDS";
        public static final String ROW_LIMIT_EXCEEDED = "ROW_LIMIT_EXCEEDED";
        public static final String SIZE_LIMIT_EXCEEDED = "SIZE_LIMIT_EXCEEDED";
        public static final String K_ANONYMITY_REMOVED_ALL = "K_ANONYMITY_REMOVED_ALL";
        public static final String PHI_RESIDUAL_DETECTED = "PHI_RESIDUAL_DETECTED";
        public static final String SOURCE_REFUSED = "SOURCE_REFUSED";
        public static final String STUDY_SALT_MISSING = "STUDY_SALT_MISSING";
    }

    /** Clinic configuration. There is no default: an absent configuration makes every export refuse. */
    public record PrivacyConfig(int kThreshold, int smallCellThreshold, Integer maxRows, long version) {
        public PrivacyConfig {
            if (kThreshold < KAnonymity.MIN_K || kThreshold > 1000) throw new IllegalArgumentException("kThreshold must be between " + KAnonymity.MIN_K + " and 1000");
            if (smallCellThreshold < 1 || smallCellThreshold > 1000) throw new IllegalArgumentException("smallCellThreshold must be between 1 and 1000");
            if (maxRows != null && maxRows < 1) throw new IllegalArgumentException("maxRows must be positive");
        }
    }

    /** Aggregate counts with every cell below the threshold suppressed (value null, listed in {@code suppressedCells}). Zero cells are omitted entirely. */
    public static Map<String, Object> suppressSmallCells(Map<String, Long> counts, int threshold) {
        Map<String, Object> cells = new LinkedHashMap<>();
        java.util.List<String> suppressed = new java.util.ArrayList<>();
        new java.util.TreeMap<>(counts).forEach((k, v) -> {
            if (v == null || v <= 0) return;
            if (v < threshold) { cells.put(k, null); suppressed.add(k); } else cells.put(k, v);
        });
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("cells", cells);
        out.put("suppressedCells", suppressed);
        out.put("smallCellThreshold", threshold);
        return out;
    }

    /** Filename: category, date and a short job id only (never a facility, patient or actor). */
    public static String filename(String category, String jobId, Instant at, String format) {
        String day = at.toString().substring(0, 10);
        return "opes-" + category.replace('_', '-') + "-" + day + "-" + jobId.substring(0, Math.min(8, jobId.length())) + "." + ("fhir".equals(format) ? "fhir.json" : format);
    }

    public static String mimeType(String format) {
        if ("fhir".equals(format)) return "application/fhir+json;charset=utf-8";
        return "csv".equals(format) ? "text/csv;charset=utf-8" : "application/json;charset=utf-8";
    }

    /** RFC 4180 CSV of flat records with the given columns. */
    public static String csv(List<String> columns, List<Map<String, Object>> records) {
        StringBuilder sb = new StringBuilder(String.join(",", columns)).append("\r\n");
        for (Map<String, Object> r : records) {
            for (int i = 0; i < columns.size(); i++) {
                if (i > 0) sb.append(',');
                Object v = r.get(columns.get(i));
                String s = v == null ? "" : String.valueOf(v);
                if (s.startsWith("=") || s.startsWith("+") || s.startsWith("-") || s.startsWith("@")) s = "'" + s;   // spreadsheet formula injection
                if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) s = "\"" + s.replace("\"", "\"\"") + "\"";
                sb.append(s);
            }
            sb.append("\r\n");
        }
        return sb.toString();
    }

    // ---- signed download reference -----------------------------------------------------------------------------------------------------------------------------------
    /** The placeholder the configuration ships with; a reference is never signed with it. */
    public static final String PLACEHOLDER_SECRET = "OPES-SERVER-KMS-SECRET-2026";
    public static final int MIN_SECRET_LENGTH = 32;

    public static boolean usableSecret(String secret) {
        return secret != null && secret.length() >= MIN_SECRET_LENGTH && !secret.equals(PLACEHOLDER_SECRET);
    }

    /** {@code <expiryEpochSeconds>.<hex HMAC-SHA256(secret, tenant|job|actor|expiry)>}. Carries no identifier: tenant, job and actor are re-supplied by the verifier. */
    public static String sign(String secret, String tenantId, String jobId, String actorId, long expiresEpochSeconds) {
        if (!usableSecret(secret)) throw new IllegalStateException("download signing secret not configured");
        return expiresEpochSeconds + "." + StudyPseudonymizer.hmacHexUpper(secret, "export-download|" + tenantId + "|" + jobId + "|" + actorId + "|" + expiresEpochSeconds).toLowerCase(Locale.ROOT);
    }

    public enum RefCheck { VALID, MALFORMED, EXPIRED, BAD_SIGNATURE }

    public static RefCheck verify(String secret, String ref, String tenantId, String jobId, String actorId, Instant now) {
        if (!usableSecret(secret) || ref == null || ref.length() > 100) return RefCheck.MALFORMED;
        int dot = ref.indexOf('.');
        if (dot <= 0) return RefCheck.MALFORMED;
        long exp;
        try { exp = Long.parseLong(ref.substring(0, dot)); } catch (NumberFormatException e) { return RefCheck.MALFORMED; }
        String expected = sign(secret, tenantId, jobId, actorId, exp);
        if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), ref.getBytes(StandardCharsets.UTF_8))) return RefCheck.BAD_SIGNATURE;
        return now.getEpochSecond() >= exp ? RefCheck.EXPIRED : RefCheck.VALID;
    }
}
