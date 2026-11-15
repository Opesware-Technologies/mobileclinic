package com.opeshealth.patient_access.application;

/** Public read model of the demographic fields an interoperability export needs (D592: FHIR Patient resource). Never the domain object. */
public record PatientDemographics(String id, String facilityId, String clinicNumber, String nationalHealthId, String fullName, int ageYears, String gender, String phone,
                                  String village, String region, String healthDistrict) {}
