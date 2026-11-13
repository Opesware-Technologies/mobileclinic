package com.opeshealth.patient_access.api;

import com.opeshealth.patient_access.application.PatientAccessException;
import com.opeshealth.patient_access.application.PatientAccessException.Kind;
import com.opeshealth.patient_access.domain.InsurancePolicy;
import com.opeshealth.patient_access.domain.InsuranceVerification;
import com.opeshealth.patient_access.domain.Patient;
import java.time.LocalDate;
import java.util.List;

/** Wire format of the patient_access API (OpenAPI schemas in openapi/opes-v1.json). Enumerations are lower-case strings as in the TypeScript app. */
public final class PatientAccessDtos {
    private PatientAccessDtos() {}

    public record Coordinates(double lat, double lng) {}

    public record PatientInput(String facilityId, String nationalHealthId, String fullName, Integer age, String gender, String phone, String village,
                               String region, String healthDistrict, Coordinates coordinates, String emergencyContact, List<String> knownAllergies,
                               List<String> chronicConditions, String preferredLanguage) {}

    public record PatientView(String id, String facilityId, String clinicNumber, String nationalHealthId, String fullName, int age, String gender,
                              String phone, String village, String region, String healthDistrict, Coordinates coordinates, String emergencyContact,
                              List<String> knownAllergies, List<String> chronicConditions, String preferredLanguage, String registeredAt, long version) {}

    public record PatientPage(List<PatientView> items, String nextCursor) {}

    public record ArchiveRequest(String reason) {}

    public record ClinicNumberRequest(String clinicNumber, String reason) {}

    public record NumberingView(String prefix, long start) {}

    public record NumberingRequest(String prefix, Long start) {}

    public record PolicyPage(List<PolicyView> items, String nextCursor) {}

    public record VerificationPage(List<VerificationView> items, String nextCursor) {}

    public record PolicyInput(String patientId, String provider, String policyNumber, String groupNumber, String expiryDate, String coverageLevel, String status) {}

    public record PolicyView(String id, String facilityId, String patientId, String provider, String policyNumber, String groupNumber, String expiryDate,
                             String coverageLevel, String status, String lastVerifiedAt, long version) {}

    public record VerifyRequest(String offlineOverrideReason) {}

    public record VerificationView(String id, String policyId, String timestamp, String status, String message, String verifiedBy, boolean isOfflineOverride) {}

    // ---- mapping -------------------------------------------------------------------------------------------------

    public static Patient toDraft(PatientInput in) {
        try {
            if (in.age() == null) throw new PatientAccessException(Kind.INVALID, "age is required");
            if (in.gender() == null) throw new PatientAccessException(Kind.INVALID, "gender is required");
            return new Patient(null, in.facilityId(), null, blankToNull(in.nationalHealthId()), in.fullName(), in.age(), Patient.Gender.fromDb(in.gender()),
                    in.phone(), in.village(), blankToNull(in.region()), blankToNull(in.healthDistrict()),
                    in.coordinates() == null ? null : new Patient.Coordinates(in.coordinates().lat(), in.coordinates().lng()), blankToNull(in.emergencyContact()),
                    in.knownAllergies(), in.chronicConditions(), in.preferredLanguage() == null ? null : Patient.Language.fromDb(in.preferredLanguage()), null, 0);
        } catch (IllegalArgumentException | Patient.PatientValidationException e) {
            throw new PatientAccessException(Kind.INVALID, e.getMessage());
        }
    }

    public static PatientView view(Patient p) {
        return new PatientView(p.id(), p.facilityId(), p.clinicNumber(), p.nationalHealthId(), p.fullName(), p.ageYears(), p.gender().db(), p.phone(), p.village(),
                p.region(), p.healthDistrict(), p.coordinates() == null ? null : new Coordinates(p.coordinates().lat(), p.coordinates().lng()), p.emergencyContact(),
                p.knownAllergies(), p.chronicConditions(), p.preferredLanguage() == null ? null : p.preferredLanguage().db(), p.registeredAt().toString(), p.version());
    }

    public static InsurancePolicy toDraft(PolicyInput in) {
        try {
            if (in.expiryDate() == null) throw new PatientAccessException(Kind.INVALID, "expiryDate is required");
            if (in.provider() == null || in.coverageLevel() == null || in.status() == null) throw new PatientAccessException(Kind.INVALID, "provider, coverageLevel and status are required");
            return new InsurancePolicy(null, null, in.patientId(), InsurancePolicy.Provider.fromLabel(in.provider()), in.policyNumber(), blankToNull(in.groupNumber()),
                    LocalDate.parse(in.expiryDate()), InsurancePolicy.CoverageLevel.fromLabel(in.coverageLevel()), InsurancePolicy.Status.fromDb(in.status()), null, 0);
        } catch (IllegalArgumentException | java.time.format.DateTimeParseException | Patient.PatientValidationException e) {
            throw new PatientAccessException(Kind.INVALID, e.getMessage());
        }
    }

    public static PolicyView view(InsurancePolicy p) {
        return new PolicyView(p.id(), p.facilityId(), p.patientId(), p.provider().label(), p.policyNumber(), p.groupNumber(), p.expiryDate().toString(),
                p.coverageLevel().label(), p.status().db(), p.lastVerifiedAt() == null ? null : p.lastVerifiedAt().toString(), p.version());
    }

    public static VerificationView view(InsuranceVerification v) {
        return new VerificationView(v.id(), v.policyId(), v.verifiedAt().toString(), v.status().db(), v.message(), v.verifiedBy(), v.offlineOverride());
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s; }
}
