package com.opeshealth.specialties.api.clinicforms;

import com.opeshealth.specialties.domain.clinicforms.ClinicForm;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Wire shapes of the Pass 11a specialty clinic forms (D536). */
public final class ClinicFormDtos {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private ClinicFormDtos() {}

    public record FormRequest(String patientId, String facilityId, String formType, String notes, JsonNode answers) {}
    public record FormUpdateRequest(String notes, JsonNode answers) {}
    public record FormView(String id, String facilityId, String patientId, String formType, String notes, JsonNode answers, String createdBy, String createdAt,
                           String updatedBy, String updatedAt, long version) {}
    public record FormPage(List<FormView> items, String nextCursor) {}
    public record TypeCount(String formType, long count) {}
    public record FormCounts(String from, String to, List<TypeCount> items) {}

    public static FormView view(ClinicForm f) {
        return new FormView(f.id(), f.facilityId(), f.patientId(), f.formType(), f.notes(), JSON.readTree(f.answersJson()), f.createdByActor(), f.createdAt().toString(),
                f.updatedByActor(), f.updatedAt().toString(), f.version());
    }
}
