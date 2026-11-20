package com.opeshealth.outpatient_clinical.domain;

import java.time.Instant;

/** One recorded set of vital signs for a patient, as recorded (D1570): missing values stay null. {@code source} is "triage" or "encounter". Triage points carry the NEWS2 inputs and stored evaluation (C-10); encounter points have none. */
public record VitalsHistoryPoint(String source, String id, String facilityId, String patientId, VitalSigns vitals, String recordedBy, String recordedByRole, Instant recordedAt,
                                 News2Observations observations, News2Outcome news2) {
    public VitalsHistoryPoint(String source, String id, String facilityId, String patientId, VitalSigns vitals, String recordedBy, String recordedByRole, Instant recordedAt) {
        this(source, id, facilityId, patientId, vitals, recordedBy, recordedByRole, recordedAt, null, null);
    }
}
