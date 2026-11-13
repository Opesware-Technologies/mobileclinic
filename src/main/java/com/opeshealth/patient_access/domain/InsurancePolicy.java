package com.opeshealth.patient_access.domain;

import java.time.Instant;
import java.time.LocalDate;

/** Patient insurance policy (checklist 1/52). Ported 1:1 from TypeScript {@code PatientInsurancePolicy}. */
public record InsurancePolicy(
        String id, String facilityId, String patientId, Provider provider, String policyNumber, String groupNumber,
        LocalDate expiryDate, CoverageLevel coverageLevel, Status status, Instant lastVerifiedAt, long version) {

    /** types/index.ts InsuranceProvider. */
    public enum Provider {
        CNPS("CNPS"), AXA_MANSARD("AXA Mansard"), ORANGE_ASSURANCE("Orange Assurance"), MTN_SAVE("MTN Save"),
        ALLIANZ("Allianz"), NSIA("NSIA"), CHANAS("Chanas");
        private final String label;
        Provider(String label) { this.label = label; }
        public String label() { return label; }
        public static Provider fromLabel(String s) {
            for (Provider p : values()) if (p.label.equals(s)) return p;
            throw new IllegalArgumentException("unknown provider " + s);
        }
    }

    public enum CoverageLevel { STANDARD("Standard"), PREMIUM("Premium"), VIP("VIP");
        private final String label;
        CoverageLevel(String l) { label = l; }
        public String label() { return label; }
        public static CoverageLevel fromLabel(String s) {
            for (CoverageLevel c : values()) if (c.label.equals(s)) return c;
            throw new IllegalArgumentException("unknown coverage level " + s);
        }
    }

    public enum Status { ACTIVE, EXPIRED, SUSPENDED, PENDING_VERIFICATION;
        public String db() { return name().toLowerCase(); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public InsurancePolicy {
        if (patientId == null || patientId.isBlank()) throw new Patient.PatientValidationException("patientId is required");
        if (provider == null) throw new Patient.PatientValidationException("provider is required");
        if (policyNumber == null || policyNumber.isBlank()) throw new Patient.PatientValidationException("policyNumber is required");
        if (expiryDate == null) throw new Patient.PatientValidationException("expiryDate is required");
        if (coverageLevel == null) throw new Patient.PatientValidationException("coverageLevel is required");
        if (status == null) throw new Patient.PatientValidationException("status is required");
    }
}
