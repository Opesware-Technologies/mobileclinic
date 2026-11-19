package com.opeshealth.workforce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.workforce.api.StaffShiftsController;
import com.opeshealth.workforce.api.WorkforceProblemAdvice;
import com.opeshealth.workforce.application.ShiftService;
import com.opeshealth.workforce.application.ShiftService.ShiftInput;
import com.opeshealth.workforce.application.WorkforceException;
import com.opeshealth.workforce.application.WorkforceException.Kind;
import com.opeshealth.workforce.domain.Shifts.Shift;
import com.opeshealth.workforce.domain.Shifts.ShiftStatus;
import com.opeshealth.workforce.infrastructure.JdbcWorkforceRepository;
import com.opeshealth.workforce.infrastructure.OutboxWorkforceEvents;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Staff shifts on real PostgreSQL as the NOBYPASSRLS app role: overlap prevention, status transitions, RLS read+write isolation, roles, facility scope, idempotency, append-only rows, HTTP and the feature flag. */
class ShiftServiceTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static ShiftService svc;
    private static MockMvc mvc;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Instant T0 = Instant.parse("2031-03-01T08:00:00Z");

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ShiftServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE sh_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_s' || g, 'S' || g FROM generate_series(1, 10) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_s9','api.workforce',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("sh_login", "postgres"), "sh_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        svc = new ShiftService(tx, new JdbcWorkforceRepository(app), new OutboxWorkforceEvents(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
        mvc = MockMvcBuilders.standaloneSetup(new StaffShiftsController(svc, flags)).setControllerAdvice(new WorkforceProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, Set<String> facilities) { return new TenantContext(tenant, facilities, "u-" + role, Set.of(role), false); }
    private static TenantContext admin(String tenant) { return ctx(tenant, "admin", Set.of("f1")); }
    private static void as(String tenant, String role) { TenantContextHolder.set(new TenantContext(tenant, Set.of("*"), "u-" + role, Set.of(role), false)); }

    private static ShiftInput in(String userId, long startHour, long endHour) {
        return new ShiftInput(null, userId, "Nurse " + userId, T0.plusSeconds(startHour * 3600), T0.plusSeconds(endHour * 3600), "Triage Nurse", "Emergency");
    }

    private static WorkforceException fail(Runnable r) {
        try { r.run(); } catch (WorkforceException e) { return e; }
        throw new AssertionError("expected WorkforceException");
    }

    private static ResultActions send(String url, String body, String key) throws Exception {
        var r = post(url).contentType(MediaType.APPLICATION_JSON).content(body);
        if (key != null) r.header("Idempotency-Key", key);
        return mvc.perform(r);
    }

    @Test
    void overlapPerUserIsRejectedButTouchingShiftsOtherUsersAndAbsentSlotsAreFine() {
        var a = admin("ten_s1");
        var first = svc.schedule(a, in("u1", 0, 8), "o1");
        assertThat(first.status()).isEqualTo(ShiftStatus.SCHEDULED);
        assertThat(fail(() -> svc.schedule(a, in("u1", 4, 12), "o2")).kind()).isEqualTo(Kind.SHIFT_OVERLAP);
        assertThat(fail(() -> svc.schedule(a, in("u1", 0, 8), "o3")).kind()).isEqualTo(Kind.SHIFT_OVERLAP);
        svc.schedule(a, in("u1", 8, 16), "o4");                                  // back-to-back is not an overlap
        svc.schedule(a, in("u2", 4, 12), "o5");                                  // another person
        svc.markAbsent(a, first.id());                                          // absent frees the slot
        svc.schedule(a, in("u1", 2, 6), "o6");
        // tenants are independent: the same person and period in another tenant is fine
        svc.schedule(admin("ten_s2"), in("u1", 0, 8), "o7");
    }

    @Test
    void databaseConstraintsHoldEvenWhenTheServiceIsBypassed() {
        var a = admin("ten_s3");
        svc.schedule(a, in("u1", 0, 8), "d1");
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("insert into workforce.shift (tenant_id,id,user_id,user_name,start_time,end_time,role,assigned_area,status,created_by_actor,created_at) values ('ten_s3','x1','u1','n',?::timestamptz,?::timestamptz,'r','a','scheduled','u',now())",
                T0.plusSeconds(3600).toString(), T0.plusSeconds(7200).toString()))).isInstanceOf(Exception.class);          // overlap
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("insert into workforce.shift (tenant_id,id,user_id,user_name,start_time,end_time,role,assigned_area,status,created_by_actor,created_at) values ('ten_s3','x2','u9','n',?::timestamptz,?::timestamptz,'r','a','scheduled','u',now())",
                T0.plusSeconds(7200).toString(), T0.plusSeconds(3600).toString()))).isInstanceOf(Exception.class);          // end before start
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("insert into workforce.shift (tenant_id,id,user_id,user_name,start_time,end_time,role,assigned_area,status,created_by_actor,created_at) values ('ten_s3','x3','u9','n',?::timestamptz,?::timestamptz,'r','a','on_leave','u',now())",
                T0.plusSeconds(3600).toString(), T0.plusSeconds(7200).toString()))).isInstanceOf(Exception.class);          // status vocabulary
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("delete from workforce.shift"))).isInstanceOf(Exception.class);       // no delete grant
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update workforce.shift set end_time = end_time + interval '1 hour'"))).isInstanceOf(Exception.class);   // schedule frozen
    }

    @Test
    void validationAndTheStatusTransitionsTheTypeScriptImplies() {
        var a = admin("ten_s4");
        assertThat(fail(() -> svc.schedule(a, in("u1", 8, 8), "v1")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.schedule(a, in("u1", 9, 8), "v2")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.schedule(a, new ShiftInput(null, " ", "n", T0, T0.plusSeconds(60), "r", "a"), "v3")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.schedule(a, new ShiftInput(null, "u", "n", null, T0, "r", "a"), "v4")).kind()).isEqualTo(Kind.INVALID);
        var s = svc.schedule(a, in("u1", 0, 8), "v5");
        assertThat(fail(() -> svc.complete(a, s.id())).kind()).isEqualTo(Kind.INVALID);                 // scheduled -> completed is not implied
        assertThat(svc.start(a, s.id()).status()).isEqualTo(ShiftStatus.ACTIVE);
        assertThat(fail(() -> svc.start(a, s.id())).kind()).isEqualTo(Kind.INVALID);
        var done = svc.complete(a, s.id());
        assertThat(done.status()).isEqualTo(ShiftStatus.COMPLETED);
        assertThat(done.version()).isEqualTo(3);
        assertThat(fail(() -> svc.markAbsent(a, s.id())).kind()).isEqualTo(Kind.INVALID);               // terminal
        var t = svc.schedule(a, in("u2", 0, 8), "v6");
        assertThat(svc.markAbsent(a, t.id()).status()).isEqualTo(ShiftStatus.ABSENT);
        assertThat(fail(() -> svc.start(a, t.id())).kind()).isEqualTo(Kind.INVALID);
        assertThat(svc.list(a, "u1", ShiftStatus.COMPLETED, null, null, null, 10).items()).extracting(Shift::id).containsExactly(s.id());
        assertThat(svc.list(a, null, null, T0.plusSeconds(7 * 3600), T0.plusSeconds(9 * 3600), null, 10).items()).hasSize(2);
    }

    @Test
    void idempotencyTenantIsolationRolesAndFacilityScope() {
        var a = admin("ten_s5");
        var s1 = svc.schedule(a, in("u1", 0, 8), "i1");
        assertThat(svc.schedule(a, in("u1", 0, 8), "i1").id()).isEqualTo(s1.id());
        assertThat(fail(() -> svc.schedule(a, in("u1", 20, 28), "i1")).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(svc.list(a, null, null, null, null, null, 50).items()).hasSize(1);

        var other = admin("ten_s6");                                                                       // RLS read isolation
        assertThat(svc.list(other, null, null, null, null, null, 50).items()).isEmpty();
        assertThat(fail(() -> svc.get(other, s1.id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.markAbsent(other, s1.id())).kind()).isEqualTo(Kind.NOT_FOUND);           // RLS write isolation
        assertThat(tx.execute(other, () -> app.update("update workforce.shift set status = 'absent' where tenant_id = 'ten_s5'"))).isZero();   // RLS hides the rows from a foreign write
        assertThat(svc.get(a, s1.id()).status()).isEqualTo(ShiftStatus.SCHEDULED);
        assertThatThrownBy(() -> tx.execute(other, () -> app.update("insert into workforce.shift (tenant_id,id,user_id,user_name,start_time,end_time,role,assigned_area,status,created_by_actor,created_at) values ('ten_s5','leak','u','n',now(),now()+interval '1 hour','r','a','scheduled','u',now())"))).isInstanceOf(Exception.class);

        var clinician = ctx("ten_s5", "clinician", Set.of("f1"));                                           // roles
        assertThat(svc.list(clinician, null, null, null, null, null, 50).items()).hasSize(1);
        assertThat(fail(() -> svc.schedule(clinician, in("u7", 0, 8), "r1")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.start(clinician, s1.id())).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.list(ctx("ten_s5", "patient", Set.of("f1")), null, null, null, null, null, 50)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.list(ctx("ten_s5", "saas_admin", Set.of("f1")), null, null, null, null, null, 50)).kind()).isEqualTo(Kind.FORBIDDEN);

        var scoped = svc.schedule(a, new ShiftInput("f1", "u3", "n", T0, T0.plusSeconds(3600), "r", "a"), "f1");   // facility scope
        var f2admin = ctx("ten_s5", "admin", Set.of("f2"));
        assertThat(fail(() -> svc.get(f2admin, scoped.id())).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(fail(() -> svc.schedule(f2admin, new ShiftInput("f1", "u4", "n", T0, T0.plusSeconds(3600), "r", "a"), "f2")).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(svc.list(f2admin, null, null, null, null, null, 50).items()).extracting(Shift::id).doesNotContain(scoped.id());
    }

    @Test
    void httpFlagOffIs404AndTheTypedFlowWorksWhenOn() throws Exception {
        as("ten_s8", "admin");
        mvc.perform(get("/api/v1/workforce/staff-shifts")).andExpect(status().isNotFound());               // flag default OFF
        as("ten_s9", "admin");
        String body = "{\"userId\":\"u1\",\"userName\":\"Ada\",\"startTime\":\"2031-03-01T08:00:00Z\",\"endTime\":\"2031-03-01T16:00:00Z\",\"role\":\"Triage Nurse\",\"assignedArea\":\"Emergency\"}";
        send("/api/v1/workforce/staff-shifts", body, null).andExpect(status().isBadRequest());               // Idempotency-Key required
        var created = send("/api/v1/workforce/staff-shifts", body, "h1").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        JsonNode j = JSON.readTree(created);
        assertThat(j.get("status").asString()).isEqualTo("scheduled");
        send("/api/v1/workforce/staff-shifts", body.replace("08:00", "12:00").replace("16:00", "20:00"), "h2").andExpect(status().isConflict());   // overlap
        send("/api/v1/workforce/staff-shifts", body.replace("2031-03-01T16:00:00Z", "2031-03-01T07:00:00Z"), "h3").andExpect(status().isBadRequest());
        send("/api/v1/workforce/staff-shifts", body.replace("2031-03-01T16", "bad"), "h4").andExpect(status().isBadRequest());
        send("/api/v1/workforce/staff-shifts/" + j.get("id").asString() + "/completion", "{}", null).andExpect(status().isBadRequest());
        send("/api/v1/workforce/staff-shifts/" + j.get("id").asString() + "/start", "{}", null).andExpect(status().isOk());
        send("/api/v1/workforce/staff-shifts/" + j.get("id").asString() + "/completion", "{}", null).andExpect(status().isOk());
        mvc.perform(get("/api/v1/workforce/staff-shifts?status=completed")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/workforce/staff-shifts?status=bogus")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/workforce/staff-shifts/nope")).andExpect(status().isNotFound());
        as("ten_s9", "patient");
        mvc.perform(get("/api/v1/workforce/staff-shifts")).andExpect(status().isForbidden());
        send("/api/v1/workforce/staff-shifts", "{not json", "h9").andExpect(status().isForbidden());   // role before body
        as("ten_s9", "admin");
        send("/api/v1/workforce/staff-shifts", "{not json", "h9").andExpect(status().isBadRequest());
    }
}
