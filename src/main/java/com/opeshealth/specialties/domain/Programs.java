package com.opeshealth.specialties.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Antenatal and HIV/ART programme enrolments. The TypeScript only enrolled (no scoring, schedules or transitions), so only structural validation lives here (D38). */
public final class Programs {
    private Programs() {}

    public static class ProgramValidationException extends RuntimeException {
        public ProgramValidationException(String m) { super(m); }
    }

    public enum PregnancyStatus { ACTIVE, COMPLETED, TERMINATED;
        public String db() { return name().toLowerCase(); }
        public static PregnancyStatus fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum HivStatus { ACTIVE, LOST_TO_FOLLOWUP, TRANSFERRED, DECEASED;
        public String db() { return name().toLowerCase(); }
        public static HivStatus fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public record Pregnancy(String id, String facilityId, String patientId, LocalDate expectedDeliveryDate, int gravidity, int parity, PregnancyStatus status, List<String> riskFactors,
                            String enrolledByActor, Instant enrolledAt, long version) {
        public Pregnancy {
            if (expectedDeliveryDate == null) throw new ProgramValidationException("expectedDeliveryDate is required");
            if (gravidity < 0 || parity < 0) throw new ProgramValidationException("gravidity and parity cannot be negative");
            if (status == null) status = PregnancyStatus.ACTIVE;
            riskFactors = riskFactors == null ? List.of() : riskFactors.stream().filter(s -> s != null && !s.isBlank()).map(String::trim).toList();
        }
    }

    public record Hiv(String id, String facilityId, String patientId, LocalDate enrollmentDate, LocalDate artStartDate, String regimen, Long latestViralLoad, Long latestCd4, HivStatus status,
                      String enrolledByActor, Instant enrolledAt, long version) {
        public Hiv {
            if (enrollmentDate == null) throw new ProgramValidationException("enrollmentDate is required");
            if (regimen == null || regimen.isBlank()) throw new ProgramValidationException("regimen is required");
            if (latestViralLoad != null && latestViralLoad < 0 || latestCd4 != null && latestCd4 < 0) throw new ProgramValidationException("viral load and CD4 cannot be negative");
            if (status == null) status = HivStatus.ACTIVE;
        }
    }
}
