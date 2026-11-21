package com.opeshealth.outpatient_clinical.infrastructure.messaging;

import static com.opeshealth.patient_engagement.application.messaging.QuotedItemSource.fields;

import com.opeshealth.outpatient_clinical.application.EncounterService;
import com.opeshealth.outpatient_clinical.application.TriageService;
import com.opeshealth.outpatient_clinical.application.flow.SchedulingService;
import com.opeshealth.outpatient_clinical.application.handover.MobileNotesService;
import com.opeshealth.patient_engagement.application.messaging.MessagingPorts;
import com.opeshealth.patient_engagement.application.messaging.QuotedItemSource;
import com.opeshealth.patient_engagement.application.messaging.QuotedItemSource.Item;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Quotable outpatient items, each read through this module's own service AS THE READER:
 * encounter (EncounterService.get: TriageService.READ_ROLES + facility; flag api.outpatient_clinical), progress_note (MobileNotesService.notes: NOTE_READ_ROLES
 * clinician|triage_nurse; flag api.mobile_practitioner; id "patientId:noteId"), vitals (TriageService.vitalsHistory incl. NEWS2: READ_ROLES + facility; id
 * "patientId:pointId"), appointment (SchedulingService.get / portalGet for the patient's own). Also the "save to chart" port (progress-note draft, clinician only).
 */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class OutpatientQuotedItems {
    @Bean
    QuotedItemSource encounterQuoteSource(ObjectProvider<EncounterService> encounters) {
        return QuotedItemSource.of("encounter", "Encounter note", "api.outpatient_clinical", (ctx, id) -> {
            var e = encounters.getObject().get(ctx, id);
            return new Item(e.id(), null, e.patientId(), e.facilityId(), "Encounter " + e.date(), fields("date", e.date(), "clinicianName", e.clinicianName(),
                    "chiefComplaint", e.chiefComplaint(), "primaryDiagnosis", e.primaryDiagnosis(), "secondaryDiagnosis", e.secondaryDiagnosis(), "examinationNotes", e.examinationNotes(),
                    "followUpRequired", e.followUpRequired(), "followUpDate", e.followUpDate()));
        }, null);
    }

    @Bean
    QuotedItemSource progressNoteQuoteSource(ObjectProvider<MobileNotesService> notes) {
        return QuotedItemSource.of("progress_note", "Progress note", "api.mobile_practitioner", (ctx, id) -> {
            String[] p = QuotedItemSource.pair(id);
            var n = notes.getObject().notes(ctx, p[0]).stream().filter(x -> x.id().equals(p[1])).findFirst().orElseThrow();
            return new Item(id, String.valueOf(n.version()), n.patientId(), n.facilityId(), "Progress note", fields("template", n.template(), "status", n.status(),
                    "subjective", n.subjective(), "objective", n.objective(), "assessment", n.assessment(), "plan", n.plan(), "author", n.author(), "createdAt", n.createdAt(), "signedAt", n.signedAt()));
        }, null);
    }

    @Bean
    QuotedItemSource vitalsQuoteSource(ObjectProvider<TriageService> triage) {
        return QuotedItemSource.of("vitals", "Vitals / NEWS2", "api.outpatient_clinical", (ctx, id) -> {
            String[] p = QuotedItemSource.pair(id);
            String cursor = null;
            for (int i = 0; i < 10; i++) {
                var page = triage.getObject().vitalsHistory(ctx, p[0], cursor, 200);
                for (var v : page.items()) if (v.id().equals(p[1]))
                    return new Item(id, null, v.patientId(), v.facilityId(), "Vitals", fields("source", v.source(), "vitals", v.vitals(), "news2", v.news2(), "recordedAt", v.recordedAt(),
                            "recordedByRole", v.recordedByRole()));
                if ((cursor = page.nextCursor()) == null) break;
            }
            throw new IllegalStateException("not found");
        }, null);
    }

    @Bean
    QuotedItemSource appointmentQuoteSource(ObjectProvider<SchedulingService> scheduling) {
        return QuotedItemSource.of("appointment", "Appointment", "api.outpatient_clinical", (ctx, id) -> {
            var a = scheduling.getObject().get(ctx, id);
            return new Item(a.id(), String.valueOf(a.version()), a.patientId(), a.facilityId(), "Appointment", fields("visitTypeCode", a.visitTypeCode(), "startsAt", a.startsAt(),
                    "endsAt", a.endsAt(), "status", a.status(), "channel", a.channel()));
        }, (ctx, patientId, id) -> {
            var a = scheduling.getObject().portalGet(ctx, patientId, id);
            return new Item(a.id(), String.valueOf(a.version()), a.patientId(), a.facilityId(), "Appointment", fields("visitTypeCode", a.visitTypeCode(), "clinicianName", a.clinicianName(),
                    "roomName", a.roomName(), "startsAt", a.startsAt(), "endsAt", a.endsAt(), "status", a.status()));
        });
    }

    /** Save to chart: a progress-note DRAFT (template free) written by MobileNotesService as the clinician (its role, patient and facility rules apply). */
    @Bean
    MessagingPorts.ChartFiling messagingChartFiling(ObjectProvider<MobileNotesService> notes) {
        return (ctx, patientId, text, key) -> notes.getObject().writeNote(ctx, new MobileNotesService.NoteInput(patientId, "free", text, null, null, null), key).id();
    }
}
