package com.opeshealth.patient_engagement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.patient_engagement.api.EngagementProblemAdvice;
import com.opeshealth.patient_engagement.api.NotificationsController;
import com.opeshealth.patient_engagement.application.DeliveryService;
import com.opeshealth.patient_engagement.application.EngagementException;
import com.opeshealth.patient_engagement.application.EngagementException.Kind;
import com.opeshealth.patient_engagement.application.EngagementService;
import com.opeshealth.patient_engagement.application.EngagementService.DispatchInput;
import com.opeshealth.patient_engagement.application.EngagementService.TemplateInput;
import com.opeshealth.patient_engagement.application.NotificationProvider;
import com.opeshealth.patient_engagement.domain.Delivery.*;
import com.opeshealth.patient_engagement.domain.Engagement.*;
import com.opeshealth.patient_engagement.infrastructure.JdbcDeliveryRepository;
import com.opeshealth.patient_engagement.infrastructure.JdbcEngagementRepository;
import com.opeshealth.patient_engagement.infrastructure.OutboxEngagementEvents;
import com.opeshealth.patient_engagement.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Module 92 delivery engine on real PostgreSQL as the NOBYPASSRLS app role: fail closed, retries with backoff, scheduling, RLS, roles, DB constraints, HTTP. */
class NotificationDeliveryTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static EngagementService svc;
    private static EngagementService svcNoDelivery;
    private static MockMvc mvc;
    private static final MutableClock CLOCK = new MutableClock(Instant.parse("2026-03-01T08:00:00Z"));
    private static final Policy POLICY = new Policy(3, Duration.ofSeconds(60), Duration.ofSeconds(600));
    private static final List<NotificationProvider.Request> sent = new ArrayList<>();
    private static final AtomicReference<java.util.function.Supplier<Outcome>> behaviour = new AtomicReference<>();
    private static DeliveryService noProvider;
    private static DeliveryService withProvider;

    static final class MutableClock extends Clock {
        volatile Instant now;
        MutableClock(Instant i) { now = i; }
        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId z) { return this; }
        @Override public Instant instant() { return now; }
    }

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(NotificationDeliveryTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE dl_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_d' || g, 'D' || g FROM generate_series(1, 12) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_d9','api.patient_engagement',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("dl_login", "postgres"), "dl_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        var idem = new JdbcIdempotencyKeys(app);
        var repo = new JdbcEngagementRepository(app);
        var events = new OutboxEngagementEvents(app);
        var dir = new PatientAccessPatientDirectory(patients);
        var delivery = new JdbcDeliveryRepository(app);
        svc = new EngagementService(tx, repo, dir, events, idem, CLOCK, delivery);
        svcNoDelivery = new EngagementService(tx, repo, dir, events, idem, CLOCK);
        NotificationProvider sms = new NotificationProvider() {
            @Override public Channel channel() { return Channel.SMS; }
            @Override public Outcome send(Request r) { sent.add(r); return behaviour.get().get(); }
        };
        noProvider = new DeliveryService(tx, delivery, repo, events, List.of(), POLICY, CLOCK);
        withProvider = new DeliveryService(tx, delivery, repo, events, List.of(sms), POLICY, CLOCK);
        mvc = MockMvcBuilders.standaloneSetup(new NotificationsController(svc, withProvider, flags)).setControllerAdvice(new EngagementProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); sent.clear(); }

    private static TenantContext ctx(String tenant, String role) { return new TenantContext(tenant, Set.of("*"), "u-" + role, Set.of(role), false); }

    private static String queued(EngagementService s, String tenant, Instant scheduledFor) {
        var admin = ctx(tenant, "admin");
        Patient p = patients.register(admin, "f1", new Patient(null, null, null, null, "Delivery Patient", 33, Patient.Gender.FEMALE, "+237600000900", "V", null, null, null, null, List.of(), List.of(), Patient.Language.EN, null, 0));
        var t = s.registerTemplate(admin, new TemplateInput("TPL-" + System.nanoTime(), Category.APPOINTMENTS, "N", "N", List.of(Channel.SMS), "S", "S", "Hello {{patientName}}", "Bonjour {{patientName}}", List.of(), true, true), null);
        return s.dispatch(admin, new DispatchInput(t.id(), p.id(), Channel.SMS, null, "Clinic X", scheduledFor), null).id();
    }

    private static String logStatus(String tenant, String logId) { return tx.execute(ctx(tenant, "admin"), () -> app.queryForObject("select status from patient_engagement.sms_log where id = ?", String.class, logId)); }
    private static EngagementException fail(Runnable r) {
        try { r.run(); } catch (EngagementException e) { return e; }
        throw new AssertionError("expected EngagementException");
    }

    @Test
    void failsClosedWithoutAProviderAndNeverClaimsDelivery() {
        String id = queued(svc, "ten_d1", null);
        var r = noProvider.run(ctx("ten_d1", "admin"), 50);
        assertThat(r.skippedNoProvider()).isEqualTo(1);
        assertThat(r.attempted()).isZero();
        var st = withProvider.state(ctx("ten_d1", "admin"), id);
        assertThat(st.status()).isEqualTo(Status.QUEUED);
        assertThat(st.attempts()).isZero();
        assertThat(logStatus("ten_d1", id)).isEqualTo("queued");
    }

    @Test
    void acceptedBecomesSentWithReferenceNeverDelivered() {
        String id = queued(svc, "ten_d2", null);
        behaviour.set(() -> new Accepted("prov-42"));
        var r = withProvider.run(ctx("ten_d2", "admin"), 50);
        assertThat(r.sent()).isEqualTo(1);
        assertThat(sent).hasSize(1).first().satisfies(q -> assertThat(q.message()).contains("Hello Delivery Patient"));
        var st = withProvider.state(ctx("ten_d2", "admin"), id);
        assertThat(st.status()).isEqualTo(Status.SENT);
        assertThat(st.providerRef()).isEqualTo("prov-42");
        assertThat(logStatus("ten_d2", id)).isEqualTo("sent");
        assertThat(withProvider.run(ctx("ten_d2", "admin"), 50).attempted()).isZero();   // not sent twice
        assertThat(tx.execute(ctx("ten_d2", "admin"), () -> app.queryForObject("select count(*) from platform.outbox_events where event_type = 'patient_engagement.notification.sent'", Integer.class))).isEqualTo(1);
    }

    @Test
    void transientFailureRetriesWithBackoffThenFails() {
        String id = queued(svc, "ten_d3", null);
        behaviour.set(() -> new Transient("timeout"));
        var admin = ctx("ten_d3", "admin");
        assertThat(withProvider.run(admin, 50).retryScheduled()).isEqualTo(1);
        var st = withProvider.state(admin, id);
        assertThat(st.attempts()).isEqualTo(1);
        assertThat(st.nextAttemptAt()).isEqualTo(CLOCK.now.plusSeconds(60));
        assertThat(withProvider.run(admin, 50).attempted()).isZero();                 // not due yet
        CLOCK.now = CLOCK.now.plusSeconds(61);
        assertThat(withProvider.run(admin, 50).retryScheduled()).isEqualTo(1);
        assertThat(withProvider.state(admin, id).nextAttemptAt()).isEqualTo(CLOCK.now.plusSeconds(120));
        CLOCK.now = CLOCK.now.plusSeconds(121);
        assertThat(withProvider.run(admin, 50).failed()).isEqualTo(1);
        var done = withProvider.state(admin, id);
        assertThat(done.status()).isEqualTo(Status.FAILED);
        assertThat(done.attempts()).isEqualTo(3);
        assertThat(done.lastError()).isEqualTo("retries_exhausted:timeout");
        assertThat(logStatus("ten_d3", id)).isEqualTo("failed");
    }

    @Test
    void permanentFailureAndProviderExceptionsAreHandled() {
        String bad = queued(svc, "ten_d4", null);
        behaviour.set(() -> new Permanent("invalid_number"));
        var admin = ctx("ten_d4", "admin");
        assertThat(withProvider.run(admin, 50).failed()).isEqualTo(1);
        assertThat(withProvider.state(admin, bad).lastError()).isEqualTo("invalid_number");
        String boom = queued(svc, "ten_d4", null);
        behaviour.set(() -> { throw new IllegalStateException("secret phone +237600000900"); });
        assertThat(withProvider.run(admin, 50).retryScheduled()).isEqualTo(1);
        assertThat(withProvider.state(admin, boom).lastError()).isEqualTo("provider_error:IllegalStateException");   // exception text (may hold PHI) is never stored
    }

    @Test
    void schedulingHoldsBackUntilDueAndRejectsThePast() {
        var admin = ctx("ten_d5", "admin");
        behaviour.set(() -> new Accepted("p"));
        String id = queued(svc, "ten_d5", CLOCK.now.plusSeconds(3600));
        assertThat(withProvider.run(admin, 50).attempted()).isZero();
        assertThat(withProvider.state(admin, id).scheduledFor()).isEqualTo(CLOCK.now.plusSeconds(3600));
        CLOCK.now = CLOCK.now.plusSeconds(3601);
        assertThat(withProvider.run(admin, 50).sent()).isEqualTo(1);
        var t = svc.registerTemplate(admin, new TemplateInput("TPL-PAST", Category.APPOINTMENTS, "N", "N", List.of(Channel.SMS), "S", "S", "x", "x", List.of(), true, true), null);
        Patient p = patients.register(admin, "f1", new Patient(null, null, null, null, "P", 30, Patient.Gender.MALE, "+237600000901", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
        assertThat(fail(() -> svc.dispatch(admin, new DispatchInput(t.id(), p.id(), Channel.SMS, null, "C", CLOCK.now.minusSeconds(5)), null)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svcNoDelivery.dispatch(admin, new DispatchInput(t.id(), p.id(), Channel.SMS, null, "C", CLOCK.now.plusSeconds(5)), null)).kind()).isEqualTo(Kind.INVALID);
    }

    @Test
    void dispatchesMadeBeforeTheEngineAreEnqueuedOnTheNextRun() {
        String id = queued(svcNoDelivery, "ten_d6", null);
        var admin = ctx("ten_d6", "admin");
        assertThat(tx.execute(admin, () -> app.queryForObject("select count(*) from patient_engagement.notification_delivery", Integer.class))).isZero();
        behaviour.set(() -> new Accepted("p"));
        var r = withProvider.run(admin, 50);
        assertThat(r.enqueued()).isEqualTo(1);
        assertThat(r.sent()).isEqualTo(1);
        assertThat(withProvider.state(admin, id).status()).isEqualTo(Status.SENT);
    }

    @Test
    void tenantsAreIsolatedByRlsOnReadAndWrite() {
        String a = queued(svc, "ten_d7", null);
        behaviour.set(() -> new Accepted("p"));
        assertThat(withProvider.run(ctx("ten_d8", "admin"), 50).attempted()).isZero();            // another tenant's run touches nothing
        assertThat(withProvider.state(ctx("ten_d7", "admin"), a).status()).isEqualTo(Status.QUEUED);
        assertThat(fail(() -> withProvider.state(ctx("ten_d8", "admin"), a)).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(tx.execute(ctx("ten_d8", "admin"), () -> app.queryForObject("select count(*) from patient_engagement.notification_delivery", Integer.class))).isZero();
        // write isolation: a foreign tenant cannot update the row even by id
        assertThat(tx.execute(ctx("ten_d8", "admin"), () -> app.update("update patient_engagement.notification_delivery set attempts = 9 where log_id = ?", a))).isZero();
    }

    @Test
    void rolesAreEnforced() {
        String id = queued(svc, "ten_d9", null);
        assertThat(fail(() -> withProvider.run(ctx("ten_d9", "clinician"), 10)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> withProvider.state(ctx("ten_d9", "clinician"), id)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(withProvider.run(ctx("ten_d9", "system"), 10).attempted()).isGreaterThanOrEqualTo(0);   // the job's internal role
    }

    @Test
    void databaseRefusesFakeSentAndBackwardsStatus() {
        String id = queued(svc, "ten_d10", null);
        var admin = ctx("ten_d10", "admin");
        assertThatThrownBy(() -> tx.execute(admin, () -> app.update("update patient_engagement.notification_delivery set status = 'sent' where log_id = ?", id))).hasMessageContaining("delivery_sent_needs_ref");
        assertThatThrownBy(() -> tx.execute(admin, () -> app.update("update patient_engagement.notification_delivery set status = 'delivered' where log_id = ?", id))).isInstanceOf(Exception.class);
        tx.execute(admin, () -> app.update("update patient_engagement.sms_log set status = 'sent' where id = ?", id));
        assertThatThrownBy(() -> tx.execute(admin, () -> app.update("update patient_engagement.sms_log set status = 'queued' where id = ?", id))).hasMessageContaining("cannot move");
        assertThatThrownBy(() -> tx.execute(admin, () -> app.update("update patient_engagement.sms_log set message = 'tampered' where id = ?", id))).isInstanceOf(Exception.class);   // only status is updatable
    }

    @Test
    void httpDeliveryStateRoleFlagAndNotFound() throws Exception {
        String id = queued(svc, "ten_d9", null);
        TenantContextHolder.set(ctx("ten_d9", "clinician"));
        mvc.perform(get("/api/v1/patient-engagement/notifications/" + id + "/delivery")).andExpect(status().isForbidden());
        TenantContextHolder.set(ctx("ten_d9", "admin"));
        mvc.perform(get("/api/v1/patient-engagement/notifications/" + id + "/delivery")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/patient-engagement/notifications/nope/delivery")).andExpect(status().isNotFound());
        TenantContextHolder.set(ctx("ten_d1", "admin"));   // flag OFF
        mvc.perform(get("/api/v1/patient-engagement/notifications/" + id + "/delivery")).andExpect(status().isNotFound());
    }

    // ---- D1480-D1483: provider delivery receipts
    @Test
    void receiptMovesSentToDeliveredOnlyWithTheStoredReferenceAndIsIdempotent() {
        String id = queued(svc, "ten_d11", null);
        var admin = ctx("ten_d11", "admin");
        assertThat(fail(() -> withProvider.receipt(admin, id, "prov-1", ReceiptOutcome.DELIVERED, null)).kind()).isEqualTo(Kind.INVALID);   // still queued: no provider reference stored
        behaviour.set(() -> new Accepted("prov-7"));
        withProvider.run(admin, 50);
        assertThat(fail(() -> withProvider.receipt(admin, id, "other-ref", ReceiptOutcome.DELIVERED, null)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> withProvider.receipt(ctx("ten_d11", "clinician"), id, "prov-7", ReceiptOutcome.DELIVERED, null)).kind()).isEqualTo(Kind.FORBIDDEN);
        // owner decision pending (D1480): the internal system role is NOT allowed yet; admin only
        assertThat(fail(() -> withProvider.receipt(ctx("ten_d11", "system"), id, "prov-7", ReceiptOutcome.DELIVERED, null)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> withProvider.receipt(ctx("ten_d11", "system"), "missing", "x", ReceiptOutcome.DELIVERED, null)).kind()).isEqualTo(Kind.FORBIDDEN);
        CLOCK.now = CLOCK.now.plusSeconds(5);
        var st = withProvider.receipt(admin, id, "prov-7", ReceiptOutcome.DELIVERED, null);
        assertThat(st.status()).isEqualTo(Status.DELIVERED);
        assertThat(st.receiptAt()).isEqualTo(CLOCK.now);
        assertThat(logStatus("ten_d11", id)).isEqualTo("delivered");
        assertThat(withProvider.receipt(admin, id, "prov-7", ReceiptOutcome.DELIVERED, null).status()).isEqualTo(Status.DELIVERED);   // replay
        assertThat(fail(() -> withProvider.receipt(admin, id, "prov-7", ReceiptOutcome.FAILED, "x")).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(tx.execute(admin, () -> app.queryForObject("select count(*) from platform.outbox_events where event_type = 'patient_engagement.notification.delivered'", Integer.class))).isEqualTo(1);
        assertThat(withProvider.run(admin, 50).attempted()).isZero();
    }

    @Test
    void failedReceiptAndUnsentMessagesAndTenantIsolation() {
        String id = queued(svc, "ten_d12", null);
        var admin = ctx("ten_d12", "admin");
        assertThat(fail(() -> withProvider.receipt(admin, id, "p", ReceiptOutcome.DELIVERED, null)).kind()).isEqualTo(Kind.INVALID);   // queued, no provider reference
        behaviour.set(() -> new Accepted("prov-9"));
        withProvider.run(admin, 50);
        assertThat(fail(() -> withProvider.receipt(ctx("ten_d1", "admin"), id, "prov-9", ReceiptOutcome.DELIVERED, null)).kind()).isEqualTo(Kind.NOT_FOUND);   // RLS
        var st = withProvider.receipt(admin, id, "prov-9", ReceiptOutcome.FAILED, "handset_off");
        assertThat(st.status()).isEqualTo(Status.FAILED);
        assertThat(st.lastError()).isEqualTo("handset_off");
        assertThat(logStatus("ten_d12", id)).isEqualTo("failed");
        assertThatThrownBy(() -> tx.execute(admin, () -> app.update("update patient_engagement.notification_delivery set status = 'delivered', receipt_at = null where log_id = ?", id))).hasMessageContaining("delivery_delivered_needs_receipt");
    }

    @Test
    void httpReceiptNeedsKeyRoleAndFlag() throws Exception {
        String id = queued(svc, "ten_d9", null);
        behaviour.set(() -> new Accepted("prov-h"));
        withProvider.run(ctx("ten_d9", "admin"), 50);
        String body = "{\"outcome\":\"delivered\",\"providerRef\":\"prov-h\"}";
        java.util.function.Supplier<org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder> post = () -> org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/patient-engagement/notifications/" + id + "/receipt").contentType("application/json").content(body);
        TenantContextHolder.set(ctx("ten_d9", "clinician"));
        mvc.perform(post.get().header("Idempotency-Key", "k1")).andExpect(status().isForbidden());
        TenantContextHolder.set(ctx("ten_d9", "admin"));
        mvc.perform(post.get()).andExpect(status().isBadRequest());   // key required
        mvc.perform(post.get().header("Idempotency-Key", "k1")).andExpect(status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.status").value("delivered"));
        TenantContextHolder.set(ctx("ten_d1", "admin"));   // flag OFF
        mvc.perform(post.get().header("Idempotency-Key", "k1")).andExpect(status().isNotFound());
    }
}
