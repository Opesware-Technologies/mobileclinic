package com.opeshealth.outpatient_clinical.api;

import com.opeshealth.outpatient_clinical.application.EncounterService;
import com.opeshealth.outpatient_clinical.application.OutpatientException;
import com.opeshealth.outpatient_clinical.application.OutpatientException.Kind;
import com.opeshealth.outpatient_clinical.application.OutpatientRepository;
import com.opeshealth.outpatient_clinical.application.TriageService;
import com.opeshealth.outpatient_clinical.domain.ClinicalDecisionSupport;
import com.opeshealth.outpatient_clinical.domain.ClinicalValidationException;
import com.opeshealth.outpatient_clinical.domain.Encounter;
import com.opeshealth.outpatient_clinical.domain.FollowUp;
import com.opeshealth.outpatient_clinical.domain.Preconsult;
import com.opeshealth.outpatient_clinical.domain.TriageScoring;
import com.opeshealth.outpatient_clinical.domain.TriageVitals;
import com.opeshealth.outpatient_clinical.domain.VitalSigns;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Wire format of the outpatient_clinical API (OpenAPI schemas in openapi/opes-v1.json). Enumerations are lower-case strings as in the TypeScript app. */
public final class OutpatientDtos {
    private OutpatientDtos() {}

    public record VitalsDto(Double systolicBp, Double diastolicBp, Double heartRate, Double respiratoryRate, Double temperatureC, Double spO2Percent, Double bloodGlucoseMgDl, Double weightKg) {}

    public record TriageRequest(String patientId, String reasonForVisit, List<String> symptoms, String symptomNotes, Integer durationValue, String durationUnit, Boolean tookPriorMedication,
                                String priorMedicationDetails, Integer painScore, VitalsDto vitals) {}

    public record ScoreView(int score, String acuity, String label, List<String> triggers, String rationale, String recommendedAction) {}

    public record AlertView(String type, String severity, String title, String message, String recommendation, List<String> triggeredBy, String notice) {}

    public record PreconsultView(String id, String facilityId, String patientId, String patientName, String clinicNumber, String reasonForVisit, List<String> symptoms, String symptomNotes,
                                 int durationValue, String durationUnit, boolean tookPriorMedication, String priorMedicationDetails, int painScore, String triageAcuity, String status,
                                 String createdAt) {}

    public record TriageVitalsView(String id, String recordedBy, String recordedAt, String acuity, VitalsDto vitals) {}

    public record TriageOutcomeView(PreconsultView preconsult, TriageVitalsView vitals, ScoreView score, List<AlertView> alerts, boolean alertsEnabled, int scorePolicyVersion, String scorePolicyLabel, int alertsPolicyVersion, String alertsPolicyLabel) {}

    public record QueueEntryView(PreconsultView preconsult, TriageVitalsView latestVitals) {}

    public record QueuePage(List<QueueEntryView> items, String nextCursor) {}

    public record AlertRequest(VitalsDto vitals, Integer age) {}

    public record AlertsView(List<AlertView> alerts, int policyVersion, String policyLabel) {}

    public record PrescribedItemDto(String medicationId, String medicationName, String dosage, String frequency, Integer durationDays, Integer quantityDispensed, String instructions) {}

    public record LabTestDto(String testName, String result, String conductedAt, String notes) {}

    public record EncounterRequest(String patientId, String preconsultId, String clinicianName, String clinicianRole, String chiefComplaint, String examinationNotes, String primaryDiagnosis,
                                   String secondaryDiagnosis, VitalsDto vitals, List<LabTestDto> labTests, List<PrescribedItemDto> prescriptions, Boolean followUpRequired, String followUpDate,
                                   String followUpReason, String encounterNotes) {}

    public record EncounterView(String id, String facilityId, String patientId, String patientName, String clinicNumber, String preconsultId, String clinicianName, String clinicianRole,
                                String date, String chiefComplaint, String examinationNotes, String primaryDiagnosis, String secondaryDiagnosis, VitalsDto vitals, List<LabTestDto> labTests,
                                List<PrescribedItemDto> prescriptions, boolean followUpRequired, String followUpDate, String followUpReason, String encounterNotes, String createdAt) {}

