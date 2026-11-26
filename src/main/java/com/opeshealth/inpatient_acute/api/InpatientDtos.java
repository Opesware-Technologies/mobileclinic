package com.opeshealth.inpatient_acute.api;

import com.opeshealth.inpatient_acute.domain.Inpatient.*;
import java.time.Instant;
import java.util.List;

/** Wire format of the inpatient_acute API (OpenAPI schemas in openapi/opes-v1.json). Enumerations are lower-case strings as in the TypeScript app. */
public final class InpatientDtos {
    private InpatientDtos() {}

    public record WardRequest(String facilityId, String name, String category, int capacity) {}
    public record WardView(String id, String facilityId, String name, String category, int capacity, long version) {}
    public record WardPage(List<WardView> items, String nextCursor) {}

    public record BedRequest(String label) {}
    public record BedView(String id, String facilityId, String wardId, String label, String status, String currentAdmissionId, long version) {}
    public record BedPage(List<BedView> items, String nextCursor) {}

    public record AdmissionRequest(String patientId, String bedId, String wardId, String provisionalDiagnosis, String admittedBy) {}
    public record DischargeRequest(String summary) {}
    public record AdmissionView(String id, String facilityId, String patientId, String patientName, String wardId, String bedId, String admittedAt, String admittedBy, String provisionalDiagnosis,
                                String status, String dischargedAt, String summary, long version) {}
    public record AdmissionPage(List<AdmissionView> items, String nextCursor) {}

    public record NursingNoteRequest(String nurseName, Object vitals, String observation, String interventions) {}
    /** Nurse audit: {@code nurseName} is only the display label sent by the client; {@code recordedBy} is the authenticated actor who recorded the round (additive field). */
    public record NursingNoteView(String id, String admissionId, String nurseName, Object vitals, String observation, String interventions, String notedAt, String recordedBy) {}
    public record NursingNotePage(List<NursingNoteView> items, String nextCursor) {}

    public record FlowsheetRequest(String unitType, String bedCode, String patientId, Integer sofaScore, Integer apacheIiScore, Integer rassSedationScore, String ventilatorMode, Integer fio2Pct, Double peepCmH2o,
                                   Boolean nicuPhototherapyActive, Boolean kangarooMotherCare, Integer fluidBalanceMl24h) {}
    public record FlowsheetView(String id, String facilityId, String unitType, String bedCode, String patientId, String patientName, int sofaScore, int apacheIiScore, int rassSedationScore,
                                String ventilatorMode, int fio2Pct, double peepCmH2o, boolean nicuPhototherapyActive, boolean kangarooMotherCare, int fluidBalanceMl24h, String recordedAt) {}
    public record FlowsheetPage(List<FlowsheetView> items, String nextCursor) {}

    private static String s(Instant i) { return i == null ? null : i.toString(); }

    public static WardView view(Ward w) { return new WardView(w.id(), w.facilityId(), w.name(), w.category().db(), w.capacity(), w.version()); }
    public static BedView view(Bed b) { return new BedView(b.id(), b.facilityId(), b.wardId(), b.label(), b.status().db(), b.currentAdmissionId(), b.version()); }
    public static AdmissionView view(Admission a) {
        return new AdmissionView(a.id(), a.facilityId(), a.patientId(), a.patientName(), a.wardId(), a.bedId(), s(a.admittedAt()), a.admittedBy(), a.provisionalDiagnosis(), a.status().db(), s(a.dischargedAt()), a.summary(), a.version());
    }
    public static NursingNoteView view(NursingNote n, tools.jackson.databind.json.JsonMapper mapper) {
        Object vitals = null;
        if (n.vitalsJson() != null) vitals = mapper.readTree(n.vitalsJson());
        return new NursingNoteView(n.id(), n.admissionId(), n.nurseName(), vitals, n.observation(), n.interventions(), s(n.notedAt()), n.recordedByActor());
    }
    public static FlowsheetView view(Flowsheet f) {
        return new FlowsheetView(f.id(), f.facilityId(), f.unitType().db(), f.bedCode(), f.patientId(), f.patientName(), f.sofaScore(), f.apacheIiScore(), f.rassSedationScore(), f.ventilatorMode().db(),
                f.fio2Pct(), f.peepCmH2o(), f.nicuPhototherapyActive(), f.kangarooMotherCare(), f.fluidBalanceMl24h(), s(f.recordedAt()));
    }
}
