package com.opeshealth.platform.infrastructure.mail;

import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.mail.EmailLogRepository;
import com.opeshealth.platform.application.mail.EmailLogService;
import com.opeshealth.platform.application.mail.WelcomeMailer;
import java.time.Clock;
import java.util.Properties;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Outgoing application e-mail (docs/EMAILS.md): the branded templates, the shared sender with its e-mail log (platform.email_log, V60820), the welcome
 * e-mails and the operators' log service. Configuration comes from the environment only (application.yml): SMTP_HOST, SMTP_PORT (465 = implicit SSL,
 * Hostinger; any other port uses STARTTLS), SMTP_USER, SMTP_PASSWORD, OPES_INTAKE_MAIL_FROM (blank = SMTP_USER), OPES_EMAIL_COPY_TO (BCC copy of e-mails to
 * others; blank = none), OPES_INTAKE_NOTIFY_TO (the team inbox, Reply-To of e-mails to others), OPES_WELCOME_EMAILS_ENABLED, OPES_PUBLIC_BASE_URL (images
 * and links). Without SMTP_HOST / SMTP_USER nothing is sent and every message is logged SKIPPED. Spring Boot's own spring.mail.* is NOT used, so no mail
 * health indicator can take /actuator/health down when the SMTP server is unreachable.
 */
@Configuration
public class MailConfig {
    private static final Logger LOG = LoggerFactory.getLogger(MailConfig.class);

    @Bean
    EmailTemplates emailTemplates(@Value("${opes.mail.public-base-url:https://medicabria.com}") String baseUrl) { return new EmailTemplates(baseUrl); }

    @Bean
    EmailLogRepository emailLogRepository(JdbcTemplate jdbc, PlatformTransactionManager transactions) { return new JdbcEmailLogRepository(jdbc, transactions); }

    @Bean
    EmailLogService emailLogService(EmailLogRepository repo, TenantScopedTransactions tx) { return new EmailLogService(repo, tx); }

    @Bean(destroyMethod = "close")
    BrandedMailer brandedMailer(EmailLogRepository log, ObjectProvider<Clock> clock,
                                @Value("${opes.mail.host:}") String host, @Value("${opes.mail.port:465}") String port,
                                @Value("${opes.mail.username:}") String username, @Value("${opes.mail.password:}") String password,
                                @Value("${opes.website-intake.mail-from:}") String mailFrom,
                                @Value("${opes.mail.copy-to:medicabria@opeshealthsystems.com}") String copyTo,
                                @Value("${opes.website-intake.mail-attempts:3}") int attempts,
                                @Value("${opes.website-intake.mail-backoff-millis:5000}") long backoff) {
        JavaMailSenderImpl sender = host.isBlank() || username.isBlank() ? null : sender(host.strip(), port, username.strip(), password);
        String from = mailFrom.isBlank() ? username.strip() : mailFrom.strip();
        if (sender == null) LOG.warn("mail: SMTP is not configured (SMTP_HOST / SMTP_USER); application e-mails are logged as SKIPPED and not sent");
        AtomicInteger n = new AtomicInteger();
        ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 2, 60, TimeUnit.SECONDS, new ArrayBlockingQueue<>(500), r -> {
            Thread t = new Thread(r, "app-mail-" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        }, new ThreadPoolExecutor.AbortPolicy());
        return new BrandedMailer(sender, from, copyTo, log, executor, attempts, backoff, Thread::sleep, clock.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    WelcomeMailer welcomeMailer(BrandedMailer mailer, EmailTemplates templates, @Value("${opes.mail.welcome-enabled:true}") boolean enabled,
                                @Value("${opes.website-intake.notify-to:medicabria@opeshealthsystems.com}") String teamInbox) {
        if (!enabled) LOG.info("mail: welcome e-mails are turned off (OPES_WELCOME_EMAILS_ENABLED=false)");
        return new MailWelcomeMailer(mailer, templates, enabled, teamInbox);
    }

    public static JavaMailSenderImpl sender(String host, String port, String username, String password) {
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
}
