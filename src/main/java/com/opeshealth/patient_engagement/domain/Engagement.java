package com.opeshealth.patient_engagement.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Staff chat, notification templates and the dispatch log. The renderer is an exact port of renderBilingualTemplateMessage (src/db/wave1Engine.ts:296-324)
 * proven by golden vectors; the only deliberate difference is that a patient name or facility name is inserted LITERALLY (JavaScript's String.replace expands "$&"-style patterns in it).
 */
public final class Engagement {
    private Engagement() {}

    public static class EngagementValidationException extends RuntimeException {
        public EngagementValidationException(String m) { super(m); }
    }

    private static void req(String v, String what) { if (v == null || v.isBlank()) throw new EngagementValidationException(what + " is required"); }

    public enum Category { APPOINTMENTS("Appointments"), CARE("Before & after care"), RESULTS("Results & medicines"), PREVENTION("Prevention"), BILLING("Billing"), FEEDBACK("Feedback"),
        ACCOUNT("Account & security"), STAFF("Staff-facing");
        private final String label;
        Category(String label) { this.label = label; }
        public String db() { return label; }
        public static Category fromDb(String s) {
            for (Category c : values()) if (c.label.equals(s)) return c;
            throw new IllegalArgumentException("unknown category");
        }
    }

    public enum Channel { SMS, WHATSAPP, EMAIL, PUSH, VOICE_IVR;
        public String db() { return name().toLowerCase(); }
        public static Channel fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum LogType { APPOINTMENT_REMINDER, LAB_READY, MEDICATION_ALERT;
        public String db() { return name().toLowerCase(); }
        public static LogType fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum LogStatus { QUEUED, SENT, DELIVERED, FAILED;
        public String db() { return name().toLowerCase(); }
        public static LogStatus fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public record Message(String id, String facilityId, String channelId, String senderActor, String senderName, String text, Instant sentAt) {
        public Message {
            if (channelId == null || channelId.isBlank()) channelId = "general";       // TypeScript default channel
            req(text, "message text");
            if (text.length() > 4000) throw new EngagementValidationException("message is too long");
        }
    }

    public record Template(String id, String code, Category category, String nameEn, String nameFr, List<Channel> channels, String subjectEn, String subjectFr, String bodyEn, String bodyFr,
                           List<String> variables, boolean verifiedBilingual, boolean active, String createdByActor, Instant createdAt, long version) {
        public Template {
            req(code, "template code");
            req(nameEn, "English name"); req(nameFr, "French name"); req(subjectEn, "English subject"); req(subjectFr, "French subject"); req(bodyEn, "English body"); req(bodyFr, "French body");
            if (category == null) throw new EngagementValidationException("category is required");
            if (channels == null || channels.isEmpty()) throw new EngagementValidationException("at least one channel is required");
            channels = List.copyOf(channels);
            variables = variables == null ? List.of() : List.copyOf(variables);
        }
    }

    public record SmsLog(String id, String facilityId, String patientId, String phone, String message, LogType type, Channel channel, String templateCode, LogStatus status, String createdByActor, Instant createdAt) {}

    public record Rendered(String message, LogType type) {}

    /** English for 'en' and 'pidgin', French for everything else including an unset language (TypeScript: {@code lang === 'en' || lang === 'pidgin'}, default 'fr'). */
    public static boolean english(String language) { return "en".equals(language) || "pidgin".equals(language); }

    private static String hydrate(String body, String patientName, String facilityName, LocalDate date) {
        return body.replace("{{patientName}}", patientName).replace("{{facilityName}}", facilityName).replace("{{date}}", date.toString());
    }

    public static Rendered render(Template t, String patientLanguage, String patientName, String facilityName, Channel channel, LocalDate date) {
        boolean en = english(patientLanguage);
        String rendered = hydrate(en ? t.bodyEn() : t.bodyFr(), patientName, facilityName, date);
        LogType type = t.category() == Category.RESULTS ? (t.code().contains("RX") ? LogType.MEDICATION_ALERT : LogType.LAB_READY) : LogType.APPOINTMENT_REMINDER;
        return new Rendered("[" + channel.name() + "] · " + (en ? "EN" : "FR") + " · " + t.code() + ": " + rendered, type);
    }
}
