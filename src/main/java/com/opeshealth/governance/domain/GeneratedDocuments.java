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
            "lab_results_report", "radiology_report", "treatment_sheet", "consultation_form", "inventory_requisition", "staff_schedule_official",
            // audit fix E: every printable document type is created on the server first (verification code + digest)
            "invoice", "payment_receipt", "credit_note", "refund_note", "salary_payslip", "payroll_summary", "insurance_claim", "referral_letter", "sick_leave_certificate",
            "consent_form");

    /** Types issued to staff or the organisation, not to a patient: no patient id; the facility is given by the caller and checked against its scope. */
    public static final java.util.Set<String> NON_PATIENT_TYPES = java.util.Set.of("salary_payslip", "payroll_summary", "inventory_requisition", "staff_schedule_official");

    public record Document(String id, String facilityId, String templateType, String title, String patientId, String patientName, String nationalHealthId, String facilityName,
                           String clinicianName, String minSanteId, String issuedDate, String contentData, String verificationCode, Instant createdAt, String createdBy,
                           Instant voidedAt, String voidedBy, String voidReason, long version, String contentSha256) {
        public boolean voided() { return voidedAt != null; }
    }

    public static final int CODE_RANDOM_CHARS = 10;
    /** Shape of a code we issue; anything else is "unknown" without a database read. */
    public static final java.util.regex.Pattern CODE = java.util.regex.Pattern.compile("CM-[A-Z]{3}-[0-9]{4}-[0-9A-Z]{5,10}");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String BASE36 = "0123456789abcdefghijklmnopqrstuvwxyz";

    /**
     * {@code CM-<first 3 letters of the template type, upper case>-<year>-<10 random base-36 chars, upper case>} from SecureRandom on the server. The code is
     * the public verification handle (https://medicabria.com/verify/<code>), so it carries about 51 bits of randomness (the TypeScript had 5 chars from Math.random).
     */
    public static String verificationCode(String templateType, Year year) {
        StringBuilder r = new StringBuilder(CODE_RANDOM_CHARS);
        for (int i = 0; i < CODE_RANDOM_CHARS; i++) r.append(BASE36.charAt(RANDOM.nextInt(36)));
        return "CM-" + templateType.substring(0, Math.min(3, templateType.length())).toUpperCase(Locale.ROOT) + "-" + year.getValue() + "-" + r.toString().toUpperCase(Locale.ROOT);
    }
}
