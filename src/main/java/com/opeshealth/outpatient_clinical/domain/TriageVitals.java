package com.opeshealth.outpatient_clinical.domain;

import java.time.Instant;

public record TriageVitals(String id, String preconsultId, String patientId, VitalSigns vitals, TriageScoring.Acuity acuity, String recordedBy, Instant recordedAt) {}
