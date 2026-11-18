package com.opeshealth.patient_engagement.application;

/**
 * Port for a real messaging provider (SMS gateway, WhatsApp Business Cloud API). It IS the existing {@link NotificationProvider} contract (so {@link DeliveryService} needs no change to use it)
 * with one addition: an adapter can map the provider's delivery-receipt payload onto {@link Receipt}s. A send only ever yields 'sent' (with the provider message id); 'delivered' exists
 * only when a receipt arrives through {@link DeliveryReceiptService}.
 */
public interface MessageProvider extends NotificationProvider {
    enum ReceiptStatus { SENT, DELIVERED, FAILED }

    /** @param providerRef the message id returned at send time; @param eventId provider event id for de-duplication (may be derived); @param error short machine code, never content */
    record Receipt(String providerRef, ReceiptStatus status, String eventId, String error) {}
}
