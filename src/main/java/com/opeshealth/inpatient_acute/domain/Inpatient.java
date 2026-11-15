package com.opeshealth.inpatient_acute.domain;

import java.time.Instant;

/** Inpatient aggregates (checklist 14; BR-011). Lifecycle ports of admitPatient / dischargePatient / markBedClean (offlineSqlEngine.ts:3420-3490); differences in D35. */
public final class Inpatient {
    private Inpatient() {}

    public static class InpatientValidationException extends RuntimeException {
        public InpatientValidationException(String m) { super(m); }
    }

    private static void req(String v, String what) { if (v == null || v.isBlank()) throw new InpatientValidationException(what + " is required"); }

    public enum WardCategory { GENERAL, PEDIATRIC, MATERNITY, SURGICAL, ICU;
        public String db() { return name().toLowerCase(); }
        public static WardCategory fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum BedStatus { AVAILABLE, OCCUPIED, RESERVED, CLEANING;
        public String db() { return name().toLowerCase(); }
        public static BedStatus fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum AdmissionStatus { ADMITTED, DISCHARGED, TRANSFERRED;
        public String db() { return name().toLowerCase(); }
        public static AdmissionStatus fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public record Ward(String id, String facilityId, String name, WardCategory category, int capacity, long version) {
        public Ward {
            req(name, "ward name");
            if (category == null) throw new InpatientValidationException("ward category is required");
            if (capacity < 0) throw new InpatientValidationException("capacity cannot be negative");
        }
    }

    public record Bed(String id, String facilityId, String wardId, String label, BedStatus status, String currentAdmissionId, long version) {
        public Bed {
            req(label, "bed label");
            if (status == null) status = BedStatus.AVAILABLE;
        }

        /** Admission puts the bed to occupied. Unlike TypeScript (any bed, any status) only an available bed can be taken. */
        public Bed occupiedBy(String admissionId) {
            if (status != BedStatus.AVAILABLE) throw new InpatientValidationException("bed " + label + " is " + status.db() + ", not available");
            return new Bed(id, facilityId, wardId, label, BedStatus.OCCUPIED, admissionId, version);
        }

        /** Discharge puts the bed to cleaning (as TypeScript). */
        public Bed released() {
            return new Bed(id, facilityId, wardId, label, BedStatus.CLEANING, null, version);
        }

        /** Sanitised -> available. Unlike TypeScript, an occupied bed cannot be marked clean (it would orphan the admission). */
        public Bed cleaned() {
            if (status == BedStatus.OCCUPIED) throw new InpatientValidationException("an occupied bed cannot be marked clean");
            return new Bed(id, facilityId, wardId, label, BedStatus.AVAILABLE, null, version);
        }
    }

    public record Admission(String id, String facilityId, String patientId, String patientName, String wardId, String bedId, Instant admittedAt, String admittedBy, String admittedByActor,
                            String provisionalDiagnosis, AdmissionStatus status, Instant dischargedAt, String dischargedByActor, String summary, long version) {
        public Admission {
            req(provisionalDiagnosis, "provisional diagnosis");
            if (status == null) status = AdmissionStatus.ADMITTED;
        }

        /** Discharge stamps the time and summary. Only an admitted patient can be discharged and the summary is required (TypeScript accepted anything). */
        public Admission discharged(String summaryText, String actor, Instant now) {
            if (status != AdmissionStatus.ADMITTED) throw new InpatientValidationException("only an admitted patient can be discharged");
            req(summaryText, "discharge summary");
            return new Admission(id, facilityId, patientId, patientName, wardId, bedId, admittedAt, admittedBy, admittedByActor, provisionalDiagnosis, AdmissionStatus.DISCHARGED, now, actor, summaryText.trim(), version);
        }
    }

    public record NursingNote(String id, String facilityId, String admissionId, String nurseName, String recordedByActor, String vitalsJson, String observation, String interventions, Instant notedAt) {
        public NursingNote {
            req(observation, "observation");
            if (interventions == null) interventions = "";
        }
    }

    /** Unit of a critical-care flowsheet (TypeScript IcuNicuFlowsheetRecord.unitType, wave2SeedData.ts:39). */
    public enum UnitType { ICU, HDU, NICU;
        public String db() { return name(); }
        public static UnitType fromDb(String s) { return valueOf(s); }
    }

    /** Ventilator mode (TypeScript IcuNicuFlowsheetRecord.ventilatorMode). */
    public enum VentilatorMode { SIMV, CPAP, HFNC, ROOM_AIR;
        public String db() { return name(); }
        public static VentilatorMode fromDb(String s) { return valueOf(s); }
    }

    /**
     * One critical-care flowsheet entry, typed from the TypeScript IcuNicuFlowsheetRecord (seed-only there). Append-only. The scores (SOFA, APACHE II, RASS)
     * and the ventilator numbers are RECORDED values: the TypeScript has no score calculation and no valid range for them, so none is invented here
     * (ranges are a configurable placeholder in docs/CLINICAL_REVIEW_TODO.md). Only the enumerations and required text are validated.
     */
    public record Flowsheet(String id, String facilityId, UnitType unitType, String bedCode, String patientId, String patientName, int sofaScore, int apacheIiScore, int rassSedationScore,
                            VentilatorMode ventilatorMode, int fio2Pct, double peepCmH2o, boolean nicuPhototherapyActive, boolean kangarooMotherCare, int fluidBalanceMl24h,
                            String recordedByActor, Instant recordedAt) {
        public Flowsheet {
            if (unitType == null) throw new InpatientValidationException("unit type is required");
            if (ventilatorMode == null) throw new InpatientValidationException("ventilator mode is required");
            req(bedCode, "bed code");
            req(patientId, "patient");
            if (Double.isNaN(peepCmH2o) || Double.isInfinite(peepCmH2o)) throw new InpatientValidationException("peep must be a number");
        }
    }
}
