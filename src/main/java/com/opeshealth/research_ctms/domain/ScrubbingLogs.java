package com.opeshealth.research_ctms.domain;

import java.time.Instant;
import java.util.List;

/**
 * Non-sensitive export scrubbing audit trail. Ports ScrubbingAuditLogEntry/recordScrubbingLog (types/index.ts:1413, offlineSqlEngine.ts:5778). The ledger is insert-only. TypeScript numbered entries from the
 * list length (101 + length), which repeats after any loss and is not unique across devices; the number now comes from a per-tenant, per-day counter that starts at 101 as before (D47).
 */
public final class ScrubbingLogs {
    private ScrubbingLogs() {}

    public static class ScrubbingValidationException extends RuntimeException {
        public ScrubbingValidationException(String m) { super(m); }
    }

    public enum Operation { RESEARCH_EXPORT_DOWNLOAD, RESEARCH_EXPORT_CLIPBOARD, PHARMACY_DATASET_DOWNLOAD, BATCH_PIPELINE_DOWNLOAD }

    public enum Category {
        CLINICAL_MEDICINE_RESEARCH, AI_MACHINE_LEARNING_TRAINING, DRUG_BETTERMENT_PHARMACOLOGY, EPIDEMIOLOGICAL_SURVEILLANCE, HEALTH_ECONOMICS_SUPPLY_CHAIN, PHARMACY_SAFE_HARBOR, PHARMACY_AUTHORIZED_IDENTIFIED, BATCH_CUSTOM_PIPELINE;
        public String db() { return name().toLowerCase(); }
        public static Category fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Format {
        JSON, CSV, SQL, JSONL, FHIR_JSON;
        public String db() { return name().toLowerCase(); }
        public static Format fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Validation { VERIFIED, NOT_APPLICABLE }

    private static String req(String v, String what) {
        if (v == null || v.isBlank()) throw new ScrubbingValidationException(what + " is required");
        return v.trim();
    }

    public record Entry(String logId, Instant occurredAt, Operation operation, Category category, String categoryLabel, Format format, long recordCount, long piiFieldsScrubbedCount, String complianceStandard,
                        List<String> rulesApplied, Validation validation, String certificateDigestShort, boolean zeroPhiAttested, String recordedByActor) {
        public Entry {
            if (operation == null || category == null || format == null || validation == null) throw new ScrubbingValidationException("operationType, selectedCategory, outputFormat and schemaValidationStatus are required");
            req(categoryLabel, "categoryLabel"); req(complianceStandard, "complianceStandard"); req(certificateDigestShort, "certificateDigestShort");
            if (recordCount < 0 || piiFieldsScrubbedCount < 0) throw new ScrubbingValidationException("counts cannot be negative");
            rulesApplied = rulesApplied == null ? List.of() : List.copyOf(rulesApplied);
            // PHI evidence: an entry may not attest "zero PHI" for an identified dataset
            if (zeroPhiAttested && category == Category.PHARMACY_AUTHORIZED_IDENTIFIED) throw new ScrubbingValidationException("an authorised identified export cannot attest zero PHI");
        }

        public static String logId(Instant at, long seq) {
            return "SCRUB-" + at.toString().substring(0, 10).replace("-", "") + "-" + seq;
        }
    }
}
