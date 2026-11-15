package com.opeshealth.patient_engagement.api;

import com.opeshealth.patient_engagement.domain.Engagement.*;
import java.util.List;

/** Wire format of the patient_engagement API (OpenAPI schemas in openapi/opes-v1.json). */
public final class EngagementDtos {
    private EngagementDtos() {}

    public record MessageRequest(String facilityId, String channelId, String text, String senderName) {}
    public record MessageView(String id, String facilityId, String channelId, String senderId, String senderName, String text, String timestamp) {}
    public record MessagePage(List<MessageView> items, String nextCursor) {}

    public record TemplateRequest(String templateCode, String category, String nameEn, String nameFr, List<String> channels, String subjectEn, String subjectFr, String bodyEn, String bodyFr,
                                  List<String> variables, Boolean isVerifiedBilingual, Boolean isActive) {}
    public record TemplateView(String id, String templateCode, String category, String nameEn, String nameFr, List<String> channels, String subjectEn, String subjectFr, String bodyEn, String bodyFr,
                               List<String> variables, boolean isVerifiedBilingual, boolean isActive, long version) {}
    public record TemplatePage(List<TemplateView> items, String nextCursor) {}

    public record DispatchRequest(String templateId, String patientId, String channel, String overrideLanguage, String facilityName, String scheduledFor) {}
    public record NotificationLogView(String id, String facilityId, String patientId, String phone, String message, String type, String channel, String templateCode, String status, String timestamp) {}
    public record NotificationLogPage(List<NotificationLogView> items, String nextCursor) {}

    public record DeliveryView(String logId, String status, int attempts, String scheduledFor, String nextAttemptAt, String lastError, String providerRef, String updatedAt, String receiptAt) {}

    public record ReceiptRequest(String outcome, String providerRef, String reason) {}

    public static DeliveryView view(com.opeshealth.patient_engagement.domain.Delivery.State d) {
        return new DeliveryView(d.logId(), d.status().db(), d.attempts(), d.scheduledFor() == null ? null : d.scheduledFor().toString(), d.nextAttemptAt().toString(), d.lastError(), d.providerRef(), d.updatedAt().toString(), d.receiptAt() == null ? null : d.receiptAt().toString());
    }

    public static MessageView view(Message m) { return new MessageView(m.id(), m.facilityId(), m.channelId(), m.senderActor(), m.senderName(), m.text(), m.sentAt().toString()); }

    public static TemplateView view(Template t) {
        return new TemplateView(t.id(), t.code(), t.category().db(), t.nameEn(), t.nameFr(), t.channels().stream().map(Channel::db).toList(), t.subjectEn(), t.subjectFr(), t.bodyEn(), t.bodyFr(), t.variables(),
                t.verifiedBilingual(), t.active(), t.version());
    }

    public static NotificationLogView view(SmsLog l) {
        return new NotificationLogView(l.id(), l.facilityId(), l.patientId(), l.phone(), l.message(), l.type().db(), l.channel().db(), l.templateCode(), l.status().db(), l.createdAt().toString());
    }
}
