package com.opeshealth.patient_access.application;

/**
 * Public, read-only view of a patient for OTHER modules (the module's API; its domain classes are not visible to them).
 * Only what a clinical record needs to snapshot: identity and where the patient is registered.
 */
public record PatientSummary(String id, String facilityId, String clinicNumber, String fullName, int ageYears, String gender, String phone, String preferredLanguage) {}
