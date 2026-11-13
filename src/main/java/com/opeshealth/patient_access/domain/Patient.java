package com.opeshealth.patient_access.domain;

import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * Patient aggregate (checklist module 1). Ported 1:1 from the TypeScript {@code Patient} interface; no fields invented.
 * Validation mirrors the database CHECK constraints so failures are reported as domain errors, not SQL errors.
 */
public record Patient(
        String id,
        String facilityId,
        String clinicNumber,
        String nationalHealthId,
        String fullName,
        int ageYears,
        Gender gender,
        String phone,
        String village,
        String region,
        String healthDistrict,
        Coordinates coordinates,
        String emergencyContact,
        List<String> knownAllergies,
        List<String> chronicConditions,
        Language preferredLanguage,
        Instant registeredAt,
        long version) {

    public enum Gender { MALE, FEMALE, OTHER;
        public String db() { return name().toLowerCase(); }
        public static Gender fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    /** Languages used by the app (types/index.ts Language). */
    public enum Language { EN, FR, ES, PIDGIN, FULFULDE;
        public String db() { return name().toLowerCase(); }
        public static Language fromDb(String s) { return s == null ? null : valueOf(s.toUpperCase()); }
    }

    public record Coordinates(double lat, double lng) {
        public Coordinates {
            if (lat < -90 || lat > 90 || lng < -180 || lng > 180) {
                throw new PatientValidationException("coordinates out of range");
            }
        }
    }

    public Patient {
        if (fullName == null || fullName.isBlank()) throw new PatientValidationException("fullName is required");
        if (ageYears < 0 || ageYears > 150) throw new PatientValidationException("age must be between 0 and 150");
        if (gender == null) throw new PatientValidationException("gender is required");
        if (phone == null || phone.isBlank()) throw new PatientValidationException("phone is required");
        if (village == null || village.isBlank()) throw new PatientValidationException("village is required");
        knownAllergies = clean(knownAllergies);
        chronicConditions = clean(chronicConditions);
    }

    private static List<String> clean(List<String> in) {
        if (in == null) return List.of();
        for (String s : in) {
            if (s == null || s.isBlank()) throw new PatientValidationException("list entries must not be blank");
        }
        return List.copyOf(in);
    }

    public Set<String> allergySet() { return Set.copyOf(knownAllergies); }

    public static class PatientValidationException extends RuntimeException {
        public PatientValidationException(String m) { super(m); }
    }
}
