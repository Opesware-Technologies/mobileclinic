package com.opeshealth.platform.application.mail;

/**
 * Port: the welcome e-mail of a newly created account (docs/EMAILS.md). Called AFTER the account transaction committed; must return quickly and never
 * throw (delivery is asynchronous; a failure only shows in platform.email_log). Never carries a password or a token.
 */
public interface WelcomeMailer {
    /** welcome_tenant_admin (first administrator of a provisioned facility) or welcome_staff (membership created by an administrator). */
    record Welcome(String kind, String email, String fullName, String facilityName, String role, String language, String relatedRef) {}

    String TENANT_ADMIN = "welcome_tenant_admin", STAFF = "welcome_staff";

    void welcome(Welcome w);

    WelcomeMailer NONE = w -> { };

    /** Swallows anything a mailer throws: account creation never fails because of an e-mail. */
    static void safely(WelcomeMailer m, Welcome w) {
        if (m == null || w == null || w.email() == null || w.email().isBlank()) return;
        try { m.welcome(w); } catch (RuntimeException e) { /* after the commit: never fails the account creation */ }
    }
}