    public record VitalsHistoryPointView(String source, String id, String facilityId, String patientId, String recordedBy, String recordedByRole, String recordedAt, VitalsDto vitals) {}

    public record VitalsHistoryPage(List<VitalsHistoryPointView> items, String nextCursor) {}

    public record EncounterPage(List<EncounterView> items, String nextCursor) {}

    public record NoteView(String text, String notedBy, String notedAt) {}

    public record FollowUpView(String id, String facilityId, String patientId, String patientName, String patientPhone, String encounterId, String origin, String dueDate, String reason,
                               String assignedStaff, String status, String lastContactedAt, List<NoteView> notes, long version) {}

    public record FollowUpPage(List<FollowUpView> items, String nextCursor) {}

    public record RecordedView(EncounterView encounter, FollowUpView followUp, int closedVisits) {}

    public record StatusRequest(String status, String note) {}

    public record BulkRequest(List<String> patientIds, String dueDate, String reason, String assignedStaff, String groupName, String note) {}

    public record BulkResult(List<FollowUpView> items) {}

    // ---- input mapping (domain validation errors become 400s) ------------------------------------------------------------
    static VitalSigns vitals(VitalsDto d) {
        try {
            return d == null ? null : new VitalSigns(d.systolicBp(), d.diastolicBp(), d.heartRate(), d.respiratoryRate(), d.temperatureC(), d.spO2Percent(), d.bloodGlucoseMgDl(), d.weightKg());
        } catch (ClinicalValidationException e) {
            throw new OutpatientException(Kind.INVALID, e.getMessage());
        }
    }

    public static TriageService.TriageInput triage(TriageRequest r) {
        if (r.durationValue() == null || r.durationUnit() == null || r.painScore() == null || r.tookPriorMedication() == null) {
            throw new OutpatientException(Kind.INVALID, "durationValue, durationUnit, painScore and tookPriorMedication are required");
        }
        try {
            return new TriageService.TriageInput(r.patientId(), r.reasonForVisit(), r.symptoms(), r.symptomNotes(), r.durationValue(), Preconsult.DurationUnit.fromDb(r.durationUnit()),
                    r.tookPriorMedication(), r.priorMedicationDetails(), r.painScore(), vitals(r.vitals()));
        } catch (IllegalArgumentException e) {
            throw new OutpatientException(Kind.INVALID, "invalid durationUnit");
        }
    }

    public static EncounterService.EncounterInput encounter(EncounterRequest r) {
        try {
            if (r.clinicianRole() == null) throw new OutpatientException(Kind.INVALID, "clinicianRole is required");
            List<Encounter.LabTest> labs = r.labTests() == null ? List.of() : r.labTests().stream()
                    .map(l -> new Encounter.LabTest(l.testName(), l.result(), l.conductedAt() == null ? null : Instant.parse(l.conductedAt()), l.notes())).toList();
            List<Encounter.PrescribedItem> rx = r.prescriptions() == null ? List.of() : r.prescriptions().stream()
                    .map(p -> new Encounter.PrescribedItem(p.medicationId(), p.medicationName(), p.dosage(), p.frequency(), p.durationDays() == null ? -1 : p.durationDays(),
                            p.quantityDispensed() == null ? -1 : p.quantityDispensed(), p.instructions())).toList();
            return new EncounterService.EncounterInput(r.patientId(), r.preconsultId(), r.clinicianName(), Encounter.ClinicianRole.fromDb(r.clinicianRole()), r.chiefComplaint(), r.examinationNotes(),
                    r.primaryDiagnosis(), r.secondaryDiagnosis(), vitals(r.vitals()), labs, rx, Boolean.TRUE.equals(r.followUpRequired()),
                    r.followUpDate() == null || r.followUpDate().isBlank() ? null : LocalDate.parse(r.followUpDate()), r.followUpReason(), r.encounterNotes());
        } catch (ClinicalValidationException | IllegalArgumentException | java.time.format.DateTimeParseException e) {
            throw new OutpatientException(Kind.INVALID, e.getMessage() == null ? "invalid request" : e.getMessage());
        }
    }

