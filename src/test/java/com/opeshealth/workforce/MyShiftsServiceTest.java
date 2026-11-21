package com.opeshealth.workforce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.platform.infrastructure.push.JdbcNotificationSources;
import com.opeshealth.workforce.api.MyShiftsController;
import com.opeshealth.workforce.api.WorkforceProblemAdvice;
import com.opeshealth.workforce.application.MyShiftsService;
import com.opeshealth.workforce.application.MyShiftsService.ConfigInput;
import com.opeshealth.workforce.application.SelfServiceRepository.When;
import com.opeshealth.workforce.application.ShiftService;
import com.opeshealth.workforce.application.ShiftService.ShiftInput;
import com.opeshealth.workforce.application.WorkforceException;
import com.opeshealth.workforce.application.WorkforceException.Kind;
import com.opeshealth.workforce.domain.Shifts.Shift;
import com.opeshealth.workforce.domain.Shifts.ShiftStatus;
import com.opeshealth.workforce.infrastructure.JdbcSelfServiceRepository;
import com.opeshealth.workforce.infrastructure.JdbcWorkforceRepository;
import com.opeshealth.workforce.infrastructure.OutboxWorkforceEvents;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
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

/** "My shifts" on real PostgreSQL as the NOBYPASSRLS app role: own records only, clock in/out with configured flags, swap maker-checker, time off, unavailability, notifications, HTTP gates. */
class MyShiftsServiceTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static ShiftService roster;
    private static MyShiftsService svc;
    private static MockMvc mvc;
    private static final Instant T0 = Instant.parse("2031-03-01T08:00:00Z");
    private static final MutableClock CLOCK = new MutableClock(T0.minusSeconds(86400));

    static final class MutableClock extends Clock {
        Instant now;
        MutableClock(Instant now) { this.now = now; }
        @Override public ZoneId getZone() { return ZoneId.of("UTC"); }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(MyShiftsServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE ms_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_m' || g, 'M' || g FROM generate_series(1, 9) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_m9','api.workforce',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("ms_login", "postgres"), "ms_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var repo = new JdbcWorkforceRepository(app);
        roster = new ShiftService(tx, repo, new OutboxWorkforceEvents(app), new JdbcIdempotencyKeys(app), CLOCK);
        svc = new MyShiftsService(tx, repo, new JdbcSelfServiceRepository(app), new OutboxWorkforceEvents(app), new JdbcIdempotencyKeys(app), CLOCK);
        mvc = MockMvcBuilders.standaloneSetup(new MyShiftsController(svc, new JdbcTenantFeatureFlags(tx, app))).setControllerAdvice(new WorkforceProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); CLOCK.now = T0.minusSeconds(86400); }

    private static TenantContext who(String tenant, String actor, String role) { return new TenantContext(tenant, Set.of("*"), actor, Set.of(role), false); }
    private static TenantContext hr(String tenant) { return who(tenant, "hr-1", "hr_payroll"); }

    private static Shift shift(String tenant, String user, long startH, long endH, String role, String area) {
        return roster.schedule(hr(tenant), new ShiftInput(null, user, "Name " + user, T0.plusSeconds(startH * 3600), T0.plusSeconds(endH * 3600), role, area), null);
    }

    private static WorkforceException fail(Runnable r) {
        try { r.run(); } catch (WorkforceException e) { return e; }
        throw new AssertionError("expected WorkforceException");
    }

    @Test
    void staffSeeOnlyTheirOwnShiftsWithColleagueNamesAndHourTotals() {
        String t = "ten_m1";
        Shift mine = shift(t, "nurse-a", 0, 8, "nurse", "Ward 3");
        shift(t, "nurse-b", 2, 10, "nurse", "Ward 3");
        shift(t, "nurse-c", 0, 8, "nurse", "Ward 4");          // another ward: not a colleague on this shift
        Shift other = shift(t, "nurse-b", 24, 32, "nurse", "Ward 3");
        var a = who(t, "nurse-a", "triage_nurse");
        var page = svc.myShifts(a, When.UPCOMING, null, null, null, 50);
        assertThat(page.items()).extracting(Shift::id).containsExactly(mine.id());
        var d = svc.detail(a, mine.id());
        assertThat(d.colleagues()).containsExactly("Name nurse-b");
        assertThat(d.clockEnabled()).isFalse();
        assertThat(d.flags().late()).isNull();
        assertThat(fail(() -> svc.detail(a, other.id())).kind()).isEqualTo(Kind.NOT_FOUND);          // someone else's shift is invisible
        assertThat(svc.hours(a, T0, T0.plusSeconds(4 * 3600)).scheduledMinutes()).isEqualTo(240);       // clipped to the window
        assertThat(svc.today(a, T0.minusSeconds(3600), T0.plusSeconds(20 * 3600))).get().extracting(x -> x.shift().id()).isEqualTo(mine.id());
        assertThat(fail(() -> svc.myShifts(who(t, "p1", "patient"), When.UPCOMING, null, null, null, 50)).kind()).isEqualTo(Kind.FORBIDDEN);
        // RLS: another tenant sees nothing
        assertThat(svc.myShifts(who("ten_m2", "nurse-a", "triage_nurse"), When.UPCOMING, null, null, null, 50).items()).isEmpty();
    }

    @Test
    void clockInOutIsOffByDefaultAndFlagsOnlyAppearWithConfiguredGrace() {
        String t = "ten_m3";
        Shift s = shift(t, "doc-a", 0, 8, "doctor", "OPD");
        var a = who(t, "doc-a", "clinician");
        CLOCK.now = T0.plusSeconds(20 * 60);
        assertThat(fail(() -> svc.clockIn(a, s.id(), T0, s.version(), "c0")).kind()).isEqualTo(Kind.STATE_CONFLICT);   // not enabled
        assertThat(fail(() -> svc.setConfig(a, new ConfigInput(true, null, 10, 5, null), 0, "k0")).kind()).isEqualTo(Kind.FORBIDDEN);
        svc.setConfig(hr(t), new ConfigInput(true, null, 10, 5, null), 0, "k1");
        assertThat(fail(() -> svc.clockIn(a, s.id(), T0, 99, "c1")).kind()).isEqualTo(Kind.VERSION_CONFLICT);
        var in = svc.clockIn(a, s.id(), T0.plusSeconds(60), s.version(), "c2");
        assertThat(in.shift().status()).isEqualTo(ShiftStatus.ACTIVE);
        assertThat(in.attendance().clockInDeviceAt()).isEqualTo(T0.plusSeconds(60));
        assertThat(in.attendance().clockInServerAt()).isEqualTo(CLOCK.now);
        assertThat(in.flags().late()).isTrue();
        assertThat(in.flags().lateMinutes()).isEqualTo(20);
        assertThat(svc.clockIn(a, s.id(), T0.plusSeconds(60), s.version(), "c2").shift().id()).isEqualTo(s.id());       // idempotent replay
        CLOCK.now = T0.plusSeconds(7 * 3600 + 58 * 60);
        var out = svc.clockOut(a, s.id(), null, in.shift().version(), "c3");
        assertThat(out.shift().status()).isEqualTo(ShiftStatus.COMPLETED);
        assertThat(out.flags().earlyLeave()).isFalse();                                                                 // 2 min early, within 5 min grace
        assertThat(svc.hours(a, T0, T0.plusSeconds(86400)).workedMinutes()).isEqualTo(7 * 60 + 38);
        assertThat(tx.execute(a, () -> app.queryForObject("select count(*) from platform.outbox_events where event_type like 'workforce.shift.clocked_%'", Integer.class))).isEqualTo(2);
    }

    @Test
    void swapNeedsColleagueAcceptanceAndAnApproverWhoIsNotAParty() {
        String t = "ten_m4";
        Shift a1 = shift(t, "rn-a", 0, 8, "nurse", "Ward 1");
        Shift b1 = shift(t, "rn-b", 24, 32, "nurse", "Ward 1");
        shift(t, "ph-c", 48, 56, "pharmacist", "Pharmacy");
        var a = who(t, "rn-a", "triage_nurse");
        var b = who(t, "rn-b", "triage_nurse");
        assertThat(svc.swapOptions(a, a1.id())).extracting(c -> c.userId()).containsExactly("rn-b");                  // same role only
        assertThat(fail(() -> svc.requestSwap(a, a1.id(), "cover", "ph-c", null, null, "s0")).kind()).isEqualTo(Kind.INVALID);
        var r = svc.requestSwap(a, a1.id(), "swap", "rn-b", b1.id(), "family event", "s1");
        assertThat(r.status()).isEqualTo("pending_colleague");
        assertThat(fail(() -> svc.requestSwap(a, a1.id(), "cover", "rn-b", null, null, "s2")).kind()).isEqualTo(Kind.STATE_CONFLICT);   // one open request per shift
        assertThat(fail(() -> svc.respondSwap(a, r.id(), true, r.version(), "s3")).kind()).isEqualTo(Kind.NOT_FOUND);                  // only the colleague
        var acc = svc.respondSwap(b, r.id(), true, r.version(), "s4");
        assertThat(acc.status()).isEqualTo("pending_approval");
        assertThat(fail(() -> svc.decideSwap(b, acc.id(), true, null, acc.version(), "s5")).kind()).isEqualTo(Kind.FORBIDDEN);
        var hrIsParty = who(t, "rn-b", "hr_payroll");
        assertThat(fail(() -> svc.decideSwap(hrIsParty, acc.id(), true, null, acc.version(), "s6")).kind()).isEqualTo(Kind.SEPARATION_OF_DUTIES);
        var ok = svc.decideSwap(hr(t), acc.id(), true, null, acc.version(), "s7");
        assertThat(ok.status()).isEqualTo("approved");
        assertThat(svc.myShifts(a, When.UPCOMING, null, null, null, 50).items()).extracting(Shift::startTime).containsExactly(b1.startTime());
        assertThat(svc.myShifts(b, When.UPCOMING, null, null, null, 50).items()).extracting(Shift::startTime).containsExactly(a1.startTime());
        assertThat(svc.myShifts(a, When.PAST, null, null, null, 50).items()).isEmpty();
        // the colleague was told through the staff notification feed source
        var src = new JdbcNotificationSources(app);
        var items = tx.execute(a, () -> src.after(t, "shift_swap", null, null, 50, CLOCK.now));
        assertThat(items.stream().flatMap(i -> i.signals().stream()).map(x -> x.messageKey())).contains("shift.swap_requested", "shift.swap_approved");
        assertThat(items.get(0).signals().get(0).recipients()).containsExactly("rn-b");
    }

    @Test
    void reminderAndClockInReminderOnlyWhenConfigured() {
        String t = "ten_m5";
        Shift s = shift(t, "lab-a", 0, 8, "lab", "Lab");
        var src = new JdbcNotificationSources(app);
        var ctx = hr(t);
        Instant before = T0.minusSeconds(30 * 60);
        assertThat(tx.execute(ctx, () -> src.after(t, "shift_reminder", null, null, 50, before))).isEmpty();
        svc.setConfig(ctx, new ConfigInput(true, null, null, null, 60), 0, "r1");
        var rem = tx.execute(ctx, () -> src.after(t, "shift_reminder", null, null, 50, before));
        assertThat(rem).hasSize(1);
        assertThat(rem.get(0).signals().get(0).messageKey()).isEqualTo("shift.reminder");
        assertThat(rem.get(0).signals().get(0).recipients()).containsExactly("lab-a");
        var late = tx.execute(ctx, () -> src.after(t, "clock_in_reminder", null, null, 50, T0.plusSeconds(60)));
        assertThat(late).extracting(i -> i.id()).containsExactly(s.id());
    }

    @Test
    void timeOffAndUnavailability() {
        String t = "ten_m6";
        var a = who(t, "cash-a", "cashier");
        var r = svc.requestTimeOff(a, LocalDate.of(2031, 4, 1), LocalDate.of(2031, 4, 3), null, "t1");
        assertThat(fail(() -> svc.decideTimeOff(who(t, "cash-a", "admin"), r.id(), true, null, r.version(), "t2")).kind()).isEqualTo(Kind.SEPARATION_OF_DUTIES);
        assertThat(fail(() -> svc.decideTimeOff(hr(t), r.id(), false, null, r.version(), "t3")).kind()).isEqualTo(Kind.INVALID);   // a rejection needs a note
        assertThat(svc.decideTimeOff(hr(t), r.id(), true, null, r.version(), "t4").status()).isEqualTo("approved");
        var u = svc.markUnavailable(a, LocalDate.of(2031, 4, 10), "exam", "u1");
        assertThat(fail(() -> svc.markUnavailable(a, LocalDate.of(2031, 4, 10), null, "u2")).kind()).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(svc.staffUnavailability(hr(t), LocalDate.of(2031, 4, 1), LocalDate.of(2031, 4, 30))).hasSize(1);
        svc.withdrawUnavailable(a, u.id(), u.version(), "u3");
        assertThat(svc.myUnavailability(a, LocalDate.of(2031, 4, 1), LocalDate.of(2031, 4, 30))).isEmpty();
        assertThat(fail(() -> svc.staffUnavailability(a, LocalDate.of(2031, 4, 1), LocalDate.of(2031, 4, 30))).kind()).isEqualTo(Kind.FORBIDDEN);
    }

    @Test
    void timeOffAndUnavailabilityAreFacilityScopedForHrAndAdmin() {
        String t = "ten_m7";
        roster.schedule(hr(t), new ShiftInput("fac-a", "nurse-a", "Name nurse-a", T0, T0.plusSeconds(8 * 3600), "nurse", "Ward 1"), null);
        roster.schedule(hr(t), new ShiftInput("fac-b", "nurse-b", "Name nurse-b", T0, T0.plusSeconds(8 * 3600), "nurse", "Ward 1"), null);
        var a = who(t, "nurse-a", "triage_nurse");                                                    // facility from the latest roster shift
        var b = new TenantContext(t, Set.of("fac-b"), "nurse-b", Set.of("triage_nurse"), false);      // facility from the token's single site
        var ra = svc.requestTimeOff(a, LocalDate.of(2031, 5, 1), LocalDate.of(2031, 5, 2), null, "f1");
        var rb = svc.requestTimeOff(b, LocalDate.of(2031, 5, 1), LocalDate.of(2031, 5, 2), null, "f2");
        assertThat(ra.facilityId()).isEqualTo("fac-a");
        assertThat(rb.facilityId()).isEqualTo("fac-b");
        svc.markUnavailable(a, LocalDate.of(2031, 5, 10), null, "f3");
        svc.markUnavailable(b, LocalDate.of(2031, 5, 10), null, "f4");
        var hrA = new TenantContext(t, Set.of("fac-a"), "hr-a", Set.of("hr_payroll"), false);
        var adminA = new TenantContext(t, Set.of("fac-a"), "admin-a", Set.of("admin"), false);
        for (var approver : List.of(hrA, adminA)) {
            assertThat(svc.timeOffRequests(approver, null, null, 50).items()).extracting(x -> x.id()).containsExactly(ra.id());
            assertThat(svc.staffUnavailability(approver, LocalDate.of(2031, 5, 1), LocalDate.of(2031, 5, 31))).extracting(x -> x.actorId()).containsExactly("nurse-a");
            assertThat(fail(() -> svc.decideTimeOff(approver, rb.id(), true, null, rb.version(), "fx-" + approver.actorId())).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        }
        assertThat(svc.decideTimeOff(hrA, ra.id(), true, null, ra.version(), "f5").status()).isEqualTo("approved");
        assertThat(svc.timeOffRequests(hr(t), null, null, 50).items()).hasSize(2);                   // tenant-wide HR sees both
        assertThat(svc.staffUnavailability(hr(t), LocalDate.of(2031, 5, 1), LocalDate.of(2031, 5, 31))).hasSize(2);
        assertThat(svc.myTimeOff(b, null, 50).items()).extracting(x -> x.id()).containsExactly(rb.id());
    }

    @Test
    void httpChecksFlagThenRoleBeforeHeadersAndBody() throws Exception {
        TenantContextHolder.set(who("ten_m1", "x", "clinician"));
        mvc.perform(get("/api/v1/workforce/my-shifts")).andExpect(status().isNotFound());                          // flag off
        TenantContextHolder.set(who("ten_m9", "p", "patient"));
        mvc.perform(post("/api/v1/workforce/my-time-off").contentType(MediaType.APPLICATION_JSON).content("{bad")).andExpect(status().isForbidden());
        TenantContextHolder.set(who("ten_m9", "n", "triage_nurse"));
        mvc.perform(put("/api/v1/workforce/shift-self-service-config").contentType(MediaType.APPLICATION_JSON).content("{bad")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/workforce/my-time-off").contentType(MediaType.APPLICATION_JSON).content("{\"startDate\":\"2031-01-01\",\"endDate\":\"2031-01-02\"}")).andExpect(status().isBadRequest()); // no key
        mvc.perform(post("/api/v1/workforce/my-time-off").header("Idempotency-Key", "h1").contentType(MediaType.APPLICATION_JSON).content("{\"startDate\":\"2031-01-01\",\"endDate\":\"2031-01-02\"}")).andExpect(status().isCreated());
        mvc.perform(get("/api/v1/workforce/my-shifts").param("when", "upcoming")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/workforce/shift-self-service-config")).andExpect(status().isOk());
        mvc.perform(post("/api/v1/workforce/my-shifts/none/clock-in").header("Idempotency-Key", "h2")).andExpect(status().isBadRequest());   // If-Match required
    }

    @Test
    void shiftPushesUseTheSoundedShiftsChannelWithGenericText() {
        List<String> bodies = new ArrayList<>();
        var expo = new com.opeshealth.platform.infrastructure.push.ExpoPushNotificationSender(json -> { bodies.add(json); return new com.opeshealth.platform.infrastructure.push.ExpoPushNotificationSender.Response(200, "{\"data\":[{\"status\":\"ok\"}]}"); }, 1, 0, ms -> { });
        expo.send("t", List.of("ExponentPushToken[a]"), "shift.reminder");
        expo.send("t", List.of("ExponentPushToken[a]"), "result.available");
        assertThat(bodies.get(0)).contains("\"channelId\":\"shifts\"").contains("\"sound\":\"default\"").contains("\"priority\":\"high\"").contains("You have an upcoming shift");
        assertThat(bodies.get(1)).contains("\"channelId\":\"important\"");   // alerting standard: results use the important channel
        assertThat(bodies.get(0)).doesNotContain("Ward").doesNotContain("Name ");
    }
}
