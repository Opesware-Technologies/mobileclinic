package com.opeshealth.device_interop.domain;

import java.time.Instant;
import java.util.List;

/**
 * Standard-neutral result of parsing an analyser message (HL7 v2.5.1 ORU^R01 or ASTM E1394 / CLSI LIS2-A2).
 * {@code accessionSource} records WHICH field carried the accession (for example "SPM-30", "OBR-3", "O.3") so a review can see how a match was made.
 */
public record ParsedLabMessage(String standard, String version, String controlId, String sender, List<Order> orders) {
    public static final String HL7V2 = "hl7v2";
    public static final String ASTM = "astm";

    public record Order(String accession, String accessionSource, List<String> patientIds, List<Result> results) {}

    /** One observation. {@code status} is the standard's result-status code: HL7 table 0085 (F final, C corrected, P preliminary, X not done ...) or ASTM E1394 R.9 (F, C, P, X, I ...). */
    public record Result(String code, String codingSystem, String name, String valueType, String value, String unit, String referenceRange, String abnormalFlag, String status, Instant observedAt) {
        public boolean isFinal() { return "F".equals(status); }
    }
}