    // ---- output mapping -------------------------------------------------------------------------------------------------------
    static VitalsDto dto(VitalSigns v) { return v == null ? null : new VitalsDto(v.systolicBp(), v.diastolicBp(), v.heartRate(), v.respiratoryRate(), v.temperatureC(), v.spO2Percent(), v.bloodGlucoseMgDl(), v.weightKg()); }

    static ScoreView view(TriageScoring.Result r) { return new ScoreView(r.score(), r.acuity().db(), r.label(), r.triggers(), r.rationale(), r.recommendedAction()); }

    static AlertView view(ClinicalDecisionSupport.Alert a) { return new AlertView(a.type().db(), a.severity().db(), a.title(), a.message(), a.recommendation(), a.triggeredBy(), a.notice()); }

    static PreconsultView view(Preconsult p) {
        return new PreconsultView(p.id(), p.facilityId(), p.patientId(), p.patientName(), p.clinicNumber(), p.reasonForVisit(), p.symptoms(), p.symptomNotes(), p.durationValue(), p.durationUnit().db(),
                p.tookPriorMedication(), p.priorMedicationDetails(), p.painScore(), p.acuity().db(), p.status().db(), p.createdAt().toString());
    }

    static TriageVitalsView view(TriageVitals v) { return v == null ? null : new TriageVitalsView(v.id(), v.recordedBy(), v.recordedAt().toString(), v.acuity().db(), dto(v.vitals())); }

    static TriageOutcomeView view(TriageService.TriageOutcome o) {
        return new TriageOutcomeView(view(o.preconsult()), view(o.vitals()), view(o.score()), o.alerts().stream().map(OutpatientDtos::view).toList(), o.alertsEnabled(), o.scorePolicyVersion(), o.scorePolicyLabel(), o.alertsPolicyVersion(), o.alertsPolicyLabel());
    }

    static QueuePage view(OutpatientRepository.Page<OutpatientRepository.QueueEntry> p) {
        return new QueuePage(p.items().stream().map(e -> new QueueEntryView(view(e.preconsult()), e.latestVitals().map(OutpatientDtos::view).orElse(null))).toList(), p.nextCursor());
    }

    static EncounterView view(Encounter e) {
        return new EncounterView(e.id(), e.facilityId(), e.patientId(), e.patientName(), e.clinicNumber(), e.preconsultId(), e.clinicianName(), e.clinicianRole().db(), e.date().toString(), e.chiefComplaint(),
                e.examinationNotes(), e.primaryDiagnosis(), e.secondaryDiagnosis(), dto(e.vitals()),
                e.labTests().stream().map(l -> new LabTestDto(l.testName(), l.result(), l.conductedAt().toString(), l.notes())).toList(),
                e.prescriptions().stream().map(p -> new PrescribedItemDto(p.medicationId(), p.medicationName(), p.dosage(), p.frequency(), p.durationDays(), p.quantityDispensed(), p.instructions())).toList(),
                e.followUpRequired(), e.followUpDate() == null ? null : e.followUpDate().toString(), e.followUpReason(), e.encounterNotes(), e.createdAt().toString());
    }

    static FollowUpView view(FollowUp f) {
        return f == null ? null : new FollowUpView(f.id(), f.facilityId(), f.patientId(), f.patientName(), f.patientPhone(), f.encounterId(), f.origin().db(), f.dueDate().toString(), f.reason(), f.assignedStaff(),
                f.status().db(), f.lastContactedAt() == null ? null : f.lastContactedAt().toString(), f.notes().stream().map(n -> new NoteView(n.text(), n.notedBy(), n.notedAt().toString())).toList(), f.version());
    }
}
