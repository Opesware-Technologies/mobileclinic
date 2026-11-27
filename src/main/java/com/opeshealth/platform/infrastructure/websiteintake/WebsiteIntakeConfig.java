package com.opeshealth.platform.infrastructure.websiteintake;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.websiteintake.WebsiteIntakeService;
import com.opeshealth.platform.infrastructure.mail.BrandedMailer;
import com.opeshealth.platform.infrastructure.mail.EmailTemplates;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Wires the public website form intake (V60723, V60820): the service, the branded e-mail to the sales inbox (OPES_INTAKE_NOTIFY_TO, default
 * medicabria@opeshealthsystems.com) and the acknowledgement to the submitter, both through the shared {@link BrandedMailer} (MailConfig: SMTP_*,
 * OPES_INTAKE_MAIL_FROM, OPES_EMAIL_COPY_TO). OPES_WEBSITE_INTAKE_HASH_SALT keys the stored submitter hash. Without SMTP_HOST / SMTP_USER the submissions
 * are still stored and both e-mails are recorded as SKIPPED.
 */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class WebsiteIntakeConfig {
    private static final Logger LOG = LoggerFactory.getLogger(WebsiteIntakeConfig.class);
    static final String DEV_SALT = "medicabria-website-intake-dev-salt-change-me";

    private static String inbox(String notifyTo) { return notifyTo == null || notifyTo.isBlank() ? "medicabria@opeshealthsystems.com" : notifyTo.strip(); }

    @Bean
    MailInquiryNotifier websiteInquiryNotifier(JdbcTemplate jdbc, PlatformTransactionManager transactions, Clock clock, BrandedMailer mailer, EmailTemplates templates,
                                               @Value("${opes.website-intake.notify-to:medicabria@opeshealthsystems.com}") String notifyTo) {
        return new MailInquiryNotifier(mailer, templates, new JdbcWebsiteInquiryRepository(jdbc, transactions), inbox(notifyTo), clock);
    }

    @Bean
    MailInquiryAcknowledger websiteInquiryAcknowledger(JdbcTemplate jdbc, PlatformTransactionManager transactions, Clock clock, BrandedMailer mailer, EmailTemplates templates,
                                                       @Value("${opes.website-intake.notify-to:medicabria@opeshealthsystems.com}") String notifyTo) {
        return new MailInquiryAcknowledger(mailer, templates, new JdbcWebsiteInquiryRepository(jdbc, transactions), inbox(notifyTo), clock);
    }

    @Bean
    WebsiteIntakeService websiteIntakeService(JdbcTemplate jdbc, PlatformTransactionManager transactions, TenantScopedTransactions tx, AuditRecorder audit, Clock clock,
                                              MailInquiryNotifier notifier, MailInquiryAcknowledger acknowledger, @Value("${opes.website-intake.hash-salt:}") String salt,
                                              @Value("${opes.website-intake.per-address-per-hour:5}") int perAddress,
                                              @Value("${opes.website-intake.global-per-hour:120}") int global) {
        String s = salt == null || salt.isBlank() ? DEV_SALT : salt;
        if (s == DEV_SALT) LOG.warn("website intake: OPES_WEBSITE_INTAKE_HASH_SALT is not set; using the development salt");
        return new WebsiteIntakeService(new JdbcWebsiteInquiryRepository(jdbc, transactions), tx, audit, notifier, clock, s, new WebsiteIntakeService.Limits(perAddress, global))
                .withAcknowledger(acknowledger);
    }
}
