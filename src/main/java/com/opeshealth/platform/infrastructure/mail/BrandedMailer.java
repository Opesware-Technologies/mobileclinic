package com.opeshealth.platform.infrastructure.mail;

import com.opeshealth.platform.application.mail.EmailLogRepository;
import com.opeshealth.platform.infrastructure.mail.EmailTemplates.Rendered;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import java.io.UnsupportedEncodingException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.javamail.JavaMailSender;

/**
 * Sends every application e-mail (docs/EMAILS.md): a multipart/alternative message (plain text + the branded HTML), out of the request path on a small
 * bounded executor, with a bounded retry ({@code attempts} tries, {@code backoffMillis} x attempt between them). Every message is first written to
 * platform.email_log (QUEUED, or SKIPPED when SMTP is not configured) with the exact HTML and text, then its outcome (SENT / FAILED, attempts, the
 * failure TYPE only) is recorded there. Messages to someone other than the team carry a BCC copy to {@code copyTo} (OPES_EMAIL_COPY_TO; blank = none).
 * Never throws into the caller; logs carry the kind, the related reference and the failure type only (never the password, never a body).
 */
public class BrandedMailer implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(BrandedMailer.class);

    public interface Sleeper { void sleep(long millis) throws InterruptedException; }

    /** The delivery outcome: SENT, FAILED or SKIPPED, after {@code attempts} tries. */
    public interface Outcome { void done(String status, int attempts); }

    /** @param copyToOwner true for e-mails to someone else (acknowledgement, welcome): BCC the owner inbox. */
    public record Outgoing(String kind, String to, String replyTo, boolean copyToOwner, Rendered message, String relatedRef) {}

    private final JavaMailSender sender;   // null = SMTP not configured
    private final String from, copyTo;
    private final EmailLogRepository log;
    private final Executor executor;
    private final int attempts;
    private final long backoffMillis;
    private final Sleeper sleeper;
    private final Clock clock;

    public BrandedMailer(JavaMailSender sender, String from, String copyTo, EmailLogRepository log, Executor executor, int attempts, long backoffMillis, Sleeper sleeper, Clock clock) {
        this.sender = sender;
        this.from = from == null ? "" : from.strip();
        this.copyTo = copyTo == null || copyTo.isBlank() ? null : copyTo.strip();
        this.log = log;
        this.executor = executor;
        this.attempts = Math.max(1, Math.min(attempts, 10));
        this.backoffMillis = Math.max(0, backoffMillis);
        this.sleeper = sleeper;
        this.clock = clock;
    }

    public boolean configured() { return sender != null && !from.isBlank(); }

    public String copyTo() { return copyTo; }

    /** Stops the private executor on shutdown (queued e-mails are dropped; their log rows stay QUEUED). */
    @Override
    public void close() { if (executor instanceof java.util.concurrent.ExecutorService es) es.shutdown(); }

    /** Logs, then schedules the delivery. Never throws. */
    public void send(Outgoing o, Outcome outcome) {
        String id = UUID.randomUUID().toString();
        String bcc = o.copyToOwner() && copyTo != null && !copyTo.equalsIgnoreCase(o.to()) ? copyTo : null;
        try {
            if (!configured()) {
                LOG.warn("{} e-mail ({}) not sent: SMTP_HOST / SMTP_USER not configured", o.kind(), o.relatedRef());
                insert(id, o, bcc, "SKIPPED");
                report(outcome, "SKIPPED", 0);
                return;
            }
            insert(id, o, bcc, "QUEUED");
            executor.execute(() -> deliver(id, o, bcc, outcome));
        } catch (RejectedExecutionException e) {
            LOG.warn("{} e-mail ({}) not sent: the e-mail queue is full", o.kind(), o.relatedRef());
            outcome(id, "FAILED", 0, "queue full");
            report(outcome, "FAILED", 0);
        } catch (RuntimeException e) {
            LOG.warn("{} e-mail ({}) could not be scheduled ({})", o.kind(), o.relatedRef(), e.getClass().getSimpleName());
        }
    }

    void deliver(String id, Outgoing o, String bcc, Outcome outcome) {
        String lastError = null;
        for (int attempt = 1; attempt <= attempts; attempt++) {
            try {
                sender.send(mime(o, bcc));
                outcome(id, "SENT", attempt, null);
                report(outcome, "SENT", attempt);
                return;
            } catch (RuntimeException | MessagingException | UnsupportedEncodingException e) {
                lastError = e.getClass().getSimpleName();
                LOG.warn("{} e-mail ({}): attempt {}/{} failed ({})", o.kind(), o.relatedRef(), attempt, attempts, lastError);
                if (attempt < attempts) {
                    try { sleeper.sleep(backoffMillis * attempt); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
                }
            }
        }
        outcome(id, "FAILED", attempts, lastError);
        report(outcome, "FAILED", attempts);
    }

    /** multipart/alternative: text/plain first, then text/html (clients show the last part they support). */
    MimeMessage mime(Outgoing o, String bcc) throws MessagingException, UnsupportedEncodingException {
        MimeMessage m = sender.createMimeMessage();
        m.setFrom(from.contains("<") ? new InternetAddress(from, true) : new InternetAddress(from, "Medicabria", "UTF-8"));
        m.setRecipients(Message.RecipientType.TO, InternetAddress.parse(o.to(), true));
        if (bcc != null) m.setRecipients(Message.RecipientType.BCC, InternetAddress.parse(bcc, true));
        if (o.replyTo() != null && !o.replyTo().isBlank()) m.setReplyTo(InternetAddress.parse(o.replyTo(), true));
        m.setSubject(o.message().subject(), "UTF-8");
        m.setSentDate(Date.from(Instant.now(clock)));
        MimeMultipart alt = new MimeMultipart("alternative");
        MimeBodyPart text = new MimeBodyPart();
        text.setText(o.message().text(), "UTF-8");
        MimeBodyPart html = new MimeBodyPart();
        html.setContent(o.message().html(), "text/html; charset=UTF-8");
        alt.addBodyPart(text);
        alt.addBodyPart(html);
        m.setContent(alt);
        m.saveChanges();
        return m;
    }

    private void insert(String id, Outgoing o, String bcc, String status) {
        if (log == null) return;
        try {
            Rendered r = o.message();
            log.insert(new EmailLogRepository.Entry(id, now(), o.kind(), o.to(), null, bcc, o.replyTo(), cut(r.subject(), 300), r.html(), r.text(), r.language(),
                    cut(o.relatedRef(), 120), status, 0, null, null));
        } catch (RuntimeException e) {
            LOG.warn("{} e-mail ({}): could not write the e-mail log ({})", o.kind(), o.relatedRef(), e.getClass().getSimpleName());
        }
    }

    private void outcome(String id, String status, int tries, String error) {
        if (log == null) return;
        try { log.recordOutcome(id, status, tries, cut(error, 300), "SENT".equals(status) ? now() : null); }
        catch (RuntimeException e) { LOG.warn("could not record e-mail outcome {} ({})", status, e.getClass().getSimpleName()); }
    }

    private static void report(Outcome outcome, String status, int tries) {
        if (outcome == null) return;
        try { outcome.done(status, tries); } catch (RuntimeException e) { LOG.warn("e-mail outcome callback failed ({})", e.getClass().getSimpleName()); }
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static String cut(String s, int max) { return s == null || s.length() <= max ? s : s.substring(0, max); }
}
