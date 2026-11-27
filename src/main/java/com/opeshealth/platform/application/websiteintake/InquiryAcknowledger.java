package com.opeshealth.platform.application.websiteintake;

/**
 * Sends the submitter the "We received your request" acknowledgement (docs/EMAILS.md). Called AFTER the submission is committed and only when the per-address
 * limit allows it; must return quickly and never throw. The outcome is recorded in ack_status (SENT / FAILED / SKIPPED).
 */
public interface InquiryAcknowledger {
    /** @param language "en" or "fr" (what the website page was in). */
    void acknowledge(WebsiteInquiryRepository.Inquiry inquiry, String language);

    InquiryAcknowledger NONE = (inquiry, language) -> { };
}
