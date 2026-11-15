package com.opeshealth.governance.domain;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.Year;
import java.util.List;
import java.util.Locale;

/** Generated clinical documents (D593), the port of the TypeScript {@code GeneratedDocument}. The template vocabulary is the TypeScript {@code DocumentTemplateType} union. */
public final class GeneratedDocuments {
    private GeneratedDocuments() {}

    public static final List<String> TEMPLATE_TYPES = List.of("medical_certificate", "lab_referral", "immunization_record", "counter_referral", "epidemic_notification",
            "birth_notification", "death_certificate", "surgical_consent", "admission_form", "discharge_summary", "prescription_official", "anc_followup_detailed",
            "lab_results_report", "radiology_report", "treatment_sheet", "consultation_form", "inventory_requisition", "staff_schedule_official");

    public record Document(String id, String facilityId, String templateType, String title, String patientId, String patientName, String nationalHealthId, String facilityName,
                           String clinicianName, String minSanteId, String issuedDate, String contentData, String verificationCode, Instant createdAt, String createdBy,
                           Instant voidedAt, String voidedBy, String voidReason, long version) {
        public boolean voided() { return voidedAt != null; }
    }

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String BASE36 = "0123456789abcdefghijklmnopqrstuvwxyz";

    /**
     * The TypeScript verification-code format, verbatim: {@code CM-<first 3 letters of the template type, upper case>-<year>-<5 random base-36 chars, upper case>}.
     * The TypeScript drew the 5 characters from Math.random on the client; here they come from SecureRandom on the server.
     */
    public static String verificationCode(String templateType, Year year) {
        StringBuilder r = new StringBuilder(5);
        for (int i = 0; i < 5; i++) r.append(BASE36.charAt(RANDOM.nextInt(36)));
        return "CM-" + templateType.substring(0, Math.min(3, templateType.length())).toUpperCase(Locale.ROOT) + "-" + year.getValue() + "-" + r.toString().toUpperCase(Locale.ROOT);
    }
}
