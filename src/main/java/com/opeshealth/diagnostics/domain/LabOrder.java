package com.opeshealth.diagnostics.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Laboratory order (checklist 12; BR-012). The lifecycle methods are pure ports of the TypeScript engine:
 * updateSpecimenStatus (offlineSqlEngine.ts:3816), recordLabResult (3856) and cancelLabOrder (3892), with the deliberate differences listed in D34.
 */
public record LabOrder(String id, String facilityId, String accessionNumber, String patientId, String patientName, String clinicNumber, Category category, String testName,
                       SpecimenType specimenType, SpecimenStatus specimenStatus, Urgency urgency, String clinicalIndication, String requestedBy, String requestedByActor,
                       Instant requestedAt, Instant collectedAt, Instant receivedAt, Instant completedAt, Status status, List<Result> results, String interpretation,
                       String performedBy, String performedByActor, String verifiedByActor, boolean hasCritical, String cancelReason, List<Note> notes, long version) {

    public enum Category { HEMATOLOGY, PARASITOLOGY, BIOCHEMISTRY, MICROBIOLOGY, SEROLOGY, URINALYSIS;
        public String db() { return name().toLowerCase(); }
        public static Category fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum SpecimenType { BLOOD, SERUM, URINE, SPUTUM, SWAB, STOOL, CSF;
        public String db() { return name().toLowerCase(); }
        public static SpecimenType fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum SpecimenStatus { PENDING_COLLECTION, COLLECTED, RECEIVED, PROCESSING, COMPLETED, REJECTED;
        public String db() { return name().toLowerCase(); }
        public static SpecimenStatus fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Urgency { ROUTINE, URGENT, STAT_EMERGENCY;
        public String db() { return name().toLowerCase(); }
        public static Urgency fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Status { PENDING, IN_PROGRESS, COMPLETED, CANCELLED;
        public String db() { return name().toLowerCase(); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Flag { NORMAL, HIGH, LOW, CRITICAL;
        public String db() { return name().toLowerCase(); }
        public static Flag fromDb(String s) { return s == null ? null : valueOf(s.toUpperCase()); }
    }

    /** One result line. The flag is supplied by the technician (TypeScript never computed it from the reference range). */
    public record Result(String parameter, String value, String unit, String referenceRange, Flag flag) {
        public Result {
            if (parameter == null || parameter.isBlank()) throw new DiagnosticsValidationException("result parameter is required");
            if (value == null || unit == null || referenceRange == null) throw new DiagnosticsValidationException("result value, unit and referenceRange are required");
        }
    }

    public record Note(String text, String notedBy, Instant notedAt) {}

    public LabOrder {
        if (testName == null || testName.isBlank()) throw new DiagnosticsValidationException("testName is required");
        if (category == null || specimenType == null) throw new DiagnosticsValidationException("testCategory and specimenType are required");
        if (urgency == null) urgency = Urgency.ROUTINE;
        if (clinicalIndication == null) clinicalIndication = "";
        results = results == null ? List.of() : List.copyOf(results);
        notes = notes == null ? List.of() : List.copyOf(notes);
    }

    private boolean open() { return status == Status.PENDING || status == Status.IN_PROGRESS; }

    /**
     * Specimen workflow step, exactly as TypeScript: the specimen status is always set; 'collected' stamps collectedAt and 'received' stamps receivedAt only the FIRST time
     * (and move the order to in_progress); 'processing' moves it to in_progress. Any other status only sets the specimen status. Transitions are not restricted (as in
     * TypeScript) except that a completed or cancelled order can no longer be changed (D34).
     */
    public LabOrder withSpecimenStatus(SpecimenStatus s, Instant now, String note, String actor) {
        if (!open()) throw new DiagnosticsValidationException("the order is " + status.db() + " and can no longer change");
        if (s == null) throw new DiagnosticsValidationException("specimen status is required");
        Instant col = collectedAt, rec = receivedAt;
        Status st = status;
        if (s == SpecimenStatus.COLLECTED && collectedAt == null) { col = now; st = Status.IN_PROGRESS; }
        else if (s == SpecimenStatus.RECEIVED && receivedAt == null) { rec = now; st = Status.IN_PROGRESS; }
        else if (s == SpecimenStatus.PROCESSING) { st = Status.IN_PROGRESS; }
        List<Note> n = notes;
        if (note != null && !note.isBlank()) { n = new ArrayList<>(notes); n.add(new Note(note.trim(), actor, now)); }
        return new LabOrder(id, facilityId, accessionNumber, patientId, patientName, clinicNumber, category, testName, specimenType, s, urgency, clinicalIndication, requestedBy, requestedByActor,
                requestedAt, col, rec, completedAt, st, results, interpretation, performedBy, performedByActor, verifiedByActor, hasCritical, cancelReason, n, version);
    }

    /** Records the results: specimen and order become completed. {@code hasCritical} = any result flagged critical (TypeScript only mentioned it in an audit line). */
    public LabOrder withResults(List<Result> r, String interp, String performedByName, String performedActor, String verifierActor, Instant now) {
        if (!open()) throw new DiagnosticsValidationException("the order is " + status.db() + "; results cannot be recorded (amendments are not supported yet)");
        if (r == null || r.isEmpty()) throw new DiagnosticsValidationException("at least one result is required");
        boolean critical = r.stream().anyMatch(x -> x.flag() == Flag.CRITICAL);
        return new LabOrder(id, facilityId, accessionNumber, patientId, patientName, clinicNumber, category, testName, specimenType, SpecimenStatus.COMPLETED, urgency, clinicalIndication, requestedBy,
                requestedByActor, requestedAt, collectedAt, receivedAt, now, Status.COMPLETED, r, interp, performedByName, performedActor, verifierActor, critical, cancelReason, notes, version);
    }


    /**
     * Result ENTRY under the release workflow (D1052): the results are stored but the order is NOT completed and has no verifier; a separate release makes it final.
     * Results can be entered only once; a later change is a correction version, never an overwrite.
     */
    public LabOrder withEnteredResults(List<Result> r, String interp, String performedByName, String performedActor, Instant now) {
        if (!open()) throw new DiagnosticsValidationException("the order is " + status.db() + "; results cannot be entered");
        if (!results.isEmpty()) throw new DiagnosticsValidationException("results were already entered; a change after entry needs a correction once released");
        if (r == null || r.isEmpty()) throw new DiagnosticsValidationException("at least one result is required");
        boolean critical = r.stream().anyMatch(x -> x.flag() == Flag.CRITICAL);
        return new LabOrder(id, facilityId, accessionNumber, patientId, patientName, clinicNumber, category, testName, specimenType, SpecimenStatus.PROCESSING, urgency, clinicalIndication, requestedBy,
                requestedByActor, requestedAt, collectedAt, receivedAt, null, Status.IN_PROGRESS, r, interp, performedByName, performedActor, null, critical, cancelReason, notes, version);
    }

    /** Entered but not yet released. */
    public boolean awaitingRelease() { return status == Status.IN_PROGRESS && !results.isEmpty() && verifiedByActor == null; }

    /** Release by the verifier (D1052): the order is completed and carries the verifier. */
    public LabOrder released(String verifierActor, Instant now) {
        if (!awaitingRelease()) throw new DiagnosticsValidationException("only an order with entered, unreleased results can be released");
        return new LabOrder(id, facilityId, accessionNumber, patientId, patientName, clinicNumber, category, testName, specimenType, SpecimenStatus.COMPLETED, urgency, clinicalIndication, requestedBy,
                requestedByActor, requestedAt, collectedAt, receivedAt, now, Status.COMPLETED, results, interpretation, performedBy, performedByActor, verifierActor, hasCritical, cancelReason, notes, version);
    }

    /** Cancels an open order: order cancelled, specimen rejected. The reason has its own field (TypeScript overwrote the interpretation with it). */
    public LabOrder cancelled(String reason) {
        if (!open()) throw new DiagnosticsValidationException("only a pending or in-progress order can be cancelled");
        return new LabOrder(id, facilityId, accessionNumber, patientId, patientName, clinicNumber, category, testName, specimenType, SpecimenStatus.REJECTED, urgency, clinicalIndication, requestedBy,
                requestedByActor, requestedAt, collectedAt, receivedAt, completedAt, Status.CANCELLED, results, interpretation, performedBy, performedByActor, verifiedByActor, hasCritical,
                reason == null || reason.isBlank() ? null : reason.trim(), notes, version);
    }

    public static class DiagnosticsValidationException extends RuntimeException {
        public DiagnosticsValidationException(String m) { super(m); }
    }
}
