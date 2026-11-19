package com.opeshealth.outpatient_clinical.domain;

import java.time.Instant;

/** {@code observations}/{@code news2}: the NEWS2 inputs and the evaluation stored with the vitals (C-10); null on rows recorded before them or migrated. */
public record TriageVitals(String id, String preconsultId, String patientId, VitalSigns vitals, TriageScoring.Acuity acuity, String recordedBy, Instant recordedAt,
                           News2Observations observations, News2Outcome news2) {
    public TriageVitals(String id, String preconsultId, String patientId, VitalSigns vitals, TriageScoring.Acuity acuity, String recordedBy, Instant recordedAt) {
        this(id, preconsultId, patientId, vitals, acuity, recordedBy, recordedAt, null, null);
    }
}
