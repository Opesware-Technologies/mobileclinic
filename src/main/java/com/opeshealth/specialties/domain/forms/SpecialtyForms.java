package com.opeshealth.specialties.domain.forms;

import java.time.Instant;
import java.util.Set;

/**
 * Specialty clinic form records (Pass 11a, D524-D535). The blueprint names the forms of each specialty module but lists no fields,
 * so a record carries the blueprint form code, optional free-text notes and a JSON object of answers that is validated for SHAPE only.
 * No clinical rule, score, threshold or status machine lives here (owner rule: none is invented).
 */
public final class SpecialtyForms {
    private SpecialtyForms() {}

    public static final int MAX_NOTES = 4000;

    public static class FormValidationException extends RuntimeException {
        public FormValidationException(String m) { super(m); }
    }

    /**
     * One recorded form. {@code patientId} is null only for a form type the module declares as facility-level (not about a patient).
     * {@code regimenId} is used by oncology only: a reference to the clinic-configured regimen catalogue, never a regimen definition.
     */
    public record FormRecord(String id, String facilityId, String patientId, String formType, String notes, String answersJson, String regimenId,
                             String recordedByActor, Instant recordedAt, String updatedByActor, Instant updatedAt, long version) {
        public FormRecord {
            if (formType == null || formType.isBlank()) throw new FormValidationException("formType is required");
            if (notes != null) {
                notes = notes.strip();
                if (notes.isEmpty()) notes = null;
                else if (notes.length() > MAX_NOTES) throw new FormValidationException("notes too long (max " + MAX_NOTES + ")");
            }
            if (answersJson == null || answersJson.isBlank()) answersJson = "{}";
            if (regimenId != null && regimenId.isBlank()) regimenId = null;
        }

        public FormRecord revise(String newNotes, String newAnswersJson, String newRegimenId, String actor, Instant at) {
            return new FormRecord(id, facilityId, patientId, formType, newNotes, newAnswersJson, newRegimenId, recordedByActor, recordedAt, actor, at, version + 1);
        }
    }

    /** Fails when {@code formType} is not one of the module's blueprint form codes. */
    public static void requireKnownType(Set<String> known, String formType) {
        if (formType == null || !known.contains(formType)) throw new FormValidationException("unknown formType; allowed: " + new java.util.TreeSet<>(known));
    }
}
