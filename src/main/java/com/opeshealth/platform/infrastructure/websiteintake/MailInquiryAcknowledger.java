package com.opeshealth.platform.infrastructure.websiteintake;

import com.opeshealth.platform.application.websiteintake.InquiryAcknowledger;
import com.opeshealth.platform.application.websiteintake.WebsiteInquiryRepository;
import com.opeshealth.platform.application.websiteintake.WebsiteInquiryRepository.Inquiry;
import com.opeshealth.platform.infrastructure.mail.BrandedMailer;
import com.opeshealth.platform.infrastructure.mail.EmailTemplates;
import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * "We received your request" / "Nous avons bien reçu votre demande" to the submitter's (validated) address, in the branded layout with a plain-text part,
 * through the shared {@link BrandedMailer} (logged as inquiry_ack, BCC copy to OPES_EMAIL_COPY_TO). Reply-To is the team inbox. The outcome is recorded in
 * ack_status. The service decides WHETHER to send (honeypot, validation, 1 per address per 10 minutes); this only sends. Never throws into the caller.
 */
public class MailInquiryAcknowledger implements InquiryAcknowledger {
    private static final Logger LOG = LoggerFactory.getLogger(MailInquiryAcknowledger.class);

    private final BrandedMailer mailer;
    private final EmailTemplates templates;
    private final WebsiteInquiryRepository repo;
    private final String replyTo;
    private final Clock clock;

    public MailInquiryAcknowledger(BrandedMailer mailer, EmailTemplates templates, WebsiteInquiryRepository repo, String replyTo, Clock clock) {
        this.mailer = mailer;
        this.templates = templates;
        this.repo = repo;
        this.replyTo = replyTo == null || replyTo.isBlank() ? null : replyTo.strip();
        this.clock = clock;
    }

    @Override
    public void acknowledge(Inquiry inquiry, String language) {
        try {
            mailer.send(new BrandedMailer.Outgoing("inquiry_ack", inquiry.email(), replyTo, true, templates.acknowledgement(inquiry, language), inquiry.referenceCode()),
                    (status, tries) -> record(inquiry, status, tries));
        } catch (RuntimeException e) {
            LOG.warn("website inquiry {}: acknowledgement could not be scheduled ({})", inquiry.referenceCode(), e.getClass().getSimpleName());
        }
    }

    private void record(Inquiry inquiry, String status, int tries) {
        try { repo.recordAcknowledgement(inquiry.id(), status, tries, Instant.now(clock)); }
        catch (RuntimeException e) { LOG.warn("website inquiry {}: could not record acknowledgement status {} ({})", inquiry.referenceCode(), status, e.getClass().getSimpleName()); }
    }
}
