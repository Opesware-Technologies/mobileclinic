package com.opeshealth.specialties.domain;

import java.time.Instant;
import java.time.LocalDate;

/** TB DOTS enrolment (TypeScript TbDotsRecord). Enrol-only, as in the TypeScript; the vocabularies are its string literals verbatim (D480). */
public final class TbDots {
    private TbDots() {}

    public enum Phase {
        INTENSIVE("Intensive (2HRZE)"), CONTINUATION("Continuation (4HR)");
        private final String wire;
        Phase(String wire) { this.wire = wire; }
        public String wire() { return wire; }
        public static Phase fromWire(String s) {
            for (Phase p : values()) if (p.wire.equals(s)) return p;
            throw new IllegalArgumentException("invalid phase");
        }
    }

    public enum GeneXpert {
        MTB_DETECTED_RIF_SENSITIVE("MTB Detected / RIF Sensitive"), SMEAR_NEGATIVE_CLINICAL_TB("Smear Negative / Clinical TB");
        private final String wire;
        GeneXpert(String wire) { this.wire = wire; }
        public String wire() { return wire; }
        public static GeneXpert fromWire(String s) {
            for (GeneXpert g : values()) if (g.wire.equals(s)) return g;
            throw new IllegalArgumentException("invalid geneXpertStatus");
        }
    }

    public enum Status { ACTIVE, COMPLETED;
        public String db() { return name().toLowerCase(); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public record Record(String id, String facilityId, String patientId, LocalDate enrollmentDate, Phase phase, GeneXpert geneXpert, int adherencePct, Status status,
                         String enrolledByActor, Instant enrolledAt, long version) {
        public Record {
            if (enrollmentDate == null) throw new Programs.ProgramValidationException("enrollmentDate is required");
            if (phase == null) throw new Programs.ProgramValidationException("phase is required");
            if (geneXpert == null) throw new Programs.ProgramValidationException("geneXpertStatus is required");
            if (adherencePct < 0 || adherencePct > 100) throw new Programs.ProgramValidationException("adherencePct must be between 0 and 100");
            if (status == null) status = Status.ACTIVE;
        }
    }
}
