package com.opeshealth.outpatient_clinical.domain;

import java.time.Instant;

/** One recorded set of vital signs for a patient, as recorded (D1570): missing values stay null. {@code source} is "triage" or "encounter". */
public record VitalsHistoryPoint(String source, String id, String facilityId, String patientId, VitalSigns vitals, String recordedBy, String recordedByRole, Instant recordedAt) {}
