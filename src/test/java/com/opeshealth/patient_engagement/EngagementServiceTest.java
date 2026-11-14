package com.opeshealth.patient_engagement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.patient_engagement.api.EngagementProblemAdvice;
import com.opeshealth.patient_engagement.api.MessagesController;
import com.opeshealth.patient_engagement.api.NotificationTemplatesController;
import com.opeshealth.patient_engagement.api.NotificationsController;
import com.opeshealth.patient_engagement.application.EngagementException;
import com.opeshealth.patient_engagement.application.EngagementException.Kind;
import com.opeshealth.patient_engagement.application.EngagementService;
import com.opeshealth.patient_engagement.application.EngagementService.DispatchInput;
import com.opeshealth.patient_engagement.application.EngagementService.TemplateInput;
import com.opeshealth.patient_engagement.domain.Engagement.*;
import com.opeshealth.patient_engagement.infrastructure.JdbcEngagementRepository;
import com.opeshealth.patient_engagement.infrastructure.OutboxEngagementEvents;
import com.opeshealth.patient_engagement.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Programme enrolments and advisories on real PostgreSQL as the NOBYPASSRLS app role: services (RLS read+write, roles, idempotency, confidentiality) and the HTTP layer. */
class EngagementServiceTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static EngagementService svc;
        private static MockMvc mvc;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(EngagementServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE en_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_e' || g, 'E' || g FROM generate_series(1, 10) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_e9','api.patient_engagement',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("en_login", "postgres"), "en_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        var idem = new JdbcIdempotencyKeys(app);
        svc = new EngagementService(tx, new JdbcEngagementRepository(app), new PatientAccessPatientDirectory(patients), new OutboxEngagementEvents(app), idem, CLOCK);
        mvc = MockMvcBuilders.standaloneSetup(new MessagesController(svc, flags), new NotificationTemplatesController(svc, flags), new NotificationsController(svc, flags)).setControllerAdvice(new EngagementProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false); }
    private static void as(String tenant, String role, String... fac) { TenantContextHolder.set(ctx(tenant, role, fac)); }

    private static Patient patient(String tenant, String name, Patient.Language lang, String phone) {
        return patients.register(ctx(tenant, "admin", "f1"), "f1", new Patient(null, null, null, null, name, 33, Patient.Gender.FEMALE, phone, "V", null, null, null, null, List.of(), List.of(), lang, null, 0));
    }

    private static TemplateInput tpl(String code, Category cat, List<Channel> channels, boolean active) {
        return new TemplateInput(code, cat, "N", "N", channels, "S", "S", "Hello {{patientName}} at {{facilityName}} on {{date}}", "Bonjour {{patientName}} a {{facilityName}} le {{date}}", List.of("{{patientName}}"), true, active);
    }

    private static int count(TenantContext c, String sql) { return tx.execute(c, () -> app.queryForObject(sql, Integer.class)); }

    private static EngagementException fail(Runnable r) {
        try { r.run(); } catch (EngagementException e) { return e; }
        throw new AssertionError("expected EngagementException");
    }

    private static ResultActions send(String url, String body, String key) throws Exception {
        var r = post(url).contentType(MediaType.APPLICATION_JSON).content(body);
        if (key != null) r.header("Idempotency-Key", key);
        return mvc.perform(r);
    }

    private static JsonNode body(ResultActions a) throws Exception { return JSON.readTree(a.andReturn().getResponse().getContentAsString()); }

    @Test
    void chatMessagesDefaultChannelOrderingPagingAndAppendOnly() {
        var c = ctx("ten_e1", "clinician", "f1");
        var m1 = svc.sendMessage(c, "f1", null, "first", null);
        assertThat(m1.channelId()).isEqualTo("general");
        assertThat(m1.senderName()).isEqualTo("u-clinician");
        svc.sendMessage(c, "f1", "general", "second", "Nurse Joy");
        svc.sendMessage(c, "f1", "ward-a", "elsewhere", null);
        var p1 = svc.messages(c, null, null, 1);
        assertThat(p1.items()).singleElement().satisfies(m -> assertThat(m.text()).isEqualTo("second"));      // newest first
        var p2 = svc.messages(c, "general", p1.nextCursor(), 5);
        assertThat(p2.items()).singleElement().satisfies(m -> assertThat(m.text()).isEqualTo("first"));
        assertThat(svc.messages(c, "ward-a", null, 5).items()).hasSize(1);
        assertThat(fail(() -> svc.sendMessage(c, "f1", "general", " ", null)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.sendMessage(c, "f2", "general", "x", null)).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("update patient_engagement.chat_message set body = 'x'"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("delete from patient_engagement.chat_message"))).isInstanceOf(Exception.class);
    }

    @Test
    void templatesAreAdminOnlyUniqueAndIdempotent() {
        var admin = ctx("ten_e2", "admin", "f1");
        var t = svc.registerTemplate(admin, tpl("TPL-1", Category.APPOINTMENTS, List.of(Channel.SMS), true), "k1");
        assertThat(svc.registerTemplate(admin, tpl("TPL-1", Category.APPOINTMENTS, List.of(Channel.SMS), true), "k1").id()).isEqualTo(t.id());
        assertThat(fail(() -> svc.registerTemplate(admin, tpl("TPL-1", Category.BILLING, List.of(Channel.SMS), true), "k2")).kind()).isEqualTo(Kind.INVALID);          // duplicate code
        assertThat(fail(() -> svc.registerTemplate(admin, tpl("TPL-2", Category.BILLING, List.of(), true), "k3")).kind()).isEqualTo(Kind.INVALID);                      // no channel
        assertThat(fail(() -> svc.registerTemplate(admin, tpl("TPL-1", Category.APPOINTMENTS, List.of(Channel.EMAIL), true), "k1")).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> svc.registerTemplate(ctx("ten_e2", "clinician", "f1"), tpl("TPL-9", Category.BILLING, List.of(Channel.SMS), true), "k4")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(svc.templates(ctx("ten_e2", "clinician", "f1"), Category.APPOINTMENTS, true, null, 10).items()).hasSize(1);
        assertThat(svc.templates(admin, null, false, null, 10).items()).isEmpty();
    }

    @Test
    void dispatchRendersInThePatientsLanguageAndQueuesNeverDelivered() {
        var admin = ctx("ten_e3", "admin", "f1");
        var t = svc.registerTemplate(admin, tpl("TPL-RX-1", Category.RESULTS, List.of(Channel.SMS, Channel.EMAIL), true), "t");
        var fr = patient("ten_e3", "Marie Ngono", null, "+237600000111");
        var en = patient("ten_e3", "John Doe", Patient.Language.PIDGIN, "+237600000112");
        var a = svc.dispatch(admin, new DispatchInput(t.id(), fr.id(), Channel.SMS, null, "Clinic X"), "d1");
        var b = svc.dispatch(admin, new DispatchInput(t.id(), en.id(), Channel.SMS, null, "Clinic X"), "d2");
        assertThat(a.message()).startsWith("[SMS] · FR · TPL-RX-1: Bonjour Marie Ngono a Clinic X le ");
        assertThat(b.message()).startsWith("[SMS] · EN · TPL-RX-1: Hello John Doe at Clinic X on ");
        assertThat(a.status()).isEqualTo(LogStatus.QUEUED);
        assertThat(a.type()).isEqualTo(LogType.MEDICATION_ALERT);                                    // Results & medicines + code contains RX
        var override = svc.dispatch(admin, new DispatchInput(t.id(), fr.id(), Channel.EMAIL, "en", "Clinic X"), "d3");
        assertThat(override.message()).contains("EN");
        assertThat(svc.dispatch(admin, new DispatchInput(t.id(), fr.id(), Channel.SMS, null, "Clinic X"), "d1").id()).isEqualTo(a.id());   // idempotent
        assertThat(count(admin, "select count(*) from patient_engagement.sms_log")).isEqualTo(3);
        assertThat(count(admin, "select count(*) from platform.outbox_events where event_type = 'patient_engagement.notification.queued'")).isEqualTo(3);
        assertThat(svc.logs(admin, fr.id(), LogStatus.QUEUED, null, 10).items()).hasSize(2);
        assertThat(svc.logs(admin, null, LogStatus.DELIVERED, null, 10).items()).isEmpty();
        assertThatThrownBy(() -> tx.execute(admin, () -> app.update("update patient_engagement.sms_log set status = 'delivered'"))).isInstanceOf(Exception.class);   // nobody can claim delivery yet
    }

    @Test
    void dispatchRejectsInactiveTemplatesUnsupportedChannelsAndBadInput() {
        var admin = ctx("ten_e4", "admin", "f1");
        var on = svc.registerTemplate(admin, tpl("TPL-A", Category.APPOINTMENTS, List.of(Channel.SMS), true), "a");
        var off = svc.registerTemplate(admin, tpl("TPL-B", Category.APPOINTMENTS, List.of(Channel.SMS), false), "b");
        var q = patient("ten_e4", "Has Phone", null, "+237600000113");
        assertThat(fail(() -> svc.dispatch(admin, new DispatchInput(off.id(), q.id(), Channel.SMS, null, "C"), "1")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.dispatch(admin, new DispatchInput(on.id(), q.id(), Channel.EMAIL, null, "C"), "2")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.dispatch(admin, new DispatchInput(on.id(), q.id(), Channel.SMS, "es", "C"), "4")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.dispatch(admin, new DispatchInput(on.id(), q.id(), Channel.SMS, null, " "), "5")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.dispatch(admin, new DispatchInput("ghost", q.id(), Channel.SMS, null, "C"), "6")).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.dispatch(admin, new DispatchInput(on.id(), "ghost", Channel.SMS, null, "C"), "7")).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.dispatch(ctx("ten_e4", "nurse", "f1"), new DispatchInput(on.id(), q.id(), Channel.SMS, null, "C"), "8")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(count(admin, "select count(*) from patient_engagement.sms_log")).isZero();
    }

    @Test
    void tenantIsolationAndFacilityScope() {
        var admin = ctx("ten_e5", "admin", "f1");
        var t = svc.registerTemplate(admin, tpl("TPL-I", Category.APPOINTMENTS, List.of(Channel.SMS), true), "t");
        var p = patient("ten_e5", "Iso Patient", null, "+237600000114");
        var log = svc.dispatch(admin, new DispatchInput(t.id(), p.id(), Channel.SMS, null, "C"), "d");
        svc.sendMessage(admin, "f1", "general", "hi", null);
        var other = ctx("ten_e6", "admin", "f1");
        assertThat(svc.templates(other, null, null, null, 10).items()).isEmpty();
        assertThat(svc.logs(other, null, null, null, 10).items()).isEmpty();
        assertThat(svc.messages(other, null, null, 10).items()).isEmpty();
        assertThat(fail(() -> svc.getLog(other, log.id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.dispatch(other, new DispatchInput(t.id(), p.id(), Channel.SMS, null, "C"), "x")).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThatThrownBy(() -> tx.execute(other, () -> app.update("insert into patient_engagement.chat_message (tenant_id, id, channel_id, sender_actor, sender_name, body, sent_at) values ('ten_e5','x','g','a','a','b',now())"))).isInstanceOf(Exception.class);
        var f2 = ctx("ten_e5", "admin", "f2");
        assertThat(svc.logs(f2, null, null, null, 10).items()).isEmpty();
        assertThat(svc.messages(f2, null, null, 10).items()).isEmpty();
        assertThat(fail(() -> svc.getLog(f2, log.id())).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
    }

    @Test
    void httpLayerBindsFlagsKeysAndRoles() throws Exception {
        var p = patient("ten_e9", "Http Patient", Patient.Language.EN, "+237600000115");
        as("ten_e9", "admin", "*");
        send("/api/v1/patient-engagement/notification-templates", "{\"templateCode\":\"TPL-H\",\"category\":\"Billing\",\"nameEn\":\"n\",\"nameFr\":\"n\",\"channels\":[\"sms\"],\"subjectEn\":\"s\",\"subjectFr\":\"s\",\"bodyEn\":\"Hi {{patientName}}\",\"bodyFr\":\"Salut {{patientName}}\"}", null).andExpect(status().isBadRequest());
        JsonNode t = body(send("/api/v1/patient-engagement/notification-templates", "{\"templateCode\":\"TPL-H\",\"category\":\"Billing\",\"nameEn\":\"n\",\"nameFr\":\"n\",\"channels\":[\"sms\"],\"subjectEn\":\"s\",\"subjectFr\":\"s\",\"bodyEn\":\"Hi {{patientName}}\",\"bodyFr\":\"Salut {{patientName}}\"}", "h1").andExpect(status().isCreated()));
        assertThat(t.get("isActive").asBoolean()).isTrue();
        JsonNode log = body(send("/api/v1/patient-engagement/notifications", "{\"templateId\":\"" + t.get("id").asString() + "\",\"patientId\":\"" + p.id() + "\",\"channel\":\"sms\",\"facilityName\":\"HTTP Clinic\"}", "h2").andExpect(status().isCreated()));
        assertThat(log.get("status").asString()).isEqualTo("queued");
        assertThat(log.get("message").asString()).startsWith("[SMS] · EN · TPL-H: Hi Http Patient");
        assertThat(body(mvc.perform(get("/api/v1/patient-engagement/notifications").param("status", "queued")).andExpect(status().isOk())).get("items")).hasSize(1);
        mvc.perform(get("/api/v1/patient-engagement/notifications").param("status", "bogus")).andExpect(status().isBadRequest());
        send("/api/v1/patient-engagement/notifications", "{\"templateId\":\"x\",\"patientId\":\"y\",\"channel\":\"carrier-pigeon\",\"facilityName\":\"C\"}", "h3").andExpect(status().isBadRequest());
        send("/api/v1/patient-engagement/messages", "{\"text\":\"hello team\"}", null).andExpect(status().isCreated());
        assertThat(body(mvc.perform(get("/api/v1/patient-engagement/messages")).andExpect(status().isOk())).get("items")).hasSize(1);
        as("ten_e9", "clinician", "*");
        send("/api/v1/patient-engagement/notification-templates", "{\"templateCode\":\"X\"}", "h4").andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/patient-engagement/notifications")).andExpect(status().isForbidden());
        as("ten_e1", "admin", "*");
        mvc.perform(get("/api/v1/patient-engagement/messages")).andExpect(status().isNotFound());                                   // flag off
    }
}
