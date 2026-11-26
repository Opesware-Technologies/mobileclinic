package com.opeshealth.hospital_operations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.hospital_operations.api.EmergencyCodesController;
import com.opeshealth.hospital_operations.api.OperationsProblemAdvice;
import com.opeshealth.hospital_operations.application.EmergencyCodeService;
import com.opeshealth.hospital_operations.application.EmergencyCodeService.CodeInput;
import com.opeshealth.hospital_operations.application.OperationsException;
import com.opeshealth.hospital_operations.application.OperationsException.Kind;
import com.opeshealth.hospital_operations.infrastructure.JdbcEmergencyCodeRepository;
import com.opeshealth.hospital_operations.infrastructure.OperationsConfig;
import com.opeshealth.hospital_operations.infrastructure.OutboxOperationsEvents;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.push.PushNotificationSender;
import com.opeshealth.platform.application.push.StaffNotificationService;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.platform.infrastructure.push.JdbcPushDeviceRepository;
import com.opeshealth.platform.infrastructure.push.JdbcStaffNotificationRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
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

/**
 * Emergency-code catalogue and broadcasts on real PostgreSQL as the NOBYPASSRLS app role: nothing seeded, admin-only catalogue with Idempotency-Key and If-Match,
 * per-code trigger roles, audience targeting by role and facility, EMERGENCY push with a PHI-free key, idempotent acknowledgement, audit, RLS, flag-off 404 and
 * role-before-body over HTTP. Synthetic data only.
 */
class EmergencyCodeTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app, owner;
    private static RlsTenantScopedTransactions tx;
    private static EmergencyCodeService service;
    private static MockMvc mvc;
    private static final List<String> AUDIT = new CopyOnWriteArrayList<>();
    private static final List<String> PUSHED = new CopyOnWriteArrayList<>();
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(EmergencyCodeTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE ec_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_ec1','E1'),('ten_ec2','E2')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_ec1','api.hospital_operations',true)");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("ec_login", "postgres"), "ec_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        PushNotificationSender sender = new PushNotificationSender() {
            @Override public Outcome send(String t, List<String> tokens, String key) { return Outcome.of(Result.SENT); }
            @Override public Outcome send(String t, List<String> tokens, String key, Severity sev, boolean crit) { PUSHED.add(key + "|" + sev.db() + "|" + tokens.size()); return Outcome.of(Result.SENT); }
        };
        var feed = new StaffNotificationService(tx, new JdbcStaffNotificationRepository(app), new JdbcPushDeviceRepository(app), sender, CLOCK);
        AuditRecorder audit = (ctx, f, action, id, details) -> AUDIT.add(action + "|" + id + "|" + details);
        service = new EmergencyCodeService(tx, new JdbcEmergencyCodeRepository(app), new OutboxOperationsEvents(app), new JdbcIdempotencyKeys(app), audit, OperationsConfig.emergencyAlerts(feed), CLOCK);
        mvc = MockMvcBuilders.standaloneSetup(new EmergencyCodesController(service, new JdbcTenantFeatureFlags(tx, app))).setControllerAdvice(new OperationsProblemAdvice()).build();
        for (String[] m : new String[][] {{"ec-doc-f1", "clinician", "f1"}, {"ec-doc-f2", "clinician", "f2"}, {"ec-nurse-f1", "triage_nurse", "f1"}, {"ec-cash-f1", "cashier", "f1"},
                {"ec-doc-all", "clinician", "*"}}) staffMember("ten_ec1", m[0], m[1], m[2]);
        owner.update("insert into platform.push_device (tenant_id, actor_id, device_id, platform, push_token, registered_at, updated_at, version) values "
                + "('ten_ec1','ec-nurse-f1','d1','ios','ExponentPushToken[SyntheticEc1aaaa]',now(),now(),1)");
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static void staffMember(String tenant, String subject, String role, String facility) {
        owner.update("insert into platform.roles (tenant_id, role_key, name, badge, description, sort_order, created_at) values (?,?,?,?,?,1,now()) on conflict do nothing", tenant, role, role, role, role);
        owner.update("insert into platform.user_memberships (tenant_id, subject_id, facility_ids, created_at, created_by, updated_at, updated_by) values (?,?,?::text[],now(),'t',now(),'t') on conflict do nothing",
                tenant, subject, "{" + facility + "}");
        owner.update("insert into platform.role_assignment_events (event_id, tenant_id, subject_id, role_key, action, actor_id, occurred_at) values (gen_random_uuid(),?,?,?,'grant','t',now())", tenant, subject, role);
    }

    private static TenantContext ctx(String tenant, String actor, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), actor, Set.of(role), false); }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (OperationsException e) { return e.kind(); }
        throw new AssertionError("expected a failure");
    }

    private static CodeInput input(String code, List<String> audience, List<String> trigger, boolean enabled) {
        return new CodeInput(code, "Synthetic " + code, "Synthétique " + code, "alert.red", "emergency", audience, trigger, "Go to the location", "Allez sur place", enabled);
    }

    private static String ref;

    private static List<String> feed(String actor) {
        return tx.execute(ctx("ten_ec1", "sys", "admin", "*"), () -> app.queryForList("select message_key from platform.staff_notification where tenant_id = 'ten_ec1' and recipient_actor = ? and ref_id = ?",
                String.class, actor, ref));
    }

    @Test
    void nothingSeededCatalogueRbacAudienceTargetingAndAcknowledgement() {
        var admin = ctx("ten_ec1", "ec-admin", "admin", "*");
        var doc = ctx("ten_ec1", "ec-doc-f1", "clinician", "f1");
        var nurse = ctx("ten_ec1", "ec-nurse-f1", "triage_nurse", "f1");
        var cashier = ctx("ten_ec1", "ec-cash-f1", "cashier", "f1");
        assertThat(owner.queryForObject("select count(*) from hospital_operations.emergency_code where created_by not like 'ec-%'", Long.class)).isZero();   // nothing seeded

        // catalogue: admin only, validated, idempotent create, If-Match replace, unique code
        assertThat(fail(() -> service.create(doc, input("EX-A", List.of("clinician"), null, true), "k1"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> service.create(admin, input("EX-A", List.of("patient"), null, true), "k1"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> service.create(admin, input("bad code!", List.of("clinician"), null, true), "k1"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> service.create(admin, input("EX-A", List.of("clinician"), null, true), null))).isEqualTo(Kind.INVALID);
        var a = service.create(admin, input("EX-A", List.of("clinician"), null, true), "k1");
        assertThat(a.triggerRoles()).containsExactly("admin", "clinician", "triage_nurse");   // default trigger roles
        assertThat(service.create(admin, input("EX-A", List.of("clinician"), null, true), "k1").id()).isEqualTo(a.id());
        assertThat(fail(() -> service.create(admin, input("ex-a", List.of("clinician"), null, true), "k2"))).isEqualTo(Kind.CONFLICT);
        var off = service.create(admin, input("EX-OFF", List.of("clinician"), null, false), "k3");
        assertThat(off.enabled()).isFalse();
        assertThat(fail(() -> service.replace(admin, a.id(), input("EX-A", List.of("clinician"), null, true), null))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> service.replace(admin, a.id(), input("EX-A", List.of("clinician"), null, true), "9"))).isEqualTo(Kind.VERSION_CONFLICT);
        var a2 = service.replace(admin, a.id(), input("EX-A", List.of("clinician", "triage_nurse"), List.of("clinician"), true), "1");
        assertThat(a2.version()).isEqualTo(2);
        assertThat(service.list(cashier, null, 1).nextCursor()).isNotNull();
        assertThat(service.list(cashier, service.list(cashier, null, 1).nextCursor(), 10).items()).isNotEmpty();

        // broadcast: only the code's trigger roles, only enabled codes, facility scope, place-only location
        assertThat(fail(() -> service.broadcast(nurse, a.id(), "f1", "Ward 3", "b0"))).isEqualTo(Kind.FORBIDDEN);   // triage_nurse no longer a trigger role
        assertThat(fail(() -> service.broadcast(doc, off.id(), "f1", "Ward 3", "b0"))).isEqualTo(Kind.CONFLICT);
        assertThat(fail(() -> service.broadcast(doc, a.id(), "f2", "Ward 3", "b0"))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(fail(() -> service.broadcast(doc, a.id(), "f1", " ", "b0"))).isEqualTo(Kind.INVALID);
        AUDIT.clear();
        var b = service.broadcast(doc, a.id(), "f1", "Ward 3", "b1");
        ref = b.broadcast().id();
        // audience: clinicians and triage nurses at f1 (and '*' members), never the raiser, the f2 clinician or the cashier
        assertThat(b.broadcast().recipients()).isEqualTo(2);
        assertThat(feed("ec-nurse-f1")).containsExactly("emergency.code_called");
        assertThat(feed("ec-doc-all")).containsExactly("emergency.code_called");
        assertThat(feed("ec-doc-f2")).isEmpty();
        assertThat(feed("ec-cash-f1")).isEmpty();
        assertThat(feed("ec-doc-f1")).isEmpty();
        assertThat(PUSHED).isNotEmpty().allMatch(p -> p.startsWith("emergency.code_called|emergency|"));
        assertThat(service.broadcast(doc, a.id(), "f1", "Ward 3", "b1").broadcast().id()).isEqualTo(b.broadcast().id());   // replay: same broadcast, no new push
        assertThat(feed("ec-nurse-f1")).hasSize(1);
        assertThat(fail(() -> service.broadcast(doc, a.id(), "f1", "Ward 4", "b1"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(AUDIT).containsExactly("UPDATE_SYSTEM_CONFIG|" + b.broadcast().id() + "|Emergency code EX-A broadcast to 2 recipient(s)");

        // active list and acknowledgement: audience only; idempotent; audited once
        assertThat(service.active(nurse, null)).extracting(v -> v.broadcast().id()).containsExactly(b.broadcast().id());
        assertThat(service.active(cashier, null)).isEmpty();
        assertThat(service.active(ctx("ten_ec1", "ec-doc-f2", "clinician", "f2"), null)).isEmpty();
        assertThat(fail(() -> service.acknowledge(cashier, b.broadcast().id()))).isEqualTo(Kind.FORBIDDEN);
        assertThat(service.acknowledge(nurse, b.broadcast().id()).acknowledgedByMe()).isTrue();
        assertThat(service.acknowledge(nurse, b.broadcast().id()).acknowledgements()).isEqualTo(1);
        assertThat(AUDIT).filteredOn(x -> x.endsWith("acknowledged")).hasSize(1);
        assertThat(fail(() -> service.acknowledge(ctx("ten_ec2", "x", "clinician", "*"), b.broadcast().id()))).isEqualTo(Kind.NOT_FOUND);   // RLS

        // end: If-Match; then it is no longer active
        assertThat(fail(() -> service.end(doc, b.broadcast().id(), null))).isEqualTo(Kind.INVALID);
        assertThat(service.end(doc, b.broadcast().id(), "1").broadcast().status()).isEqualTo("ended");
        assertThat(service.active(nurse, null)).isEmpty();
        assertThat(owner.queryForObject("select count(*) from platform.outbox_events where event_type like 'hospital_operations.emergency_code.%' and payload::text ~* 'ward|patient'",
                Long.class)).isZero();
    }

    @Test
    void triggerRoleOutsideTheAudienceCanEndButNotAcknowledge() {
        var admin = ctx("ten_ec1", "ec-admin", "admin", "*");
        var raiser = ctx("ten_ec1", "ec-doc-f1", "clinician", "f1");
        var otherDoc = ctx("ten_ec1", "ec-doc-all", "clinician", "*");
        var nurse = ctx("ten_ec1", "ec-nurse-f1", "triage_nurse", "f1");
        var cashier = ctx("ten_ec1", "ec-cash-f1", "cashier", "f1");
        var c = service.create(admin, input("EX-TRG", List.of("triage_nurse"), List.of("clinician"), true), "trg-1");
        var b = service.broadcast(raiser, c.id(), "f1", "Synthetic ward", "trg-b1");
        // a second clinician: trigger role, not in the audience -> cannot acknowledge, can end
        assertThat(fail(() -> service.acknowledge(otherDoc, b.broadcast().id()))).isEqualTo(Kind.FORBIDDEN);
        assertThat(service.acknowledge(nurse, b.broadcast().id()).acknowledgedByMe()).isTrue();
        assertThat(fail(() -> service.end(cashier, b.broadcast().id(), "1"))).isEqualTo(Kind.FORBIDDEN);   // neither trigger, raiser nor admin
        assertThat(fail(() -> service.end(nurse, b.broadcast().id(), "1"))).isEqualTo(Kind.FORBIDDEN);     // audience alone may not stand a code down
        assertThat(fail(() -> service.end(ctx("ten_ec1", "ec-doc-f2", "clinician", "f2"), b.broadcast().id(), "1"))).isEqualTo(Kind.NOT_FOUND);   // other facility
        assertThat(service.end(otherDoc, b.broadcast().id(), "1").broadcast().status()).isEqualTo("ended");
    }

    @Test
    void httpFlagRoleBeforeBodyAndNoPatientFields() throws Exception {
        TenantContextHolder.set(ctx("ten_ec2", "x", "admin", "*"));
        mvc.perform(get("/api/v1/hospital-operations/emergency-codes")).andExpect(status().isNotFound());
        TenantContextHolder.set(ctx("ten_ec1", "ec-acct", "accountant", "*"));
        mvc.perform(post("/api/v1/hospital-operations/emergency-codes").contentType(MediaType.APPLICATION_JSON).content("{bad")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/hospital-operations/emergency-codes/x/broadcasts").contentType(MediaType.APPLICATION_JSON).content("{bad")).andExpect(status().isForbidden());
        TenantContextHolder.set(ctx("ten_ec1", "ec-doc-f1", "clinician", "f1"));
        mvc.perform(put("/api/v1/hospital-operations/emergency-codes/x").contentType(MediaType.APPLICATION_JSON).content("{bad")).andExpect(status().isForbidden());
        TenantContextHolder.set(ctx("ten_ec1", "ec-admin", "admin", "*"));
        mvc.perform(post("/api/v1/hospital-operations/emergency-codes").header("Idempotency-Key", "h1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"EX-H\",\"labelEn\":\"Synthetic\",\"labelFr\":\"Synthétique\",\"colourToken\":\"alert.red\",\"severity\":\"emergency\",\"audienceRoles\":[\"clinician\"],\"enabled\":true}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.triggerRoles[0]").value("admin"));
        String id = owner.queryForObject("select id from hospital_operations.emergency_code where tenant_id = 'ten_ec1' and code = 'EX-H'", String.class);
        TenantContextHolder.set(ctx("ten_ec1", "ec-doc-f1", "clinician", "f1"));
        // a broadcast refuses any field other than facilityId and locationText: no patient data can travel with a code
        mvc.perform(post("/api/v1/hospital-operations/emergency-codes/" + id + "/broadcasts").header("Idempotency-Key", "h2").contentType(MediaType.APPLICATION_JSON)
                .content("{\"facilityId\":\"f1\",\"locationText\":\"Ward 3\",\"patientId\":\"p1\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/hospital-operations/emergency-codes/" + id + "/broadcasts").contentType(MediaType.APPLICATION_JSON)
                .content("{\"facilityId\":\"f1\",\"locationText\":\"Ward 3\"}")).andExpect(status().isBadRequest());   // Idempotency-Key required
        mvc.perform(post("/api/v1/hospital-operations/emergency-codes/" + id + "/broadcasts").header("Idempotency-Key", "h3").contentType(MediaType.APPLICATION_JSON)
                .content("{\"facilityId\":\"f1\",\"locationText\":\"Ward 3\"}")).andExpect(status().isCreated()).andExpect(jsonPath("$.severity").value("emergency"));
        mvc.perform(get("/api/v1/hospital-operations/emergency-codes/broadcasts/active")).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].code").value("EX-H"));
    }
}
