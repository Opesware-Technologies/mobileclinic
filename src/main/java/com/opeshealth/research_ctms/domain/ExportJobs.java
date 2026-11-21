package com.opeshealth.research_ctms.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * De-identified export JOB: state machine, request rules, payload checksum, record-count attestation and the residual-PHI scan (D135-D139). Pure.
 *
 * <p>The job produces a payload ARTEFACT RECORD and its checksum only. Nothing here (or anywhere in this module) transmits, downloads or releases data: {@link ReleasePort} is the named, disabled seam for that step
 * (owner decision, see {@code DisabledExportRelease}). States keep the TypeScript names (queued, running, completed, failed); the legal moves are queued to running, running to completed or failed.
 */
public final class ExportJobs {
    private ExportJobs() {}

    public static class ExportJobException extends RuntimeException {
        public ExportJobException(String m) { super(m); }
    }

    public enum Status {
        QUEUED, RUNNING, COMPLETED, FAILED;
        public String db() { return name().toLowerCase(Locale.ROOT); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase(Locale.ROOT)); }

        public boolean canMoveTo(Status next) {
            return switch (this) {
                case QUEUED -> next == RUNNING;
                case RUNNING -> next == COMPLETED || next == FAILED;
                case COMPLETED, FAILED -> false;
            };
        }
    }

    /** Failure codes recorded on a failed job (nothing identified is stored or released on any of them). */
    public static final class Failure {
        private Failure() {}
        public static final String NO_ELIGIBLE_FACILITY = "NO_ELIGIBLE_FACILITY";
        public static final String NO_RECORDS = "NO_RECORDS";
        public static final String K_ANONYMITY_REMOVED_ALL = "K_ANONYMITY_REMOVED_ALL";
        public static final String PHI_RESIDUAL_DETECTED = "PHI_RESIDUAL_DETECTED";
        public static final String RULE_BUDGET_EXCEEDED = "RULE_BUDGET_EXCEEDED";
    }

    public static final int MAX_FACILITIES = 100;

    /** What the requester states. Nothing is defaulted (TypeScript silently used IRB-2026-MINSANTE-084 and k = 5). */
    public record Request(String pipelineId, String irbProtocol, String intendedUse, int kAnonymityThreshold, Set<String> facilityIds) {
        public Request {
            if (pipelineId == null || pipelineId.isBlank()) throw new ExportJobException("pipelineId is required");
            if (irbProtocol == null || irbProtocol.isBlank() || irbProtocol.length() > 120) throw new ExportJobException("irbProtocol is required (at most 120 characters); there is no default protocol");
            if (intendedUse == null || intendedUse.isBlank() || intendedUse.length() > 300) throw new ExportJobException("intendedUse is required (at most 300 characters)");
            if (kAnonymityThreshold < KAnonymity.MIN_K) throw new ExportJobException("kAnonymityThreshold must be at least " + KAnonymity.MIN_K);
            if (facilityIds == null || facilityIds.isEmpty()) throw new ExportJobException("at least one facility is required");
            if (facilityIds.size() > MAX_FACILITIES) throw new ExportJobException("at most " + MAX_FACILITIES + " facilities per export");
            if (facilityIds.stream().anyMatch(f -> f == null || f.isBlank())) throw new ExportJobException("facility ids cannot be blank");
            facilityIds = Set.copyOf(new TreeSet<>(facilityIds));
        }
    }

    public record Job(String id, Request request, long pipelineVersion, List<String> includedFacilityIds, List<String> excludedFacilityIds, boolean crossFacility, String requestedBy, Instant requestedAt, Status status, Instant startedAt,
                      Instant finishedAt, String errorCode, String errorMessage, long version) {
        public Job {
            includedFacilityIds = List.copyOf(includedFacilityIds);
            excludedFacilityIds = List.copyOf(excludedFacilityIds);
        }

        public static Job queued(String id, Request request, long pipelineVersion, boolean crossFacility, String requestedBy, Instant at) {
            return new Job(id, request, pipelineVersion, List.of(), List.of(), crossFacility, requestedBy, at, Status.QUEUED, null, null, null, null, 1);
        }

        private Job to(Status next, Instant at) {
            if (!status.canMoveTo(next)) throw new ExportJobException("an export job cannot move from " + status.db() + " to " + next.db());
            return new Job(id, request, pipelineVersion, includedFacilityIds, excludedFacilityIds, crossFacility, requestedBy, requestedAt, next, next == Status.RUNNING ? at : startedAt, next == Status.RUNNING ? null : at, errorCode, errorMessage, version + 1);
        }

        public Job start(List<String> included, List<String> excluded, Instant at) {
            Job j = to(Status.RUNNING, at);
            return new Job(j.id, j.request, j.pipelineVersion, included, excluded, j.crossFacility, j.requestedBy, j.requestedAt, j.status, j.startedAt, null, null, null, j.version);
        }

        public Job complete(Instant at) { return to(Status.COMPLETED, at); }

        public Job fail(String code, String message, Instant at) {
            Job j = to(Status.FAILED, at);
            return new Job(j.id, j.request, j.pipelineVersion, j.includedFacilityIds, j.excludedFacilityIds, j.crossFacility, j.requestedBy, j.requestedAt, j.status, j.startedAt, j.finishedAt, code, message, j.version);
        }
    }

    /**
     * The payload artefact record. {@code recordCount} is the number of records actually in the payload and {@code recordsByFacility} adds up to it (the attestation, re-checked by the constructor and by the database);
     * {@code zeroPhiAttested} is true only when the residual scan found nothing. There is deliberately no field a consumer could use to fetch or send the payload.
     */
    public record Artefact(String jobId, String filename, String mimeType, long recordCount, long sourceRecordCount, long removedByKAnonymity, Map<String, Long> recordsByFacility, String checksumSha256, long byteSize,
                           boolean zeroPhiAttested, long residualPhiHits, String certificateId, String certificateStatus, String scrubbingLogId, Instant createdAt) {
        public Artefact {
            if (recordCount < 0 || sourceRecordCount < recordCount || removedByKAnonymity < 0) throw new ExportJobException("inconsistent record counts");
            if (recordsByFacility.values().stream().mapToLong(Long::longValue).sum() != recordCount) throw new ExportJobException("the per-facility counts must add up to the record count");
            if (checksumSha256 == null || !checksumSha256.matches("[0-9a-f]{64}")) throw new ExportJobException("a SHA-256 checksum is required");
            if (zeroPhiAttested && residualPhiHits != 0) throw new ExportJobException("zero PHI cannot be attested when identifiers were found");
            recordsByFacility = Map.copyOf(recordsByFacility);
        }
    }

    public static String sha256Hex(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String sha256Hex(String s) { return sha256Hex(s.getBytes(StandardCharsets.UTF_8)); }

    /** Certificate id derived from the real payload checksum (TypeScript: clock and Math.random). */
    public static String certificateId(String checksum) { return "CERT-HIPAA-" + checksum.substring(0, 12).toUpperCase(Locale.ROOT); }

    // ---- residual identifier scan --------------------------------------------------------------------------------------------
    private static final Pattern EMAIL = Pattern.compile("\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Z|a-z]{2,7}\\b");
    private static final Pattern PHONE = Pattern.compile("(?:\\+?237\\s?)?(?:6|2)[0-9]{2}[\\s.-]?[0-9]{2}[\\s.-]?[0-9]{2}[\\s.-]?[0-9]{2}\\b|\\b\\d{3}[-.\\s]\\d{3}[-.\\s]\\d{4}\\b");
    private static final Pattern NATIONAL_ID = Pattern.compile("\\b(?:INS-CMR-[A-Z0-9-]+|CM-[A-Z0-9-]+|CNI\\s?[0-9]{8,12})\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern DATE = Pattern.compile("\\b\\d{4}[-/.]\\d{1,2}[-/.]\\d{1,2}\\b|\\b\\d{1,2}[-/.]\\d{1,2}[-/.]\\d{2,4}\\b");
    /** A pseudonym token is {@code PREFIX-HEX64}; its digits must not be mistaken for a phone number. */
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9-]+-[0-9A-F]{64}");
    /** The pipeline id carried in every record is a system-generated UUID; its digit runs must not be mistaken for a phone number or date (a random false positive failed jobs intermittently). */
    private static final Pattern UUID = Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    /**
     * Counts identifier hits in every string of the records: e-mail, phone, national id and exact-date patterns, and any of the direct identifiers of the source patients (the needles). Pseudonym tokens are skipped. A
     * non-zero result means the payload must not be attested (and, in this module, is not stored).
     */
    public static long residualPhiHits(List<Map<String, Object>> records, Set<String> needles) {
        long[] hits = {0};
        Set<String> lower = new TreeSet<>();
        for (String n : needles) lower.add(n.toLowerCase(Locale.ROOT));
        for (Map<String, Object> r : records) walk(r, lower, hits);
        return hits[0];
    }

    private static void walk(Object v, Set<String> lowerNeedles, long[] hits) {
        if (v instanceof String s) {
            if (TOKEN.matcher(s).matches() || UUID.matcher(s).matches()) return;
            // tokens and UUIDs embedded in a larger string (a serialized FHIR bundle, a "Patient/PT-SH-..." reference) are masked too:
            // scanned whole, a random job id such as "...-804276301079" matched PHONE and failed jobs intermittently
            String masked = UUID.matcher(TOKEN.matcher(s).replaceAll(" ")).replaceAll(" ");
            for (Pattern p : List.of(EMAIL, PHONE, NATIONAL_ID, DATE)) { var m = p.matcher(masked); while (m.find()) hits[0]++; }
            String ls = masked.toLowerCase(Locale.ROOT);
            for (String n : lowerNeedles) if (ls.contains(n)) hits[0]++;
        } else if (v instanceof Map<?, ?> m) {
            m.values().forEach(x -> walk(x, lowerNeedles, hits));
        } else if (v instanceof List<?> l) {
            l.forEach(x -> walk(x, lowerNeedles, hits));
        }
    }

    // ---- the disabled release seam --------------------------------------------------------------------------------------------
    /** Thrown by every release attempt: transmitting or handing over an export is not enabled (owner decision, see docs/CLINICAL_REVIEW_TODO.md). */
    public static class ReleaseDisabledException extends RuntimeException {
        public ReleaseDisabledException() { super("export release is disabled: no data is transmitted or downloadable"); }
    }

    /**
     * The step that would hand a stored payload to a recipient (download link, SFTP, partner API). It exists ONLY as this named port with a disabled implementation. Enabling it needs an owner decision on recipients,
     * transport, signing key custody and approval; none of that is invented here.
     */
    public interface ReleasePort {
        void release(String tenantId, String jobId, String recipient);
    }
}
