package com.opeshealth.diagnostics.api;

import com.opeshealth.diagnostics.domain.LabOrder;
import com.opeshealth.diagnostics.domain.RadiologyStudy;
import java.util.List;

/** Wire format of the diagnostics API (OpenAPI schemas in openapi/opes-v1.json). Enumerations are lower-case strings as in the TypeScript app. */
public final class DiagnosticsDtos {
    private DiagnosticsDtos() {}

    public record LabOrderRequest(String patientId, String testCategory, String testName, String specimenType, String specimenStatus, String urgency, String clinicalIndication, String requestedBy) {}

    public record ResultDto(String parameter, String value, String unit, String referenceRange, String flag) {}

    public record NoteDto(String note, String notedBy, String notedAt) {}

    public record ResultsRequest(List<ResultDto> results, String interpretation, String performedBy) {}

    public record SpecimenRequest(String specimenStatus, String note) {}

    public record CancelRequest(String reason) {}

    public record LabOrderView(String id, String facilityId, String accessionNumber, String patientId, String patientName, String clinicNumber, String testCategory, String testName, String specimenType,
                               String specimenStatus, String urgency, String clinicalIndication, String requestedBy, String requestedAt, String collectedAt, String receivedAt, String completedAt,
                               String status, List<ResultDto> results, String interpretation, String performedBy, String verifiedBy, boolean hasCriticalResult, String cancelReason,
                               List<NoteDto> notes, long version) {}

    public record LabOrderPage(List<LabOrderView> items, String nextCursor) {}

    public record RadiologyRequest(String patientId, String studyType, String bodyPart) {}

    public record RadiologyCompleteRequest(String findings, String interpretation) {}

    public record RadiologyView(String id, String facilityId, String studyNumber, String patientId, String patientName, String studyType, String bodyPart, String orderedAt, String status,
                                String findings, String interpretation, String completedAt, long version) {}

    public record RadiologyPage(List<RadiologyView> items, String nextCursor) {}

    private static String s(java.time.Instant i) { return i == null ? null : i.toString(); }

    public static LabOrderView view(LabOrder o) {
        return new LabOrderView(o.id(), o.facilityId(), o.accessionNumber(), o.patientId(), o.patientName(), o.clinicNumber(), o.category().db(), o.testName(), o.specimenType().db(),
                o.specimenStatus().db(), o.urgency().db(), o.clinicalIndication(), o.requestedBy(), s(o.requestedAt()), s(o.collectedAt()), s(o.receivedAt()), s(o.completedAt()), o.status().db(),
                o.results().stream().map(r -> new ResultDto(r.parameter(), r.value(), r.unit(), r.referenceRange(), r.flag() == null ? null : r.flag().db())).toList(), o.interpretation(),
                o.performedBy(), o.verifiedByActor(), o.hasCritical(), o.cancelReason(), o.notes().stream().map(n -> new NoteDto(n.text(), n.notedBy(), s(n.notedAt()))).toList(), o.version());
    }

    public static RadiologyView view(RadiologyStudy r) {
        return new RadiologyView(r.id(), r.facilityId(), r.studyNumber(), r.patientId(), r.patientName(), r.type().db(), r.bodyPart(), s(r.orderedAt()), r.status().db(), r.findings(),
                r.interpretation(), s(r.completedAt()), r.version());
    }
}
