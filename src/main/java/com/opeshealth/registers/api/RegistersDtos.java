package com.opeshealth.registers.api;

import com.opeshealth.registers.domain.Registers.*;
import java.util.List;
import java.util.Map;

public final class RegistersDtos {
    private RegistersDtos() {}

    public record RecordRequest(String formKey, String facilityId, String title, String subjectRef, Map<String, Object> data) {}
    public record RecordUpdate(String title, Map<String, Object> data, String status, Long expectedVersion) {}
    public record RecordView(String id, String formKey, String facilityId, String title, String subjectRef, Map<String, Object> data, String status, String createdBy, String createdAt, String updatedAt, long version) {}
    public record RecordPage(List<RecordView> items, String nextCursor) {}
    public record CatalogueRequest(String catalogueKey, String code, String labelEn, String labelFr) {}
    public record CatalogueView(String id, String catalogueKey, String code, String labelEn, String labelFr, boolean active, String createdAt) {}
    public record CataloguePage(List<CatalogueView> items, String nextCursor) {}
    public record CountRow(String formKey, String status, long count) {}
    public record Counts(String module, List<CountRow> items) {}

    static RecordView view(RegisterRecord r) {
        return new RecordView(r.id(), r.formKey(), r.facilityId(), r.title(), r.subjectRef(), r.data(), r.status(), r.createdBy(), r.createdAt().toString(), r.updatedAt().toString(), r.version());
    }

    static CatalogueView view(CatalogueEntry e) {
        return new CatalogueView(e.id(), e.catalogueKey(), e.code(), e.labelEn(), e.labelFr(), e.active(), e.createdAt().toString());
    }
}
