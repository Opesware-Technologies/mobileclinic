package com.opeshealth.specialties.domain.clinicforms;

import java.time.Instant;

/**
 * One specialty clinic form (Pass 11a, D536). The blueprint names the forms but lists no fields, so a record is the form type plus
 * free-text notes and an {@code answers} JSON object whose SHAPE only is validated (D537). No score, threshold or status is computed or invented.
 *
 * @param patientId null only for facility-level forms of the module (e.g. a dialysis water quality log); never null for patient forms
 */
public record ClinicForm(String id, String facilityId, String patientId, String formType, String notes, String answersJson,
                         String createdByActor, Instant createdAt, String updatedByActor, Instant updatedAt, long version) {
    public static final int MAX_NOTES = 10_000;
    public static final int MAX_ANSWERS_CHARS = 65_536;

    public ClinicForm {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("id is required");
        if (formType == null || formType.isBlank()) throw new IllegalArgumentException("formType is required");
        if (notes != null && notes.length() > MAX_NOTES) throw new IllegalArgumentException("notes too long");
        if (answersJson == null) answersJson = "{}";
        if (answersJson.length() > MAX_ANSWERS_CHARS) throw new IllegalArgumentException("answers too large");
        if (version < 1) throw new IllegalArgumentException("version must be >= 1");
    }
}
