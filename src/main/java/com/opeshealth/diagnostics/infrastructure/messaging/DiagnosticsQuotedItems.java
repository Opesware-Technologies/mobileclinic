package com.opeshealth.diagnostics.infrastructure.messaging;

import static com.opeshealth.patient_engagement.application.messaging.QuotedItemSource.fields;

import com.opeshealth.diagnostics.application.DiagnosticsPortalService;
import com.opeshealth.diagnostics.application.LabService;
import com.opeshealth.diagnostics.application.RadiologyService;
import com.opeshealth.patient_engagement.application.messaging.QuotedItemSource;
import com.opeshealth.patient_engagement.application.messaging.QuotedItemSource.Item;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Quotable diagnostics items for secure messaging. Staff: LabService.get / RadiologyService.get AS THE READER (LAB_READ_ROLES / IMAGING_READ_ROLES + facility).
 * Patient: DiagnosticsPortalService (role patient, own linked patient, RELEASED/signed results only). Flag api.diagnostics.
 */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class DiagnosticsQuotedItems {
    static final String FLAG = "api.diagnostics";

    @Bean
    QuotedItemSource labResultQuoteSource(ObjectProvider<LabService> labs, ObjectProvider<DiagnosticsPortalService> portal) {
        return QuotedItemSource.of("lab_result", "Lab result", FLAG, (ctx, id) -> {
            var o = labs.getObject().get(ctx, id);
            return new Item(o.id(), String.valueOf(o.version()), o.patientId(), o.facilityId(), o.testName(), fields("accessionNumber", o.accessionNumber(), "testName", o.testName(),
                    "category", o.category(), "status", o.status(), "urgency", o.urgency(), "results", o.results(), "interpretation", o.interpretation(), "hasCritical", o.hasCritical(),
                    "requestedAt", o.requestedAt(), "completedAt", o.completedAt()));
        }, (ctx, patientId, id) -> {
            String cursor = null;
            for (int i = 0; i < 10; i++) {
                var page = portal.getObject().labResults(ctx, patientId, cursor, 200);
                for (var r : page.items()) if (r.id().equals(id))
                    return new Item(r.id(), String.valueOf(r.versionNo()), patientId, null, r.testName(), fields("accessionNumber", r.accessionNumber(), "testName", r.testName(),
                            "category", r.testCategory(), "observations", r.observations(), "note", r.note(), "hasCritical", r.hasCritical(), "releasedAt", r.releasedAt()));
                if ((cursor = page.nextCursor()) == null) break;
            }
            throw new IllegalStateException("not found");
        });
    }

    @Bean
    QuotedItemSource imagingReportQuoteSource(ObjectProvider<RadiologyService> radiology, ObjectProvider<DiagnosticsPortalService> portal) {
        return QuotedItemSource.of("imaging_report", "Imaging report", FLAG, (ctx, id) -> {
            var s = radiology.getObject().get(ctx, id);
            return new Item(s.id(), String.valueOf(s.version()), s.patientId(), s.facilityId(), s.type() + " " + s.bodyPart(), fields("studyNumber", s.studyNumber(), "type", s.type(),
                    "bodyPart", s.bodyPart(), "status", s.status(), "findings", s.findings(), "interpretation", s.interpretation(), "orderedAt", s.orderedAt(), "completedAt", s.completedAt()));
        }, (ctx, patientId, id) -> {
            String cursor = null;
            for (int i = 0; i < 10; i++) {
                var page = portal.getObject().imagingResults(ctx, patientId, cursor, 200);
                for (var r : page.items()) if (r.id().equals(id))
                    return new Item(r.id(), r.signedAt() == null ? null : r.signedAt().toString(), patientId, null, r.studyType() + " " + r.bodyPart(), fields("studyNumber", r.studyNumber(),
                            "type", r.studyType(), "bodyPart", r.bodyPart(), "findings", r.findings(), "note", r.note(), "signedAt", r.signedAt()));
                if ((cursor = page.nextCursor()) == null) break;
            }
            throw new IllegalStateException("not found");
        });
    }
}
