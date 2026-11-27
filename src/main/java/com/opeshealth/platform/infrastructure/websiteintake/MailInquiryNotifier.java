package com.opeshealth.platform.infrastructure.websiteintake;

import com.opeshealth.platform.application.websiteintake.InquiryNotifier;
import com.opeshealth.platform.application.websiteintake.WebsiteInquiryRepository;
import com.opeshealth.platform.application.websiteintake.WebsiteInquiryRepository.Inquiry;
import com.opeshealth.platform.infrastructure.mail.BrandedMailer;
import com.opeshealth.platform.infrastructure.mail.EmailTemplates;
import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * E-mails a stored website submission to the sales inbox (OPES_INTAKE_NOTIFY_TO) in the branded layout with a plain-text part, through the shared
 * {@link BrandedMailer} (out of the request path, bounded retry, logged in platform.email_log as inquiry_notice). Reply-To is the submitter's (validated)
 * address so the team answers them directly; the subject format is unchanged. The outcome is recorded in notify_status (SENT / FAILED, or SKIPPED when SMTP
 * is not configured). No BCC copy: it already goes to the team. Never throws into the caller.
 */
public class MailInquiryNotifier implements InquiryNotifier {
    private static final Logger LOG = LoggerFactory.getLogger(MailInquiryNotifier.class);

    private final BrandedMailer mailer;
    private final EmailTemplates templates;
    private final WebsiteInquiryRepository repo;
    private final String to;
    private final Clock clock;

    public MailInquiryNotifier(BrandedMailer mailer, EmailTemplates templates, WebsiteInquiryRepository repo, String to, Clock clock) {
        this.mailer = mailer;
        this.templates = templates;
        this.repo = repo;
        this.to = to;
        this.clock = clock;
    }

    @Override
    public void dispatch(Inquiry inquiry) { dispatch(inquiry, "en"); }

    @Override
    public void dispatch(Inquiry inquiry, String language) {
        try {
            if (to == null || to.isBlank()) {
                LOG.warn("website inquiry {} stored; e-mail notification skipped (OPES_INTAKE_NOTIFY_TO not configured)", inquiry.referenceCode());
                record(inquiry, "SKIPPED", 0);
                return;
            }
            mailer.send(new BrandedMailer.Outgoing("inquiry_notice", to, inquiry.email(), false, templates.internalNotice(inquiry, language), inquiry.referenceCode()),
                    (status, tries) -> record(inquiry, status, tries));
        } catch (RuntimeException e) {
            LOG.warn("website inquiry {} stored; e-mail notification could not be scheduled ({})", inquiry.referenceCode(), e.getClass().getSimpleName());
        }
    }

    private void record(Inquiry inquiry, String status, int tries) {
        try { repo.recordNotification(inquiry.id(), status, tries, Instant.now(clock)); }
        catch (RuntimeException e) { LOG.warn("website inquiry {}: could not record notification status {} ({})", inquiry.referenceCode(), status, e.getClass().getSimpleName()); }
    }
}
