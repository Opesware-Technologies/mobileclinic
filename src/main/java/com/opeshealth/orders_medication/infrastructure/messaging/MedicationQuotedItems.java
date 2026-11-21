package com.opeshealth.orders_medication.infrastructure.messaging;

import static com.opeshealth.patient_engagement.application.messaging.QuotedItemSource.fields;

import com.opeshealth.orders_medication.application.EmarService;
import com.opeshealth.orders_medication.application.MedicationPortalService;
import com.opeshealth.orders_medication.application.RxService;
import com.opeshealth.patient_engagement.application.messaging.QuotedItemSource;
import com.opeshealth.patient_engagement.application.messaging.QuotedItemSource.Item;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Quotable medication items. prescription: RxService.get as the reader (RxService.READ_ROLES + facility; flag api.orders_medication); portal:
 * MedicationPortalService.activePrescriptions (own linked patient). emar_entry: EmarService.order as the reader (GIVE_ROLES + facility; flag api.emar); not in the portal.
 */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MedicationQuotedItems {
    @Bean
    QuotedItemSource prescriptionQuoteSource(ObjectProvider<RxService> rx, ObjectProvider<MedicationPortalService> portal) {
        return QuotedItemSource.of("prescription", "Prescription", "api.orders_medication", (ctx, id) -> {
            var o = rx.getObject().get(ctx, id);
            return new Item(o.id(), String.valueOf(o.version()), o.patientId(), o.facilityId(), "Prescription", fields("state", o.state(), "createdAt", o.createdAt(),
                    "verifiedAt", o.verifiedAt(), "lines", o.lines().stream().map(l -> fields("medicationName", l.medicationName(), "dosage", l.dosage(), "frequency", l.frequency(),
                            "durationDays", l.durationDays(), "instructions", l.instructions())).toList()));
        }, (ctx, patientId, id) -> {
            String cursor = null;
            for (int i = 0; i < 10; i++) {
                var page = portal.getObject().activePrescriptions(ctx, patientId, cursor, 200);
                for (var p : page.items()) if (p.id().equals(id))
                    return new Item(p.id(), null, patientId, p.facilityId(), "Prescription", fields("state", p.state(), "prescriberName", p.prescriberName(), "createdAt", p.createdAt(), "lines", p.lines()));
                if ((cursor = page.nextCursor()) == null) break;
            }
            throw new IllegalStateException("not found");
        });
    }

    @Bean
    QuotedItemSource emarQuoteSource(ObjectProvider<EmarService> emar) {
        return QuotedItemSource.of("emar_entry", "Medication administration", "api.emar", (ctx, id) -> {
            var w = emar.getObject().order(ctx, id);
            var o = w.order();
            return new Item(o.id(), null, o.patientId(), o.facilityId(), o.drugName(), fields("drugName", o.drugName(), "dose", o.doseValue() + " " + o.doseUnit(), "route", o.route(),
                    "prn", o.prn(), "timeCritical", o.timeCritical(), "tasks", w.tasks().stream().map(t -> fields("scheduledAt", t.scheduledAt(), "status", t.status(),
                            "administeredAt", t.administeredAt(), "reasonCode", t.reasonCode())).toList()));
        }, null);
    }
}
