package com.opeshealth.platform.infrastructure.mail;

import com.opeshealth.platform.application.mail.WelcomeMailer;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The welcome e-mail of a new account (docs/EMAILS.md), through the shared {@link BrandedMailer} (logged as welcome_tenant_admin / welcome_staff, BCC copy
 * to OPES_EMAIL_COPY_TO). OPES_WELCOME_EMAILS_ENABLED=false turns it off. Only to an address that passes validation; never a password or a token.
 */
public class MailWelcomeMailer implements WelcomeMailer {
    private static final Logger LOG = LoggerFactory.getLogger(MailWelcomeMailer.class);
    static final Pattern EMAIL = Pattern.compile("^[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]{1,64}@[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)+$");

    private final BrandedMailer mailer;
    private final EmailTemplates templates;
    private final boolean enabled;
    private final String replyTo;

    public MailWelcomeMailer(BrandedMailer mailer, EmailTemplates templates, boolean enabled, String replyTo) {
        this.mailer = mailer;
        this.templates = templates;
        this.enabled = enabled;
        this.replyTo = replyTo == null || replyTo.isBlank() ? null : replyTo.strip();
    }

    public static boolean validAddress(String email) { return email != null && email.length() <= 254 && EMAIL.matcher(email.strip()).matches(); }

    @Override
    public void welcome(Welcome w) {
        try {
            if (!enabled || w == null) return;
            if (!validAddress(w.email())) {
                LOG.warn("{} e-mail ({}) not sent: the address is not valid", w.kind(), w.relatedRef());
                return;
            }
            String kind = STAFF.equals(w.kind()) ? STAFF : TENANT_ADMIN;
            Welcome clean = new Welcome(kind, w.email().strip(), oneLine(w.fullName()), oneLine(w.facilityName()), oneLine(w.role()), w.language(), w.relatedRef());
            mailer.send(new BrandedMailer.Outgoing(kind, clean.email(), replyTo, true, templates.welcome(clean), w.relatedRef()), null);
        } catch (RuntimeException e) {
            LOG.warn("welcome e-mail could not be scheduled ({})", e.getClass().getSimpleName());
        }
    }

    /** Names come from administrators' input: keep them single-line and short in the e-mail. */
    static String oneLine(String s) {
        if (s == null) return null;
        String v = s.replaceAll("[\\p{Cntrl}\\p{Zl}\\p{Zp}]+", " ").strip();
        return v.length() > 200 ? v.substring(0, 200) : v;
    }
}
