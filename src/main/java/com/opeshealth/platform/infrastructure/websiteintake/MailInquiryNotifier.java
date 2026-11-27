package com.opeshealth.platform.infrastructure.websiteintake;

import com.opeshealth.platform.application.websiteintake.InquiryNotifier;
import com.opeshealth.platform.application.websiteintake.WebsiteInquiryRepository;
import com.opeshealth.platform.application.websiteintake.WebsiteInquiryRepository.Inquiry;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailSender;
import org.springframework.mail.SimpleMailMessage;

/**
 * E-mails a stored website submission to the sales inbox (OPES_INTAKE_NOTIFY_TO) out of the request path, on a small bounded executor, with a bounded
 * retry ({@code attempts} tries, {@code backoffMillis} x attempt between them). Reply-To is the submitter's (validated) address so the team answers them
 * directly. The outcome is recorded in notify_status (SENT / FAILED, or SKIPPED when SMTP is not configured). Never throws into the caller; logs carry
 * the reference code and the failure type only (never the password, never the message body).
 */
public class MailInquiryNotifier implements InquiryNotifier, AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(MailInquiryNotifier.class);
    public interface Sleeper { void sleep(long millis) throws InterruptedException; }

    private final MailSender sender;   // null = SMTP not configured
    private final WebsiteInquiryRepository repo;
    private final Executor executor;
    private final String from, to;
    private final int attempts;
    private final long backoffMillis;
    private final Sleeper sleeper;
    private final Clock clock;

    public MailInquiryNotifier(MailSender sender, WebsiteInquiryRepository repo, Executor executor, String from, String to, int attempts, long backoffMillis, Sleeper sleeper,
                               Clock clock) {
        this.sender = sender;
        this.repo = repo;
        this.executor = executor;
        this.from = from;
        this.to = to;
        this.attempts = Math.max(1, Math.min(attempts, 10));
        this.backoffMillis = Math.max(0, backoffMillis);
        this.sleeper = sleeper;
        this.clock = clock;
    }

    /** Stops the private executor on shutdown (queued notifications are dropped; their rows stay PENDING and visible to operators). */
    @Override
    public void close() { if (executor instanceof java.util.concurrent.ExecutorService es) es.shutdown(); }

    public boolean configured() { return sender != null && to != null && !to.isBlank() && from != null && !from.isBlank(); }

    @Override
    public void dispatch(Inquiry inquiry) {
        try {
            if (!configured()) {
                LOG.warn("website inquiry {} stored; e-mail notification skipped (SMTP_HOST / SMTP_USER / OPES_INTAKE_NOTIFY_TO not configured)", inquiry.referenceCode());
                record(inquiry, "SKIPPED", 0);
                return;
            }
            executor.execute(() -> deliver(inquiry));
        } catch (RejectedExecutionException e) {
            LOG.warn("website inquiry {} stored; e-mail notification queue is full, not sent", inquiry.referenceCode());
            record(inquiry, "FAILED", 0);
        } catch (RuntimeException e) {
            LOG.warn("website inquiry {} stored; e-mail notification could not be scheduled ({})", inquiry.referenceCode(), e.getClass().getSimpleName());
        }
    }

    void deliver(Inquiry inquiry) {
        SimpleMailMessage m = message(inquiry, from, to);
        for (int attempt = 1; attempt <= attempts; attempt++) {
            try {
                sender.send(m);
                record(inquiry, "SENT", attempt);
                return;
            } catch (RuntimeException e) {
                LOG.warn("website inquiry {}: e-mail attempt {}/{} failed ({})", inquiry.referenceCode(), attempt, attempts, e.getClass().getSimpleName());
                if (attempt < attempts) {
                    try { sleeper.sleep(backoffMillis * attempt); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
                }
            }
        }
        record(inquiry, "FAILED", attempts);
    }

    private void record(Inquiry inquiry, String status, int tries) {
        try { repo.recordNotification(inquiry.id(), status, tries, Instant.now(clock)); }
        catch (RuntimeException e) { LOG.warn("website inquiry {}: could not record notification status {} ({})", inquiry.referenceCode(), status, e.getClass().getSimpleName()); }
    }

    static String label(String kind) {
        return switch (kind) {
            case "cloud_saas" -> "cloud SaaS inquiry";
            case "on_premise_perpetual" -> "on-premise proposal request";
            case "custom_enterprise" -> "custom build scoping request";
            case "signup_request" -> "facility sign-up request";
            default -> "contact inquiry";
        };
    }

    /** Plain-text notification. Every value was validated as single-line plain text (no CR/LF) except the message body. */
    static SimpleMailMessage message(Inquiry i, String from, String to) {
        SimpleMailMessage m = new SimpleMailMessage();
        m.setFrom(from);
        m.setTo(to);
        m.setReplyTo(i.email());
        String subject = "[Medicabria] New " + label(i.kind()) + " from " + i.fullName() + " (" + i.organization() + ")";
        m.setSubject(subject.length() > 200 ? subject.substring(0, 200) : subject);
        StringBuilder b = new StringBuilder();
        b.append("A new ").append(label(i.kind())).append(" was submitted on the Medicabria website.\n\n");
        b.append("Reference: ").append(i.referenceCode()).append('\n');
        b.append("Received: ").append(i.createdAt()).append('\n');
        b.append("Type: ").append(i.kind()).append("\n\n");
        b.append("Name: ").append(i.fullName()).append('\n');
        b.append("E-mail: ").append(i.email()).append('\n');
        b.append(i.kind().equals("signup_request") ? "Facility: " : "Organisation: ").append(i.organization()).append('\n');
        if (i.facilityType() != null) b.append("Facility type: ").append(i.facilityType()).append('\n');
        for (Map.Entry<String, Object> e : i.details().entrySet()) b.append(e.getKey()).append(": ").append(e.getValue()).append('\n');
        if (i.message() != null) b.append("\nMessage:\n").append(i.message()).append('\n');
        b.append("\nReply to this e-mail to answer the sender directly. Mark it handled in Platform admin > Registry > Sign-up requests.\n");
        m.setText(b.toString());
        return m;
    }
}
