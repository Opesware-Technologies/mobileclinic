package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.platform.application.mail.EmailLogRepository;
import com.opeshealth.platform.application.mail.WelcomeMailer;
import com.opeshealth.platform.application.mail.WelcomeMailer.Welcome;
import com.opeshealth.platform.application.websiteintake.WebsiteInquiryRepository.Inquiry;
import com.opeshealth.platform.infrastructure.mail.BrandedMailer;
import com.opeshealth.platform.infrastructure.mail.EmailHtml;
import com.opeshealth.platform.infrastructure.mail.EmailTemplates;
import com.opeshealth.platform.infrastructure.mail.EmailTemplates.Rendered;
import com.opeshealth.platform.infrastructure.mail.MailWelcomeMailer;
import jakarta.mail.BodyPart;
import jakarta.mail.Message;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/**
 * The branded e-mails (docs/EMAILS.md) without a database: every template escapes every variable, carries the logo / seal URLs, has a plain-text part and
 * a French variant; the welcome mailer honours its toggle and address validation and never carries a secret; the sender writes multipart/alternative with
 * the owner BCC copy and logs exactly what it sent.
 * <p>
 * {@code mvn test -Dtest=BrandedEmailsTest -Demail.previews.regen=true} rewrites docs/email-previews/*.html (sample data) for the owner to open.
 */
class BrandedEmailsTest {
    private static final String HOSTILE = "<script>alert(\"x\")</script> & 'q' <img src=x onerror=alert(1)>";
    private static final EmailTemplates T = new EmailTemplates("https://medicabria.com/");

