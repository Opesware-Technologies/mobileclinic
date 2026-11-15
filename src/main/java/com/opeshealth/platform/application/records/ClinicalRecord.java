package com.opeshealth.platform.application.records;

import java.time.Instant;

/** One stored generic clinical record (D512). {@code answersJson} is always a JSON object. */
public record ClinicalRecord(String id, String facilityId, String patientId, String linkedPatientId, String kind, String reference, String status, String outcome, Instant outcomeAt,
                             String answersJson, String notes, String recordedBy, Instant recordedAt, String updatedBy, Instant updatedAt, long version) {}
