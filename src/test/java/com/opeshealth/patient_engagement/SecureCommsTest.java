package com.opeshealth.patient_engagement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.patient_engagement.api.EngagementProblemAdvice;
import com.opeshealth.patient_engagement.api.SecureCommsController;
import com.opeshealth.patient_engagement.application.EngagementException;
import com.opeshealth.patient_engagement.application.EngagementException.Kind;
import com.opeshealth.patient_engagement.application.SecureCommsService;
import com.opeshealth.patient_engagement.application.SecureCommsService.*;
import com.opeshealth.patient_engagement.domain.SecureComms.Member;
import com.opeshealth.patient_engagement.infrastructure.JdbcEngagementRepository;
import com.opeshealth.patient_engagement.infrastructure.JdbcSecureCommsRepository;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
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
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Module 74 secure clinical communication on real PostgreSQL as the NOBYPASSRLS app role. */
class SecureCommsTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static SecureCommsService svc;
    private static MockMvc mvc;
    private static final List<String> AUDITED = new ArrayList<>();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(SecureCommsTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE sc_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_s' || g, 'S' || g FROM generate_series(1, 4) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_s1','api.secure_comms',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("sc_login", "postgres"), "sc_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        AuditRecorder rec = (ctx, fac, action, entity, details) -> AUDITED.add(action + "|" + entity);
        svc = new SecureCommsService(tx, new JdbcSecureCommsRepository(app), new JdbcEngagementRepository(app), new JdbcIdempotencyKeys(app), Clock.systemUTC()).withAudit(rec);
        mvc = MockMvcBuilders.standaloneSetup(new SecureCommsController(svc, flags)).setControllerAdvice(new EngagementProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String actor, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), actor, Set.of(role), false); }

    private static EngagementException fail(Runnable r) {
        try { r.run(); } catch (EngagementException e) { return e; }
        throw new AssertionError("expected EngagementException");
    }

    @Test
    void rosterIsClinicEnteredAdminOnlyAndLookupNeverInventsCoverage() {
        var admin = ctx("ten_s2", "adm", "admin", "f1");
        var doc = ctx("ten_s2", "dr1", "clinician", "f1");
        Instant now = Instant.now();
        assertThat(svc.lookup(doc, null, null)).isEmpty();                                                  // nothing entered => nobody, no default schedule
        assertThat(fail(() -> svc.addOnCall(doc, null, "k")).kind()).isEqualTo(Kind.FORBIDDEN);            // role before body
        assertThat(fail(() -> svc.addOnCall(admin, new OnCallInput("f1", "Duty doctor", "dr1", "Dr One", null, now, now.minusSeconds(5)), "k")).kind()).isEqualTo(Kind.INVALID);
        var in = new OnCallInput("f1", "Duty doctor", "dr1", "Dr One", "ext 12", now.minusSeconds(3600), now.plusSeconds(3600));
        var o = svc.addOnCall(admin, in, "k1");
        assertThat(svc.addOnCall(admin, in, "k1").id()).isEqualTo(o.id());                                  // replay
        assertThat(fail(() -> svc.addOnCall(admin, new OnCallInput("f1", "Other", "x", "X", null, now, now.plusSeconds(60)), "k1")).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> svc.addOnCall(admin, in, null)).kind()).isEqualTo(Kind.INVALID);             // key required
        assertThat(svc.lookup(doc, null, null)).extracting("id").containsExactly(o.id());
        assertThat(svc.lookup(doc, now.plusSeconds(7200), null)).isEmpty();
        assertThat(svc.lookup(ctx("ten_s3", "dr1", "clinician", "f1"), null, null)).isEmpty();             // tenant isolation
        assertThat(svc.lookup(ctx("ten_s2", "dr9", "clinician", "f2"), null, null)).isEmpty();             // facility scope
        svc.retireOnCall(admin, o.id());
        assertThat(svc.lookup(doc, null, null)).isEmpty();
        assertThat(AUDITED).contains("CREATE_SHIFT|" + o.id());
    }

    @Test
    void threadsRideTheStaffChatWithMembershipAndVersionedClose() {
        var a = ctx("ten_s2", "dr1", "clinician", "f1");
        var b = ctx("ten_s2", "dr2", "clinician", "f1");
        var outsider = ctx("ten_s2", "dr3", "clinician", "f1");
        var d = svc.createThread(a, new ThreadInput("f1", "Ward 3 handover", List.of(new Member("dr2", "Dr Two"))), "t1");
        assertThat(svc.createThread(a, new ThreadInput("f1", "Ward 3 handover", List.of(new Member("dr2", "Dr Two"))), "t1").thread().id()).isEqualTo(d.thread().id());
        var m = svc.post(b, d.thread().id(), "Bed 4 needs review", "m1");
        assertThat(svc.post(b, d.thread().id(), "Bed 4 needs review", "m1").id()).isEqualTo(m.id());
        assertThat(svc.messages(a, d.thread().id(), null, 10).items()).hasSize(1);
        assertThat(fail(() -> svc.post(outsider, d.thread().id(), "hi", "m2")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.getThread(outsider, d.thread().id())).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(svc.threads(outsider, null, 10).items()).isEmpty();
        assertThat(svc.threads(b, null, 10).items()).hasSize(1);
        // the message really is in the existing staff chat table
        assertThat(tx.execute(a, () -> app.queryForObject("select count(*) from patient_engagement.chat_message where channel_id = ?", Integer.class, d.thread().channelId()))).isEqualTo(1);
        assertThat(fail(() -> svc.close(a, d.thread().id(), 7)).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);   // stale If-Match
        assertThat(fail(() -> svc.close(b, d.thread().id(), 1)).kind()).isEqualTo(Kind.FORBIDDEN);              // not creator
        assertThat(svc.close(a, d.thread().id(), 1).open()).isFalse();
        assertThat(fail(() -> svc.post(a, d.thread().id(), "late", "m3")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.getThread(ctx("ten_s2", "adm", "admin", "f1"), d.thread().id())).kind()).isEqualTo(Kind.FORBIDDEN);   // feat/rbac-tightening: thread content is clinician only
        assertThat(fail(() -> svc.getThread(ctx("ten_s3", "dr1", "clinician", "f1"), d.thread().id())).kind()).isEqualTo(Kind.NOT_FOUND);
    }

    @Test
    void escalationRecordsWhoWasPagedWhenAndAcknowledgementAndReEscalation() {
        var admin = ctx("ten_s2", "adm", "admin", "f1");
        var a = ctx("ten_s2", "dr1", "clinician", "f1");
        var paged = ctx("ten_s2", "dr2", "clinician", "f1");
        var e = svc.page(a, new EscalationInput(null, null, null, "Critical potassium", "dr2", "Dr Two"), "e1");
        assertThat(e.acknowledged()).isFalse();
        assertThat(e.pagedAt()).isNotNull();
        assertThat(svc.page(a, new EscalationInput(null, null, null, "Critical potassium", "dr2", "Dr Two"), "e1").id()).isEqualTo(e.id());
        assertThat(fail(() -> svc.page(ctx("ten_s2", "p", "patient", "f1"), null, "x")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.acknowledge(a, e.id(), 1, null)).kind()).isEqualTo(Kind.FORBIDDEN);          // only the paged person
        assertThat(fail(() -> svc.acknowledge(paged, e.id(), 9, null)).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(svc.escalations(a, false, null, null, 10).items()).hasSize(1);
        var e2 = svc.page(a, new EscalationInput(null, null, e.id(), "Critical potassium - no answer", "adm", "Admin"), "e2");   // not acknowledged => chained re-page
        assertThat(e2.escalatedFrom()).isEqualTo(e.id());
        var ack = svc.acknowledge(paged, e.id(), 1, "on my way");
        assertThat(ack.acknowledged()).isTrue();
        assertThat(ack.ackBy()).isEqualTo("dr2");
        assertThat(fail(() -> svc.acknowledge(paged, e.id(), 2, null)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.page(a, new EscalationInput(null, null, e.id(), "again", "adm", "Admin"), "e3")).kind()).isEqualTo(Kind.INVALID);   // already acknowledged
        assertThat(svc.escalations(a, false, null, null, 10).items()).extracting("id").containsExactly(e2.id());
        assertThat(svc.acknowledge(admin, e2.id(), 1, null).acknowledged()).isTrue();
        assertThat(tx.execute(a, () -> app.queryForObject("select count(*) from platform.outbox_events where event_type like '%secure%'", Integer.class))).isEqualTo(0);   // nothing published externally
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("delete from patient_engagement.escalation"))).isInstanceOf(Exception.class);
    }

    @Test
    void httpLayerIsFlagGatedKeyedAndVersioned() throws Exception {
        TenantContextHolder.set(ctx("ten_s2", "adm", "admin", "f1"));
        mvc.perform(get("/api/v1/patient-engagement/secure-comms/on-call")).andExpect(status().isNotFound());      // flag OFF
        TenantContextHolder.set(ctx("ten_s1", "dr1", "clinician", "f1"));
        mvc.perform(get("/api/v1/patient-engagement/secure-comms/on-call")).andExpect(status().isOk());
        mvc.perform(post("/api/v1/patient-engagement/secure-comms/escalations").contentType(MediaType.APPLICATION_JSON).content("{\"subject\":\"s\",\"pagedActor\":\"dr2\",\"pagedName\":\"D\"}")).andExpect(status().isBadRequest());
        var res = mvc.perform(post("/api/v1/patient-engagement/secure-comms/escalations").header("Idempotency-Key", "h1").contentType(MediaType.APPLICATION_JSON).content("{\"subject\":\"s\",\"pagedActor\":\"dr1\",\"pagedName\":\"D\"}"))
                .andExpect(status().isCreated()).andReturn();
        String id = com.fasterxml.jackson.databind.json.JsonMapper.builder().build().readTree(res.getResponse().getContentAsString()).get("id").asText();
        mvc.perform(post("/api/v1/patient-engagement/secure-comms/escalations/" + id + "/acknowledgements")).andExpect(status().isBadRequest());   // If-Match required
        mvc.perform(post("/api/v1/patient-engagement/secure-comms/escalations/" + id + "/acknowledgements").header("If-Match", "\"1\"")).andExpect(status().isOk());
        TenantContextHolder.set(ctx("ten_s1", "p", "patient", "f1"));
        mvc.perform(get("/api/v1/patient-engagement/secure-comms/threads")).andExpect(status().isForbidden());
    }
}
