package com.opeshealth.specialties.api.forms;

import com.opeshealth.specialties.application.forms.SpecialtyFormsRepository.Activity;
import com.opeshealth.specialties.domain.forms.SpecialtyForms.FormRecord;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Wire format shared by the specialty clinic modules (OpenAPI: SpecialtyFormRecord*, scripts/generate-openapi.py typed_11a_c). */
public final class SpecialtyFormsDtos {
    private SpecialtyFormsDtos() {}
    private static final JsonMapper JSON = JsonMapper.builder().build();

    public record FormRequest(String patientId, String facilityId, String formType, String notes, JsonNode answers, String regimenId) {}
    public record RevisionRequest(String notes, JsonNode answers, String regimenId) {}
    public record FormView(String id, String facilityId, String patientId, String formType, String notes, JsonNode answers, String regimenId, String recordedBy, String recordedAt,
                           String updatedBy, String updatedAt, long version) {}
    public record FormPage(List<FormView> items, String nextCursor) {}
    public record TypeCountView(String formType, long count) {}
    public record ActivityView(String from, String to, List<TypeCountView> byFormType, long distinctPatients) {}

    public static FormView view(FormRecord r) {
        return new FormView(r.id(), r.facilityId(), r.patientId(), r.formType(), r.notes(), JSON.readTree(r.answersJson()), r.regimenId(), r.recordedByActor(), r.recordedAt().toString(),
                r.updatedByActor(), r.updatedAt().toString(), r.version());
    }

    public static ActivityView view(String from, String to, Activity a) {
        return new ActivityView(from, to, a.byFormType().stream().map(c -> new TypeCountView(c.formType(), c.count())).toList(), a.distinctPatients());
    }
}
