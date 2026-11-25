package com.opeshealth.governance.infrastructure.messaging;

import static com.opeshealth.patient_engagement.application.messaging.QuotedItemSource.fields;

import com.opeshealth.governance.application.DocumentsPortalService;
import com.opeshealth.governance.application.GeneratedDocumentService;
import com.opeshealth.patient_engagement.application.messaging.QuotedItemSource;
import com.opeshealth.patient_engagement.application.messaging.QuotedItemSource.Item;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Quotable generated document (metadata only, never the document body). Staff: GeneratedDocumentService.get (READ_ROLES + facility). Portal: DocumentsPortalService (own). Flag api.governance. */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class DocumentQuotedItems {
    @Bean
    QuotedItemSource documentQuoteSource(ObjectProvider<GeneratedDocumentService> docs, ObjectProvider<DocumentsPortalService> portal) {
        return QuotedItemSource.of("document", "Document", "api.governance", (ctx, id) -> {
            var d = docs.getObject().get(ctx, id);
            return new Item(d.id(), String.valueOf(d.version()), d.patientId(), d.facilityId(), d.title(), fields("title", d.title(), "templateType", d.templateType(),
                    "issuedDate", d.issuedDate(), "clinicianName", d.clinicianName(), "verificationCode", d.verificationCode(), "voided", d.voided()));
        }, (ctx, patientId, id) -> {
            String cursor = null;
            for (int i = 0; i < 10; i++) {
                var page = portal.getObject().documents(ctx, patientId, cursor, 200);
                for (var d : page.items()) if (d.id().equals(id))
                    return new Item(d.id(), null, patientId, null, d.title(), fields("title", d.title(), "templateType", d.templateType(), "issuedDate", d.issuedDate(),
                            "clinicianName", d.clinicianName(), "verificationCode", d.verificationCode()));
                if ((cursor = page.nextCursor()) == null) break;
            }
            throw new IllegalStateException("not found");
        });
    }
}
