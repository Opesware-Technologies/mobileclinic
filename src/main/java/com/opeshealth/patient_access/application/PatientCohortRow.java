package com.opeshealth.patient_access.application;

import java.time.Instant;
import java.util.List;

/**
 * Public, read-only cohort view of a patient for the research de-identification export (research_ctms). It carries the identifiers the exporter must scrub and the demographics it generalises; it is returned
 * only to a verified research caller and is never persisted or returned by any API.
 */
public record PatientCohortRow(String id, String facilityId, String clinicNumber, String nationalHealthId, String fullName, int ageYears, String gender, String phone, String village, String region, String healthDistrict,
                               String emergencyContact, List<String> knownAllergies, List<String> chronicConditions, Instant registeredAt) {}
