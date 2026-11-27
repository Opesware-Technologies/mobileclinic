package com.opeshealth.platform.infrastructure.websiteintake;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.websiteintake.WebsiteIntakeService;
import java.time.Clock;
import java.util.Properties;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Wires the public website form intake (V60723) and its e-mail notification. Configuration comes from the environment only (application.yml):
 * SMTP_HOST, SMTP_PORT (default 465 = implicit SSL, Hostinger smtp.hostinger.com; any other port uses STARTTLS), SMTP_USER, SMTP_PASSWORD,
 * OPES_INTAKE_NOTIFY_TO (default medicabria@opeshealthsystems.com), OPES_INTAKE_MAIL_FROM (default SMTP_USER), OPES_WEBSITE_INTAKE_HASH_SALT.
 * Without SMTP_HOST / SMTP_USER the submissions are still stored and the notification is recorded as SKIPPED. Spring Boot's own spring.mail.* is NOT
 * used, so no mail health indicator can take /actuator/health down when the SMTP server is unreachable.
 */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class WebsiteIntakeConfig {
    private static final Logger LOG = LoggerFactory.getLogger(WebsiteIntakeConfig.class);
    static final String DEV_SALT = "medicabria-website-intake-dev-salt-change-me";

    @Bean
    MailInquiryNotifier websiteInquiryNotifier(JdbcTemplate jdbc, PlatformTransactionManager transactions, Clock clock,
                                               @Value("${opes.mail.host:}") String host, @Value("${opes.mail.port:465}") String port,
                                               @Value("${opes.mail.username:}") String username, @Value("${opes.mail.password:}") String password,
                                               @Value("${opes.website-intake.notify-to:medicabria@opeshealthsystems.com}") String notifyTo,
                                               @Value("${opes.website-intake.mail-from:}") String mailFrom,
                                               @Value("${opes.website-intake.mail-attempts:3}") int attempts,
                                               @Value("${opes.website-intake.mail-backoff-millis:5000}") long backoff) {
        JavaMailSenderImpl sender = host.isBlank() || username.isBlank() ? null : sender(host.strip(), port, username.strip(), password);
        String from = mailFrom.isBlank() ? username.strip() : mailFrom.strip();
        String to = notifyTo.isBlank() ? "medicabria@opeshealthsystems.com" : notifyTo.strip();
        if (sender == null) LOG.warn("website intake: SMTP is not configured (SMTP_HOST / SMTP_USER); submissions are stored but no e-mail is sent");
        AtomicInteger n = new AtomicInteger();
        ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 2, 60, TimeUnit.SECONDS, new ArrayBlockingQueue<>(200), r -> {
            Thread t = new Thread(r, "website-intake-mail-" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        }, new ThreadPoolExecutor.AbortPolicy());
        return new MailInquiryNotifier(sender, new JdbcWebsiteInquiryRepository(jdbc, transactions), executor, from, to, attempts, backoff, Thread::sleep, clock);
    }

    static JavaMailSenderImpl sender(String host, String port, String username, String password) {
        int p;
        try { p = Integer.parseInt(port == null || port.isBlank() ? "465" : port.strip()); } catch (NumberFormatException e) { p = 465; }
        JavaMailSenderImpl s = new JavaMailSenderImpl();
        s.setHost(host);
        s.setPort(p);
        s.setUsername(username);
        s.setPassword(password);
        s.setDefaultEncoding("UTF-8");
        Properties props = s.getJavaMailProperties();
        props.put("mail.transport.protocol", "smtp");
        props.put("mail.smtp.auth", "true");
        if (p == 465) props.put("mail.smtp.ssl.enable", "true");
        else props.put("mail.smtp.starttls.enable", "true");
        props.put("mail.smtp.connectiontimeout", "10000");
        props.put("mail.smtp.timeout", "15000");
        props.put("mail.smtp.writetimeout", "15000");
        return s;
    }

    @Bean
    WebsiteIntakeService websiteIntakeService(JdbcTemplate jdbc, PlatformTransactionManager transactions, TenantScopedTransactions tx, AuditRecorder audit, Clock clock,
                                              MailInquiryNotifier notifier, @Value("${opes.website-intake.hash-salt:}") String salt,
                                              @Value("${opes.website-intake.per-address-per-hour:5}") int perAddress,
                                              @Value("${opes.website-intake.global-per-hour:120}") int global) {
        String s = salt == null || salt.isBlank() ? DEV_SALT : salt;
        if (s == DEV_SALT) LOG.warn("website intake: OPES_WEBSITE_INTAKE_HASH_SALT is not set; using the development salt");
        return new WebsiteIntakeService(new JdbcWebsiteInquiryRepository(jdbc, transactions), tx, audit, notifier, clock, s, new WebsiteIntakeService.Limits(perAddress, global));
    }
}
