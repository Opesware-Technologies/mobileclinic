package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.api.PlatformWebsiteInquiriesController;
import com.opeshealth.platform.api.ProblemAdvice;
import com.opeshealth.platform.api.PublicWebsiteIntakeController;
import com.opeshealth.platform.api.WebsiteIntakeProblemAdvice;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.websiteintake.InquiryNotifier;
import com.opeshealth.platform.application.websiteintake.WebsiteIntakeService;
import com.opeshealth.platform.application.websiteintake.WebsiteIntakeService.Limits;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.platform.infrastructure.websiteintake.JdbcWebsiteInquiryRepository;
import com.opeshealth.platform.infrastructure.websiteintake.MailInquiryNotifier;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mail.MailSendException;
import org.springframework.mail.MailSender;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Public website form intake (V60723) on real PostgreSQL as a NOBYPASSRLS login of opes_app: the SPA's exact request shapes, strict validation, honeypot,
 * 429 per address and global, stored first even when SMTP is down or not configured, the notification e-mail (to, Reply-To, subject, plain-text body,
 * bounded retry), operator-only listing / handling with audit, and the RLS scopes.
 */
class WebsiteIntakeTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String INBOX = "medicabria@opeshealthsystems.com";
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app, owner;
    private static DataSourceTransactionManager tm;
    private static RlsTenantScopedTransactions tx;
    private static JdbcWebsiteInquiryRepository repo;
    private static final List<String> AUDIT = new CopyOnWriteArrayList<>();

    /** In-memory MailSender: records every message; fails the first {@code failures} sends. */
    static final class FakeMail implements MailSender {
        final List<SimpleMailMessage> sent = new CopyOnWriteArrayList<>();
        final AtomicInteger calls = new AtomicInteger();
        volatile int failures;
        FakeMail(int failures) { this.failures = failures; }
        @Override public void send(SimpleMailMessage m) {
            if (calls.incrementAndGet() <= failures) throw new MailSendException("synthetic SMTP failure");
            sent.add(m);
        }
        @Override public void send(SimpleMailMessage... ms) { for (SimpleMailMessage m : ms) send(m); }
    }

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(WebsiteIntakeTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE wi_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_wi1','Synthetic Operator Tenant')");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("wi_login", "postgres"), "wi_login", "x");
        app = new JdbcTemplate(ds);
        tm = new DataSourceTransactionManager(ds);
        tx = new RlsTenantScopedTransactions(tm, app);
        repo = new JdbcWebsiteInquiryRepository(app, tm);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static MailInquiryNotifier notifier(MailSender sender) {
        return new MailInquiryNotifier(sender, repo, Runnable::run, "sales@medicabria.example", INBOX, 3, 0, ms -> { }, Clock.systemUTC());
    }

    private static WebsiteIntakeService service(InquiryNotifier n, Limits limits) {
        return new WebsiteIntakeService(repo, tx, (ctx, f, action, id, details) -> AUDIT.add(action + "|" + id + "|" + ctx.actorId()), n, Clock.systemUTC(),
                "synthetic-intake-salt-0123456789", limits);
    }

    private static MockMvc pub(WebsiteIntakeService s) {
        return MockMvcBuilders.standaloneSetup(new PublicWebsiteIntakeController(s, 0)).setControllerAdvice(new WebsiteIntakeProblemAdvice(), new ProblemAdvice()).build();
    }

    private static MockMvc ops(WebsiteIntakeService s) {
        return MockMvcBuilders.standaloneSetup(new PlatformWebsiteInquiriesController(s)).setControllerAdvice(new WebsiteIntakeProblemAdvice(), new ProblemAdvice()).build();
    }

    private static TenantContext ctx(String actor, String... roles) { return new TenantContext("ten_wi1", Set.of("*"), actor, Set.of(roles), false); }

    private static MockHttpServletRequestBuilder contact(String json, String address) {
        return post("/api/v1/public/contact-inquiries").with(r -> { r.setRemoteAddr(address); return r; }).contentType(MediaType.APPLICATION_JSON).content(json);
    }

    private static MockHttpServletRequestBuilder signup(String json, String address) {
        return post("/api/v1/public/signup-requests").with(r -> { r.setRemoteAddr(address); return r; }).contentType(MediaType.APPLICATION_JSON).content(json);
    }

    /** Exactly what src/platform/signup.ts submitContactInquiry sends. */
    private static String contactJson(String name, String email, String org, String type, String message, String honeypot) {
        return "{\"fullName\":\"" + name + "\",\"email\":\"" + email + "\",\"organization\":\"" + org + "\",\"facilityType\":\"district_hospital\",\"message\":\"" + message
                + "\",\"websiteHoneypot\":\"" + honeypot + "\",\"inquiryType\":\"" + type + "\",\"estimatedBudgetXaf\":\"25 000 000\",\"bedCapacity\":120,\"siteCount\":2,\"mobileAppRequired\":true}";
    }

    /** Exactly what src/platform/signup.ts submitSignupToSpringBoot sends. */
    private static String signupJson(String facility, String adminEmail, String honeypot) {
        return "{\"facilityType\":\"health_centre\",\"facilityName\":\"" + facility + "\",\"region\":\"Centre\",\"town\":\"Yaounde\",\"phone\":\"+237 6 99 00 00 00\","
                + "\"email\":\"desk@clinic.example\",\"licenceNumber\":\"LIC-0001\",\"adminName\":\"Synthetic Admin\",\"adminEmail\":\"" + adminEmail + "\","
                + "\"adminPhone\":\"+237 6 77 00 00 00\",\"planId\":\"essential\",\"termsAccepted\":true,\"websiteHoneypot\":\"" + honeypot + "\"}";
    }

    private static Map<String, Object> row(String ref) { return owner.queryForMap("select * from platform.website_inquiry where reference_code = ?", ref); }

    // ---- submissions and the e-mail -------------------------------------------------------------------------------------------------------------

    @Test
    void aContactInquiryIsStoredThenMailedToTheSalesInboxWithReplyToTheSubmitter() throws Exception {
        FakeMail mail = new FakeMail(0);
        MockMvc m = pub(service(notifier(mail), new Limits(100, 1000)));
        String body = m.perform(contact(contactJson("Ada Lovelace", "ada@hospital.example", "Synthetic District Hospital", "on_premise_perpetual", "Need a quote.\\nTwo sites.", ""), "10.1.0.1"))
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("NEW"))
                .andExpect(jsonPath("$.message").value("Thank you, our team will contact you at ada@hospital.example."))
                .andReturn().getResponse().getContentAsString();
        JsonNode r = JSON.readTree(body);
        String ref = r.get("referenceCode").asString();
        assertThat(ref).matches("ONP-\\d{4}-\\d{6}");
        assertThat(r.get("submittedAt").asString()).isNotBlank();

        Map<String, Object> stored = row(ref);
        assertThat(stored.get("kind")).isEqualTo("on_premise_perpetual");
        assertThat(stored.get("status")).isEqualTo("NEW");
        assertThat(stored.get("notify_status")).isEqualTo("SENT");
        assertThat(stored.get("details").toString()).contains("\"bedCapacity\": 120").contains("\"mobileAppRequired\": true");
        assertThat(stored.get("submitter_hash").toString()).matches("[0-9a-f]{64}");
        assertThat(owner.queryForObject("select string_agg(t::text, ' ') from platform.website_inquiry t", String.class)).doesNotContain("10.1.0.1");

        assertThat(mail.sent).hasSize(1);
        SimpleMailMessage msg = mail.sent.get(0);
        assertThat(msg.getTo()).containsExactly(INBOX);
        assertThat(msg.getReplyTo()).isEqualTo("ada@hospital.example");
        assertThat(msg.getFrom()).isEqualTo("sales@medicabria.example");
        assertThat(msg.getSubject()).isEqualTo("[Medicabria] New on-premise proposal request from Ada Lovelace (Synthetic District Hospital)");
        assertThat(msg.getText()).contains("Reference: " + ref).contains("Name: Ada Lovelace").contains("E-mail: ada@hospital.example")
                .contains("Organisation: Synthetic District Hospital").contains("bedCapacity: 120").contains("Message:\nNeed a quote.\nTwo sites.").doesNotContain("10.1.0.1");
    }

    @Test
    void aSignupRequestKeepsEveryFieldAndNeverCreatesATenant() throws Exception {
        FakeMail mail = new FakeMail(0);
        MockMvc m = pub(service(notifier(mail), new Limits(100, 1000)));
        int tenants = owner.queryForObject("select count(*) from platform.tenants", Integer.class);
        String ref = JSON.readTree(m.perform(signup(signupJson("Synthetic Health Centre", "admin@clinic.example", ""), "10.1.0.2")).andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString()).get("referenceCode").asString();
        assertThat(ref).startsWith("MED-");
        Map<String, Object> stored = row(ref);
        assertThat(stored.get("kind")).isEqualTo("signup_request");
        assertThat(stored.get("full_name")).isEqualTo("Synthetic Admin");
        assertThat(stored.get("organization")).isEqualTo("Synthetic Health Centre");
        assertThat(stored.get("details").toString()).contains("LIC-0001").contains("Yaounde").contains("essential");
        assertThat(owner.queryForObject("select count(*) from platform.tenants", Integer.class)).isEqualTo(tenants);
        assertThat(mail.sent.get(0).getSubject()).isEqualTo("[Medicabria] New facility sign-up request from Synthetic Admin (Synthetic Health Centre)");
        assertThat(mail.sent.get(0).getReplyTo()).isEqualTo("admin@clinic.example");
    }

    @Test
    void theSubmissionIsStoredAnd202EvenWhenSmtpFailsOrIsNotConfigured() throws Exception {
        FakeMail down = new FakeMail(99);
        MockMvc m = pub(service(notifier(down), new Limits(100, 1000)));
        String ref = JSON.readTree(m.perform(contact(contactJson("Grace Hopper", "grace@clinic.example", "Synthetic Clinic", "general_contact", "Hello", ""), "10.1.0.3"))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString()).get("referenceCode").asString();
        assertThat(down.calls.get()).isEqualTo(3);   // bounded retry
        assertThat(row(ref).get("notify_status")).isEqualTo("FAILED");
        assertThat(row(ref).get("notify_attempts")).isEqualTo(3);

        FakeMail flaky = new FakeMail(1);
        String ref2 = JSON.readTree(pub(service(notifier(flaky), new Limits(100, 1000))).perform(contact(contactJson("Grace Hopper", "grace@clinic.example", "Synthetic Clinic", "cloud_saas", "Hello", ""), "10.1.0.3"))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString()).get("referenceCode").asString();
        assertThat(row(ref2).get("notify_status")).isEqualTo("SENT");
        assertThat(row(ref2).get("notify_attempts")).isEqualTo(2);

        String ref3 = JSON.readTree(pub(service(notifier(null), new Limits(100, 1000))).perform(contact(contactJson("Grace Hopper", "grace@clinic.example", "Synthetic Clinic", "custom_enterprise", "Hello", ""), "10.1.0.3"))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString()).get("referenceCode").asString();
        assertThat(ref3).startsWith("ENT-");
        assertThat(row(ref3).get("notify_status")).isEqualTo("SKIPPED");

        // a notifier that blows up can never fail the request either
        InquiryNotifier broken = i -> { throw new IllegalStateException("boom"); };
        String ref5 = JSON.readTree(pub(service(broken, new Limits(100, 1000))).perform(contact(contactJson("Grace Hopper", "grace@clinic.example", "Synthetic Clinic", "general_contact", "Hello", ""), "10.1.0.3"))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString()).get("referenceCode").asString();
        assertThat(row(ref5).get("status")).isEqualTo("NEW");
        MailInquiryNotifier rejecting = new MailInquiryNotifier(new FakeMail(0), repo, r -> { throw new java.util.concurrent.RejectedExecutionException(); }, "a@b.example", INBOX, 3, 0,
                ms -> { }, Clock.systemUTC());
        String ref4 = JSON.readTree(pub(service(rejecting, new Limits(100, 1000))).perform(contact(contactJson("Grace Hopper", "grace@clinic.example", "Synthetic Clinic", "general_contact", "Hello", ""), "10.1.0.3"))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString()).get("referenceCode").asString();
        assertThat(row(ref4).get("notify_status")).isEqualTo("FAILED");
    }

    // ---- hostile input ----------------------------------------------------------------------------------------------------------------------------

    @Test
    void invalidInputIs400AndAFilledHoneypotIsAnsweredLikeASuccessButStoresAndSendsNothing() throws Exception {
        FakeMail mail = new FakeMail(0);
        MockMvc m = pub(service(notifier(mail), new Limits(100, 1000)));
        int before = owner.queryForObject("select count(*) from platform.website_inquiry", Integer.class);
        for (String bad : List.of("not json", "[]", "{}",
                contactJson("A", "a@b.example", "Org", "general_contact", "hi", ""),                                // name too short
                contactJson("Ada", "not-an-email", "Org", "general_contact", "hi", ""),
                contactJson("Ada", "a@b.example", "", "general_contact", "hi", ""),
                contactJson("Ada", "a@b.example", "Org", "bogus_type", "hi", ""),
                contactJson("Ada www.spam.example", "a@b.example", "Org", "general_contact", "hi", ""),
                contactJson("Ada\\u0000", "a@b.example", "Org", "general_contact", "hi", ""),
                contactJson("Ada\\nBcc: x@y.example", "a@b.example", "Org", "general_contact", "hi", ""),          // header injection attempt
                contactJson("Ada", "a@b.example\\nBcc: x@y.example", "Org", "general_contact", "hi", ""),
                contactJson("Ada", "a@b.example", "Org", "general_contact", "http://1.example http://2.example http://3.example http://4.example", ""),
                contactJson("Ada", "a@b.example", "Org", "general_contact", "x".repeat(4001), ""),
                "{\"fullName\":\"Ada\",\"email\":\"a@b.example\",\"organization\":\"Org\",\"bedCapacity\":\"many\"}",
                "{\"fullName\":\"Ada\",\"email\":\"a@b.example\",\"organization\":\"Org\",\"bedCapacity\":-1}",
                "{\"fullName\":\"Ada\",\"email\":\"a@b.example\",\"organization\":\"Org\",\"mobileAppRequired\":\"yes\"}",
                "{\"fullName\":\"Ada\",\"email\":\"a@b.example\",\"organization\":\"Org\",\"message\":\"" + "y".repeat(33_000) + "\"}"))
            m.perform(contact(bad, "10.2.0.1")).andExpect(status().isBadRequest());
        for (String bad : List.of(signupJson("Synthetic Health Centre", "bad", ""), signupJson("ab", "a@b.example", ""),
                signupJson("Synthetic Health Centre", "a@b.example", "").replace("\"termsAccepted\":true", "\"termsAccepted\":false"),
                signupJson("Synthetic Health Centre", "a@b.example", "").replace("+237 6 99 00 00 00", "call me"),
                signupJson("Synthetic Health Centre", "a@b.example", "").replace("health_centre", "<script>")))
            m.perform(signup(bad, "10.2.0.1")).andExpect(status().isBadRequest());
        // honeypot: same 202 shape, nothing stored, nothing sent
        m.perform(contact(contactJson("Bot", "bot@spam.example", "Spam Inc", "general_contact", "buy", "http://spam.example"), "10.2.0.1"))
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.referenceCode").exists()).andExpect(jsonPath("$.status").value("NEW"));
        m.perform(signup(signupJson("Bot Clinic", "bot@spam.example", "filled"), "10.2.0.1")).andExpect(status().isAccepted());
        m.perform(contact("{\"fullName\":\"Bot\",\"email\":\"bot@spam.example\",\"organization\":\"Spam\",\"website\":\"x\"}", "10.2.0.1")).andExpect(status().isAccepted());
        assertThat(owner.queryForObject("select count(*) from platform.website_inquiry", Integer.class)).isEqualTo(before);
        assertThat(mail.sent).isEmpty();
    }

    @Test
    void perAddressAndGlobalLimitsAnswer429WithRetryAfter() throws Exception {
        MockMvc m = pub(service(notifier(null), new Limits(2, 3)));
        String ok = contactJson("Ada Lovelace", "ada@hospital.example", "Synthetic Hospital", "general_contact", "hi", "");
        m.perform(contact(ok, "10.3.0.1")).andExpect(status().isAccepted());
        m.perform(contact(ok, "10.3.0.1")).andExpect(status().isAccepted());
        m.perform(contact(ok, "10.3.0.1")).andExpect(status().isTooManyRequests()).andExpect(header().exists("Retry-After"));
        m.perform(signup(signupJson("Synthetic Health Centre", "a@b.example", ""), "10.3.0.1")).andExpect(status().isTooManyRequests());   // same address, other form
        m.perform(contact(ok, "10.3.0.2")).andExpect(status().isAccepted());
        m.perform(contact(ok, "10.3.0.3")).andExpect(status().isTooManyRequests());   // global
    }

    // ---- operators --------------------------------------------------------------------------------------------------------------------------------

    @Test
    void onlyPlatformOperatorsListAndHandleSubmissionsAndHandlingIsAudited() throws Exception {
        WebsiteIntakeService s = service(notifier(null), new Limits(100, 1000));
        String ref = JSON.readTree(pub(s).perform(contact(contactJson("Linus", "linus@clinic.example", "Operators Clinic", "cloud_saas", "Call me", ""), "10.4.0.1"))
                .andReturn().getResponse().getContentAsString()).get("referenceCode").asString();
        String id = row(ref).get("id").toString();
        MockMvc ops = ops(s);
        for (String role : List.of("admin", "clinician", "triage_nurse", "patient", "accountant", "research_officer")) {
            TenantContextHolder.set(ctx("u-" + role, role));
            ops.perform(get("/api/v1/platform/website-inquiries")).andExpect(status().isForbidden());
            ops.perform(post("/api/v1/platform/website-inquiries/" + id + "/handled")).andExpect(status().isForbidden());
        }
        assertThat(row(ref).get("status")).isEqualTo("NEW");

        TenantContextHolder.set(ctx("op-1", "saas_admin"));
        ops.perform(get("/api/v1/platform/website-inquiries").param("kind", "cloud_saas")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.referenceCode == '" + ref + "')].email").value("linus@clinic.example"))
                .andExpect(jsonPath("$.items[?(@.referenceCode == '" + ref + "')].notifyStatus").value("SKIPPED"));
        TenantContextHolder.set(ctx("op-2", "platform_admin"));
        ops.perform(post("/api/v1/platform/website-inquiries/" + id + "/handled")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("HANDLED")).andExpect(jsonPath("$.handledBy").value("op-2"));
        ops.perform(post("/api/v1/platform/website-inquiries/" + id + "/handled")).andExpect(status().isConflict());
        ops.perform(post("/api/v1/platform/website-inquiries/00000000-0000-0000-0000-000000000000/handled")).andExpect(status().isNotFound());
        ops.perform(get("/api/v1/platform/website-inquiries").param("status", "BOGUS")).andExpect(status().isBadRequest());
        ops.perform(get("/api/v1/platform/website-inquiries").param("status", "HANDLED")).andExpect(jsonPath("$.items[?(@.id == '" + id + "')]").exists());
        assertThat(AUDIT).contains("HANDLE_WEBSITE_INQUIRY|" + id + "|op-2");
    }

    // ---- database guarantees ----------------------------------------------------------------------------------------------------------------------

    @Test
    void theDatabaseScopesHoldWithoutTheService() {
        owner.update("insert into platform.website_inquiry (id, reference_code, kind, full_name, email, organization, submitter_hash, created_at) values "
                + "('33333333-3333-3333-3333-333333333333', 'INQ-2026-000001', 'general_contact', 'Seed', 'seed@x.example', 'Seed Org', ?, now())", "a".repeat(64));
        assertThat(app.queryForObject("select count(*) from platform.website_inquiry", Integer.class)).isZero();
        TransactionTemplate t = new TransactionTemplate(tm);
        // the public scope can only insert a NEW row; it reads nothing and cannot pre-handle
        t.executeWithoutResult(s -> {
            app.queryForObject("select set_config('app.website_intake', 'public', true)", String.class);
            assertThat(app.queryForObject("select count(*) from platform.website_inquiry", Integer.class)).isZero();
        });
        assertThatThrownBy(() -> t.executeWithoutResult(s -> {
            app.queryForObject("select set_config('app.website_intake', 'public', true)", String.class);
            app.update("insert into platform.website_inquiry (id, reference_code, kind, full_name, email, organization, submitter_hash, created_at, status, handled_by, handled_at) values "
                    + "('44444444-4444-4444-4444-444444444444', 'INQ-2026-000002', 'general_contact', 'X', 'x@x.example', 'X Org', ?, now(), 'HANDLED', 'me', now())", "b".repeat(64));
        })).rootCause().hasMessageContaining("row-level security");
        assertThatThrownBy(() -> t.executeWithoutResult(s -> {
            app.queryForObject("select set_config('app.platform_actor', 'op-1', true)", String.class);
            app.update("delete from platform.website_inquiry");
        })).rootCause().hasMessageContaining("permission denied");
        assertThat(owner.queryForObject("select relforcerowsecurity from pg_class where oid = 'platform.website_inquiry'::regclass", Boolean.class)).isTrue();
    }
}
