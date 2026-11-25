package com.opeshealth.revenue_cycle.infrastructure.messaging;

import static com.opeshealth.patient_engagement.application.messaging.QuotedItemSource.fields;

import com.opeshealth.patient_engagement.application.messaging.QuotedItemSource;
import com.opeshealth.patient_engagement.application.messaging.QuotedItemSource.Item;
import com.opeshealth.revenue_cycle.application.BillingPortalService;
import com.opeshealth.revenue_cycle.application.BillingService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Quotable invoice. Staff: BillingService.getInvoice as the reader (BILLING_READ_ROLES incl. cashier + facility, finance projection). Portal: BillingPortalService.invoice (own). Flag api.revenue_cycle. */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class BillingQuotedItems {
    @Bean
    QuotedItemSource invoiceQuoteSource(ObjectProvider<BillingService> billing, ObjectProvider<BillingPortalService> portal) {
        return QuotedItemSource.of("invoice", "Invoice", "api.revenue_cycle", (ctx, id) -> {
            var i = billing.getObject().getInvoice(ctx, id);
            return new Item(i.id(), String.valueOf(i.version()), i.patientId(), i.facilityId(), i.invoiceNumber(), fields("invoiceNumber", i.invoiceNumber(), "status", i.status(),
                    "issuedAt", i.issuedAt(), "dueDate", i.dueDate(), "totalAmount", i.totalAmount(), "balanceDue", i.balanceDue(), "currency", "XAF"));
        }, (ctx, patientId, id) -> {
            var i = portal.getObject().invoice(ctx, patientId, id);
            return new Item(i.id(), null, patientId, i.facilityId(), i.invoiceNumber(), fields("invoiceNumber", i.invoiceNumber(), "status", i.status(), "issuedAt", i.issuedAt(),
                    "dueDate", i.dueDate(), "totalAmount", i.totalAmount(), "balanceDue", i.balanceDue(), "currency", "XAF"));
        });
    }
}