    static Inquiry inquiry(String kind, String name, String org, String message) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("estimatedBudgetXaf", "25 000 000");
        details.put("bedCapacity", 120);
        return new Inquiry("11111111-1111-1111-1111-111111111111", "ONP-2026-123456", kind, name, "ada@hospital.example", org, "district_hospital", message, details, "NEW",
                Instant.parse("2026-11-27T09:30:00Z"), null, null, "PENDING", 0, 1);
    }

    static Welcome welcome(String kind, String name, String facility, String lang) {
        return new Welcome(kind, "nurse@clinic.example", name, facility, "admin".equals(kind) ? "admin" : (WelcomeMailer.TENANT_ADMIN.equals(kind) ? "admin" : null), lang, "ten_demo");
    }

    private static List<Rendered> everyTemplate(String name, String org, String message) {
        List<Rendered> out = new ArrayList<>();
        for (String lang : List.of("en", "fr")) {
            for (String kind : List.of("general_contact", "cloud_saas", "on_premise_perpetual", "custom_enterprise", "signup_request"))
                out.add(T.acknowledgement(inquiry(kind, name, org, message), lang));
            out.add(T.welcome(welcome(WelcomeMailer.TENANT_ADMIN, name, org, lang)));
            out.add(T.welcome(welcome(WelcomeMailer.STAFF, name, org, lang)));
        }
        out.add(T.internalNotice(inquiry("on_premise_perpetual", name, org, message), "fr"));
        return out;
    }

    @Test
    void everyTemplateEscapesEveryVariableAndHasTheBrandImagesAndATextPart() {
        for (Rendered r : everyTemplate(HOSTILE, HOSTILE, HOSTILE + "\nsecond line")) {
            assertThat(r.html()).as(r.subject()).doesNotContain("<script>").doesNotContain("<img src=x").doesNotContain("alert(\"x\")")
                    .contains("&lt;script&gt;alert(&quot;x&quot;)&lt;/script&gt; &amp; &#39;q&#39;");
            assertThat(r.html()).contains("src=\"https://medicabria.com/email/logo.png\"").contains("src=\"https://medicabria.com/email/seal.png\"")
                    .contains("alt=\"Medicabria IHIS\"").contains("alt=\"Medicabria seal\"");
            assertThat(r.html()).contains("https://wa.me/237670416238").contains("medicabria@opeshealthsystems.com").contains("max-width:600px")
                    .doesNotContain("background-image").doesNotContain("url(");
            assertThat(r.html()).contains("Opes Health Systems");
            assertThat(r.text()).isNotBlank().doesNotContain("&lt;").doesNotContain("<td").doesNotContain("<p ");   // text part: plain, nothing escaped or tagged
            assertThat(r.subject()).doesNotContain("\n").doesNotContain("\r");
            assertThat((r.html() + r.text()).toLowerCase()).doesNotContain("password:").doesNotContain("token");
        }
    }

    @Test
    void theAcknowledgementSubjectCarriesOnlyTheReferenceAndFrenchIsFrench() {
        Rendered en = T.acknowledgement(inquiry("cloud_saas", HOSTILE, HOSTILE, "m"), "en");
        assertThat(en.subject()).isEqualTo("Medicabria: we received your request (ONP-2026-123456)");
        assertThat(en.html()).contains("lang=\"en\"").contains("We received your request").contains("Start your 90-day free trial").contains("https://medicabria.com/signup")
                .contains("Vous préférez le français");   // the short French line of an English message
        Rendered fr = T.acknowledgement(inquiry("cloud_saas", "Marie", "Clinique", "m"), "fr-CM");
        assertThat(fr.language()).isEqualTo("fr");
        assertThat(fr.subject()).isEqualTo("Medicabria : nous avons bien reçu votre demande (ONP-2026-123456)");
        assertThat(fr.html()).contains("lang=\"fr\"").contains("Nous avons bien reçu votre demande").contains("Développé par Opes Health Systems");
        assertThat(fr.text()).contains("Votre référence : ONP-2026-123456");
        Rendered trial = T.acknowledgement(inquiry("signup_request", "Ada", "Synthetic Centre", null), "en");
        assertThat(trial.html()).doesNotContain("/signup\"").contains("sign-in details");
        Rendered welcomeFr = T.welcome(welcome(WelcomeMailer.STAFF, "Awa", "Hôpital Synthétique", "fr"));
        assertThat(welcomeFr.subject()).isEqualTo("Bienvenue sur Medicabria");
        assertThat(welcomeFr.html()).contains("Se connecter").contains("https://medicabria.com/login").contains("Hôpital Synthétique").contains("Membre du personnel");
        Rendered admin = T.welcome(welcome(WelcomeMailer.TENANT_ADMIN, "Ada", "Synthetic Hospital", "en"));
        assertThat(admin.html()).contains("Facility administrator").contains("two-step verification").contains("mobile app");
        assertThat(T.internalNotice(inquiry("cloud_saas", "Ada", "Org", null), "en").subject()).isEqualTo("[Medicabria] New cloud SaaS inquiry from Ada (Org)");
    }

    @Test
    void theBaseUrlIsConfigurableAndMustBeHttp() {
        EmailTemplates staging = new EmailTemplates("https://staging.medicabria.example");
        assertThat(staging.welcome(welcome(WelcomeMailer.STAFF, "A", "B", "en")).html()).contains("https://staging.medicabria.example/email/logo.png")
                .contains("https://staging.medicabria.example/login");
        assertThatThrownBy(() -> new EmailTemplates("javascript:alert(1)")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new EmailTemplates("https://x.example/\"><script>")).isInstanceOf(IllegalArgumentException.class);
        assertThat(EmailHtml.esc("<a href=\"x\">'&'</a>")).isEqualTo("&lt;a href=&quot;x&quot;&gt;&#39;&amp;&#39;&lt;/a&gt;");
    }

    // ---- sending -------------------------------------------------------------------------------------------------------------------------------

    /** Mock JavaMailSender (no network). */
    static final class FakeMail extends JavaMailSenderImpl {
        final List<MimeMessage> sent = new CopyOnWriteArrayList<>();
        @Override protected void doSend(MimeMessage[] ms, Object[] originals) { sent.addAll(List.of(ms)); }
    }

    /** In-memory e-mail log. */
    static final class MemLog implements EmailLogRepository {
        final Map<String, Entry> rows = new LinkedHashMap<>();
        @Override public synchronized void insert(Entry e) { rows.put(e.id(), e); }
        @Override public synchronized void recordOutcome(String id, String status, int attempts, String lastError, Instant sentAt) {
            Entry e = rows.get(id);
            rows.put(id, new Entry(e.id(), e.createdAt(), e.kind(), e.recipient(), e.cc(), e.bcc(), e.replyTo(), e.subject(), e.htmlBody(), e.textBody(), e.language(),
                    e.relatedRef(), status, attempts, lastError, sentAt));
        }
        @Override public void bindPlatformActor(String actorId) { }
        @Override public List<Entry> list(String kind, String status, String q, int offset, int limit) { return List.copyOf(rows.values()); }
        @Override public Optional<Entry> find(String id) { return Optional.ofNullable(rows.get(id)); }
    }

    static String part(MimeMessage m, String type) throws Exception {
        MimeMultipart mp = (MimeMultipart) m.getContent();
        for (int i = 0; i < mp.getCount(); i++) { BodyPart bp = mp.getBodyPart(i); if (bp.isMimeType(type)) return (String) bp.getContent(); }
        return null;
    }

    @Test
    void theWelcomeMailerSendsAMultipartMessageWithTheOwnerCopyAndLogsExactlyWhatItSent() throws Exception {
        FakeMail mail = new FakeMail();
        MemLog log = new MemLog();
        BrandedMailer mailer = new BrandedMailer(mail, "no-reply@medicabria.example", "owner@medicabria.example", log, Runnable::run, 3, 0, ms -> { }, Clock.systemUTC());
        new MailWelcomeMailer(mailer, T, true, "team@medicabria.example").welcome(welcome(WelcomeMailer.STAFF, "Awa\r\nBcc: evil@x.example", "Synthetic Hospital", "en"));
        assertThat(mail.sent).hasSize(1);
        MimeMessage m = mail.sent.get(0);
        assertThat(m.getContentType()).startsWith("multipart/alternative");
        assertThat(((InternetAddress) m.getRecipients(Message.RecipientType.TO)[0]).getAddress()).isEqualTo("nurse@clinic.example");
        assertThat(((InternetAddress) m.getRecipients(Message.RecipientType.BCC)[0]).getAddress()).isEqualTo("owner@medicabria.example");
        assertThat(m.getRecipients(Message.RecipientType.BCC)).hasSize(1);
        assertThat(((InternetAddress) m.getReplyTo()[0]).getAddress()).isEqualTo("team@medicabria.example");
        assertThat(((InternetAddress) m.getFrom()[0]).getPersonal()).isEqualTo("Medicabria");
        assertThat(m.getSubject()).isEqualTo("Welcome to Medicabria");
        assertThat(part(m, "text/html")).contains("Awa Bcc: evil@x.example");   // a name is one line in the body, never a header
        assertThat(log.rows.values()).singleElement().satisfies(e -> {
            assertThat(e.kind()).isEqualTo("welcome_staff");
            assertThat(e.status()).isEqualTo("SENT");
            assertThat(e.bcc()).isEqualTo("owner@medicabria.example");
            assertThat(e.htmlBody()).isEqualTo(part(m, "text/html"));
            assertThat(e.textBody()).isEqualTo(part(m, "text/plain"));
        });
    }

    @Test
    void noWelcomeWhenTurnedOffOrTheAddressIsInvalidAndNoCopyWhenCopyToIsBlank() {
        FakeMail mail = new FakeMail();
        MemLog log = new MemLog();
        BrandedMailer mailer = new BrandedMailer(mail, "no-reply@medicabria.example", "", log, Runnable::run, 3, 0, ms -> { }, Clock.systemUTC());
        new MailWelcomeMailer(mailer, T, false, null).welcome(welcome(WelcomeMailer.STAFF, "A", "B", "en"));
        assertThat(mail.sent).isEmpty();
        assertThat(log.rows).isEmpty();
        MailWelcomeMailer on = new MailWelcomeMailer(mailer, T, true, null);
        for (String bad : List.of("not-an-address", "a@b", "x@y.example\r\nBcc: z@w.example", ""))
            on.welcome(new Welcome(WelcomeMailer.STAFF, bad, "A", "B", null, "en", "r"));
        assertThat(mail.sent).isEmpty();
        on.welcome(welcome(WelcomeMailer.STAFF, "A", "B", "en"));
        assertThat(mail.sent).hasSize(1);
        assertThat(log.rows.values()).singleElement().satisfies(e -> assertThat(e.bcc()).isNull());
        // SMTP not configured: logged SKIPPED, nothing thrown
        BrandedMailer off = new BrandedMailer(null, "", "owner@medicabria.example", log, Runnable::run, 3, 0, ms -> { }, Clock.systemUTC());
        new MailWelcomeMailer(off, T, true, null).welcome(welcome(WelcomeMailer.TENANT_ADMIN, "A", "B", "en"));
        assertThat(log.rows.values()).extracting(EmailLogRepository.Entry::status).containsExactly("SENT", "SKIPPED");
        // the port helper never lets a mailer break account creation
        WelcomeMailer.safely(w -> { throw new IllegalStateException("boom"); }, welcome(WelcomeMailer.STAFF, "A", "B", "en"));
    }

    // ---- previews --------------------------------------------------------------------------------------------------------------------------------

    @Test
    void previewsAreWrittenOnRequest() throws Exception {
        if (System.getProperty("email.previews.regen") == null) return;
        Path dir = Path.of("docs/email-previews");
        Files.createDirectories(dir);
        Map<String, Rendered> previews = new LinkedHashMap<>();
        previews.put("inquiry-ack-en", T.acknowledgement(inquiry("on_premise_perpetual", "Ada Mbarga", "Synthetic District Hospital", "Two sites, 120 beds."), "en"));
        previews.put("inquiry-ack-fr", T.acknowledgement(inquiry("cloud_saas", "Marie Ngo", "Clinique Synthétique de Bonapriso", "Bonjour"), "fr"));
        previews.put("signup-ack-en", T.acknowledgement(new Inquiry("2", "MED-2026-482913", "signup_request", "Paul Tchoua", "paul@clinic.example", "Centre de Santé Synthétique",
                "health_centre", null, Map.of(), "NEW", Instant.parse("2026-11-27T09:30:00Z"), null, null, "PENDING", 0, 1), "en"));
        previews.put("inquiry-notice", T.internalNotice(inquiry("on_premise_perpetual", "Ada Mbarga", "Synthetic District Hospital", "We need a quote.\nTwo sites, 120 beds."), "en"));
        previews.put("welcome-tenant-admin-en", T.welcome(new Welcome(WelcomeMailer.TENANT_ADMIN, "admin@hospital.example", "Dr Ada Mbarga", "Synthetic District Hospital", "admin", "en", "ten_demo")));
        previews.put("welcome-staff-fr", T.welcome(new Welcome(WelcomeMailer.STAFF, "awa@hospital.example", "Awa Fotso", "Hôpital Synthétique d’Akwa", null, "fr", "ten_demo/uid")));
        for (var e : previews.entrySet()) {
            Files.writeString(dir.resolve(e.getKey() + ".html"), e.getValue().html(), StandardCharsets.UTF_8);
            Files.writeString(dir.resolve(e.getKey() + ".txt"), e.getValue().text(), StandardCharsets.UTF_8);
        }
    }
}
