package com.opeshealth.specialties.api;

import com.opeshealth.specialties.domain.Programs.*;
import java.util.List;

/** Wire format of the specialties API (OpenAPI schemas in openapi/opes-v1.json). Enumerations are lower-case strings as in the TypeScript app. */
public final class SpecialtiesDtos {
    private SpecialtiesDtos() {}

    public record PregnancyRequest(String patientId, String expectedDeliveryDate, int gravidity, int parity, String status, List<String> riskFactors) {}
    public record PregnancyView(String id, String facilityId, String patientId, String expectedDeliveryDate, int gravidity, int parity, String status, List<String> riskFactors, String enrolledAt, long version) {}
    public record PregnancyPage(List<PregnancyView> items, String nextCursor) {}

    public record HivRequest(String patientId, String enrollmentDate, String artStartDate, String regimen, Long latestViralLoad, Long latestCd4, String status) {}
    public record HivView(String id, String facilityId, String patientId, String enrollmentDate, String artStartDate, String regimen, Long latestViralLoad, Long latestCd4, String status, String enrolledAt, long version) {}
    public record HivPage(List<HivView> items, String nextCursor) {}

    public static PregnancyView view(Pregnancy p) {
        return new PregnancyView(p.id(), p.facilityId(), p.patientId(), p.expectedDeliveryDate().toString(), p.gravidity(), p.parity(), p.status().db(), p.riskFactors(), p.enrolledAt().toString(), p.version());
    }

    public static HivView view(Hiv h) {
        return new HivView(h.id(), h.facilityId(), h.patientId(), h.enrollmentDate().toString(), h.artStartDate() == null ? null : h.artStartDate().toString(), h.regimen(), h.latestViralLoad(), h.latestCd4(),
                h.status().db(), h.enrolledAt().toString(), h.version());
    }
}
