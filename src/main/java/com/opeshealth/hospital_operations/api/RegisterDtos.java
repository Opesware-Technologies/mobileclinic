package com.opeshealth.hospital_operations.api;

import com.opeshealth.hospital_operations.domain.Registers.CatalogueItem;
import com.opeshealth.hospital_operations.domain.Registers.FieldDef;
import com.opeshealth.hospital_operations.domain.Registers.RegisterRecord;
import com.opeshealth.hospital_operations.domain.Registers.StatusEvent;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** Wire types of the operational registers (D600). Form content lives in {@code payload}, shaped by the clinic's field definitions. */
public final class RegisterDtos {
    private RegisterDtos() {}

    public record FieldRequest(String name, String type, Boolean required, List<String> choices) {}
    public record ItemRequest(String code, String name, Boolean active, List<String> flow, List<FieldRequest> fields, BigDecimal minValue, BigDecimal maxValue, Boolean requiresReleaseCheck, Long version) {}
    public record ItemView(String id, String code, String name, boolean active, List<String> flow, List<FieldRequest> fields, BigDecimal minValue, BigDecimal maxValue, boolean requiresReleaseCheck, long version, String createdAt) {}
    public record ItemPage(List<ItemView> items, String nextCursor) {}

    public record RecordRequest(String facilityId, String kind, String title, String subjectRef, String occurredAt, BigDecimal quantity, String unit, Map<String, Object> payload, String linkedRecordId) {}
    public record RecordUpdate(String title, String subjectRef, String occurredAt, BigDecimal quantity, String unit, Map<String, Object> payload, Long version) {}
    public record TransitionRequest(String to, String note) {}
    public record RecordView(String id, String facilityId, String kind, String status, String title, String subjectRef, String occurredAt, BigDecimal quantity, String unit, Map<String, Object> payload, boolean flagged,
                             String linkedRecordId, String createdAt, String updatedAt, long version) {}
    public record RecordPage(List<RecordView> items, String nextCursor) {}
    public record StatusEventView(String fromStatus, String toStatus, String at, String actor, String note) {}
    public record HistoryView(List<StatusEventView> items) {}

    public record SummaryGroup(String kind, String status, String unit, long count, BigDecimal totalQuantity, long flaggedCount) {}
    public record SummaryView(String module, List<SummaryGroup> groups) {}
    public record TimedRecordView(String recordId, String kind, String status, String occurredAt, List<StatusEventView> transitions) {}
    public record TimedRecordPage(List<TimedRecordView> items, String nextCursor) {}

    static FieldRequest view(FieldDef f) { return new FieldRequest(f.name(), f.type(), f.required(), f.choices()); }

    static ItemView view(CatalogueItem i) {
        return new ItemView(i.id(), i.code(), i.name(), i.active(), i.flow(), i.fields().stream().map(RegisterDtos::view).toList(), i.minValue(), i.maxValue(), i.requiresReleaseCheck(), i.version(), i.createdAt().toString());
    }

    static RecordView view(RegisterRecord r) {
        return new RecordView(r.id(), r.facilityId(), r.kind(), r.status(), r.title(), r.subjectRef(), r.occurredAt().toString(), r.quantity(), r.unit(), r.payload(), r.flagged(), r.linkedRecordId(),
                r.createdAt().toString(), r.updatedAt().toString(), r.version());
    }

    static StatusEventView view(StatusEvent e) { return new StatusEventView(e.fromStatus(), e.toStatus(), e.at().toString(), e.actor(), e.note()); }
}
