package com.opeshealth.outpatient_clinical;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.outpatient_clinical.application.flow.*;
import com.opeshealth.outpatient_clinical.domain.flow.*;
import com.opeshealth.outpatient_clinical.domain.flow.FlowSetting.Key;
import com.opeshealth.outpatient_clinical.domain.flow.FlowSetting.Scope;
import com.opeshealth.outpatient_clinical.infrastructure.OutboxOutpatientEvents;
import com.opeshealth.outpatient_clinical.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.outpatient_clinical.infrastructure.flow.*;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** G1 modules 2, 3, 7 (D1300-D1314) on real PostgreSQL as the NOBYPASSRLS app role: settings, overbooking, series, queue flow, referral loop, RLS, roles, idempotency. */
class PatientFlowG1Test {
    private static EmbeddedPostgres pg;
    private static PatientService patients;
    private static FlowSettingsService settings;
    private static SchedulingService sched;
    private static QueueService queue;
    private static ReferralService referrals;
    private static org.springframework.test.web.servlet.MockMvc mvc;
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(PatientFlowG1Test.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE fl_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_fl1','F1'),('ten_fl2','F2'),('ten_fl3','F3')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_fl1','api.outpatient_clinical',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("fl_login", "postgres"), "fl_login", "x");
        JdbcTemplate app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        var dir = new PatientAccessPatientDirectory(patients);
        var idem = new JdbcIdempotencyKeys(app);
        var ev = new OutboxOutpatientEvents(app);
        settings = new FlowSettingsService(tx, new JdbcFlowSettingsRepository(app), CLOCK);
        sched = new SchedulingService(tx, new JdbcSchedulingRepository(app), settings, dir, ev, idem, CLOCK);
        queue = new QueueService(tx, new JdbcQueueRepository(app), settings, dir, ev, idem, CLOCK);
        referrals = new ReferralService(tx, new JdbcReferralRepository(app), settings, dir, ev, idem, CLOCK);
        var flags = new com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags(tx, app);
        mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup(new com.opeshealth.outpatient_clinical.api.flow.SchedulingController(sched, settings, flags),
                new com.opeshealth.outpatient_clinical.api.flow.PatientQueueController(queue, settings, flags), new com.opeshealth.outpatient_clinical.api.flow.ReferralsController(referrals, settings, flags))
                .setControllerAdvice(new com.opeshealth.platform.api.FormRegisterProblemAdvice(), new com.opeshealth.outpatient_clinical.api.flow.FlowResponseAdvice()).build();
    }

    @AfterAll static void stop() throws Exception { pg.close(); }
    @AfterEach void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role + "-" + tenant, Set.of(role), false); }

    private static Patient patient(String tenant) {
        return patients.register(ctx(tenant, "admin", "f1"), "f1", new Patient(null, null, null, null, "Synthetic Flow Patient", 40, Patient.Gender.FEMALE, "+237600000012", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    @Test
    void settingsAreUnsetVersionedAndAdminOnly() {
        var admin = ctx("ten_fl1", "admin", "*");
        assertThat(settings.list(admin, Scope.SCHEDULING, Set.of("admin"))).allMatch(i -> i.value() == null);
        assertThat(fail(() -> settings.put(ctx("ten_fl1", "clinician", "*"), Scope.SCHEDULING, Key.OVERBOOKING_LIMIT, "1", "ref", 0))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> settings.put(admin, Scope.SCHEDULING, Key.OVERBOOKING_LIMIT, "abc", "ref", 0))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> settings.put(admin, Scope.SCHEDULING, Key.OVERBOOKING_LIMIT, "1", " ", 0))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> settings.put(admin, Scope.QUEUE, Key.OVERBOOKING_LIMIT, "1", "ref", 0))).isEqualTo(Kind.NOT_FOUND);
        var s = settings.put(admin, Scope.SCHEDULING, Key.REMINDER_LEAD_MINUTES, "60", "owner decision 1", 0);
        assertThat(s.version()).isEqualTo(1);
        assertThat(fail(() -> settings.put(admin, Scope.SCHEDULING, Key.REMINDER_LEAD_MINUTES, "30", "r", 0))).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(settings.put(admin, Scope.SCHEDULING, Key.REMINDER_LEAD_MINUTES, "30", "r2", 1).version()).isEqualTo(2);
        assertThat(settings.list(ctx("ten_fl2", "admin", "*"), Scope.SCHEDULING, Set.of("admin"))).allMatch(i -> i.value() == null);   // RLS: other tenant sees nothing
    }

    @Test
    void appointmentsNoDoubleBookingOverbookingSeriesAndFlow() {
        var admin = ctx("ten_fl1", "admin", "*");
        var p = patient("ten_fl1");
        sched.createVisitType(admin, new SchedulingService.VisitTypeInput("GEN", "General", "General", null, null, true), "vt1");
        assertThat(sched.createVisitType(admin, new SchedulingService.VisitTypeInput("GEN", "General", "General", null, null, true), "vt1").code()).isEqualTo("GEN");   // replay
        Instant t0 = Instant.now().plus(10, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);
        var in = new SchedulingService.CreateInput("f1", p.id(), "GEN", "dr-a", "room-1", t0, t0.plus(30, ChronoUnit.MINUTES), null);
        var a = sched.create(admin, in, "a1");
        assertThat(sched.create(admin, in, "a1").id()).isEqualTo(a.id());
        assertThat(fail(() -> sched.create(admin, in, "a2"))).isEqualTo(Kind.STATE_CONFLICT);   // slot full (overbooking UNSET = 0)
        settings.put(admin, Scope.SCHEDULING, Key.OVERBOOKING_LIMIT, "1", "owner decision 2", 0);
        sched.create(admin, in, "a3");
        assertThat(fail(() -> sched.create(admin, in, "a4"))).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(fail(() -> sched.create(ctx("ten_fl1", "cashier", "*"), null, "a5"))).isEqualTo(Kind.FORBIDDEN);   // role before body
        assertThat(fail(() -> sched.transition(admin, a.id(), Appointment.Action.CHECK_IN, null, 1))).isEqualTo(Kind.STATE_CONFLICT);   // not confirmed yet
        var c = sched.transition(admin, a.id(), Appointment.Action.CONFIRM, null, 1);
        assertThat(fail(() -> sched.transition(admin, a.id(), Appointment.Action.NO_SHOW, null, 1))).isEqualTo(Kind.VERSION_CONFLICT);
        var ns = sched.transition(admin, a.id(), Appointment.Action.NO_SHOW, "did not arrive", c.version());
        var re = sched.reschedule(admin, a.id(), t0.plus(1, ChronoUnit.DAYS), t0.plus(1, ChronoUnit.DAYS).plus(30, ChronoUnit.MINUTES), null, null, ns.version());
        assertThat(sched.get(admin, a.id()).status()).isEqualTo(Appointment.Status.RESCHEDULED);
        assertThat(re.status()).isEqualTo(Appointment.Status.REQUESTED);
        var sIn = new SchedulingService.SeriesInput(new SchedulingService.CreateInput("f1", p.id(), "GEN", "dr-b", null, t0, t0.plus(20, ChronoUnit.MINUTES), null), 7, 3);
        assertThat(fail(() -> sched.createSeries(admin, sIn, "s1"))).isEqualTo(Kind.STATE_CONFLICT);   // recurrence_max_occurrences UNSET
        settings.put(admin, Scope.SCHEDULING, Key.RECURRENCE_MAX_OCCURRENCES, "4", "owner decision 3", 0);
        var series = sched.createSeries(admin, sIn, "s1");
        assertThat(series).hasSize(3);
        assertThat(sched.createSeries(admin, sIn, "s1")).hasSize(3);
        assertThat(sched.get(ctx("ten_fl1", "clinician", "*"), a.id()).version()).isGreaterThan(1);
        assertThat(fail(() -> sched.get(ctx("ten_fl2", "admin", "*"), a.id()))).isEqualTo(Kind.NOT_FOUND);
        var w = sched.addWait(admin, new SchedulingService.WaitInput("f1", p.id(), "GEN", null, null, null), "w1");
        assertThat(sched.resolveWait(admin, w.id(), "book", re.id(), 1).status()).isEqualTo(SchedulingCatalogue.WaitlistEntry.Status.BOOKED);
    }

    @Test
    void queueTicketFlowRoutingAndWaitTargetUnsetByDefault() {
        var admin = ctx("ten_fl1", "admin", "*");
        var p = patient("ten_fl1");
        queue.createServicePoint(admin, new QueueService.ServicePointInput("TRI", "Triage", "Triage", true), "sp1");
        queue.createServicePoint(admin, new QueueService.ServicePointInput("CON", "Consult", "Consultation", true), "sp2");
        var t = queue.checkIn(admin, new QueueService.CheckInInput("f1", p.id(), "TRI", null), "q1");
        assertThat(t.ticket().tokenLabel()).isEqualTo("TRI-001");
        assertThat(t.targetState()).isEqualTo("UNSET");
        assertThat(queue.checkIn(admin, new QueueService.CheckInInput("f1", p.id(), "TRI", null), "q1").ticket().id()).isEqualTo(t.ticket().id());
        assertThat(queue.checkIn(admin, new QueueService.CheckInInput("f1", p.id(), "TRI", null), "q2").ticket().tokenLabel()).isEqualTo("TRI-002");
        var id = t.ticket().id();
        assertThat(fail(() -> queue.transition(admin, id, QueueTicket.Action.SERVE, null, null, 1))).isEqualTo(Kind.STATE_CONFLICT);
        var called = queue.transition(admin, id, QueueTicket.Action.CALL, null, null, 1);
        var served = queue.transition(admin, id, QueueTicket.Action.SERVE, null, null, called.ticket().version());
        assertThat(fail(() -> queue.transition(admin, id, QueueTicket.Action.ROUTE, null, null, served.ticket().version()))).isEqualTo(Kind.INVALID);
        var routed = queue.transition(admin, id, QueueTicket.Action.ROUTE, "CON", null, served.ticket().version());
        assertThat(routed.ticket().movements()).hasSize(2);
        assertThat(routed.ticket().servicePointCode()).isEqualTo("CON");
        assertThat(queue.board(admin, "f1", "CON")).extracting(QueueService.BoardRow::tokenLabel).contains("TRI-001");
        var done = queue.transition(admin, id, QueueTicket.Action.EXIT, null, "left", routed.ticket().version());
        assertThat(done.ticket().status()).isEqualTo(QueueTicket.Status.EXITED);
        assertThat(fail(() -> queue.transition(admin, id, QueueTicket.Action.EXIT, null, null, done.ticket().version()))).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(fail(() -> queue.get(ctx("ten_fl2", "admin", "*"), id))).isEqualTo(Kind.NOT_FOUND);
    }

    @Test
    void referralClosedLoopWithTrailAndOverdueUnsetByDefault() {
        var admin = ctx("ten_fl1", "admin", "*");
        var doc = ctx("ten_fl1", "clinician", "*");
        var p = patient("ten_fl1");
        var ph = referrals.createPhysician(admin, new ReferralService.PhysicianInput("Dr Synthetic", "Cardiology", "Synthetic Hospital", null, null, true), "x1");
        assertThat(fail(() -> referrals.createPhysician(doc, new ReferralService.PhysicianInput("Dr X", null, null, null, null, true), "x2"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> referrals.create(doc, new ReferralService.CreateInput(p.id(), null, null, null, "reason", false, null), "r0"))).isEqualTo(Kind.INVALID);
        var r = referrals.create(doc, new ReferralService.CreateInput(p.id(), ph.id(), null, Referral.CareLevel.SECONDARY, "Synthetic reason", true, "ambulance needed"), "r1");
        assertThat(r.status()).isEqualTo(Referral.Status.CREATED);
        assertThat(r.sendingFacilityId()).isEqualTo("f1");
        assertThat(referrals.worklist(doc, 50)).anyMatch(o -> o.referral().id().equals(r.id()) && o.overdue() == null);
        assertThat(fail(() -> referrals.transition(doc, r.id(), Referral.Action.ACCEPT, null, 1))).isEqualTo(Kind.STATE_CONFLICT);
        var sent = referrals.transition(doc, r.id(), Referral.Action.SEND, null, 1);
        var acc = referrals.transition(doc, r.id(), Referral.Action.ACCEPT, "booked", sent.version());
        assertThat(fail(() -> referrals.counterReferral(doc, r.id(), "text", acc.version()))).isEqualTo(Kind.STATE_CONFLICT);   // not yet seen
        var seen = referrals.transition(doc, r.id(), Referral.Action.SEEN, null, acc.version());
        var counter = referrals.counterReferral(doc, r.id(), "Synthetic counter-referral text", seen.version());
        var closed = referrals.transition(doc, r.id(), Referral.Action.CLOSE, null, counter.version());
        assertThat(closed.status()).isEqualTo(Referral.Status.CLOSED);
        assertThat(closed.history()).extracting(Referral.Event::toStatus).containsExactly("created", "sent", "accepted", "seen", "counter_referred", "closed");
        assertThat(fail(() -> referrals.get(ctx("ten_fl2", "admin", "*"), r.id()))).isEqualTo(Kind.NOT_FOUND);
    }

    @Test
    void httpRoleBeforeBodyFlagGateAndLowercaseResponses() throws Exception {
        var json = org.springframework.http.MediaType.APPLICATION_JSON;
        TenantContextHolder.set(ctx("ten_fl1", "cashier", "*"));
        mvc.perform(post("/api/v1/outpatient-clinical/scheduling/appointments").header("Idempotency-Key", "h1").contentType(json).content("{}")).andExpect(status().isForbidden());   // role before body validation
        mvc.perform(post("/api/v1/outpatient-clinical/patient-queue/service-points").header("Idempotency-Key", "h2").contentType(json).content("{}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/outpatient-clinical/referrals").header("Idempotency-Key", "h3").contentType(json).content("{}")).andExpect(status().isForbidden());
        TenantContextHolder.set(ctx("ten_fl1", "clinician", "*"));
        mvc.perform(post("/api/v1/outpatient-clinical/scheduling/visit-types").header("Idempotency-Key", "h4").contentType(json).content("{}")).andExpect(status().isForbidden());   // clinician is not admin
        TenantContextHolder.set(ctx("ten_fl1", "admin", "*"));
        mvc.perform(post("/api/v1/outpatient-clinical/scheduling/appointments").header("Idempotency-Key", "h5").contentType(json).content("{}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/outpatient-clinical/scheduling/visit-types").header("Idempotency-Key", "h6").contentType(json)
                .content("{\"code\":\"HTTP\",\"nameEn\":\"Http\",\"nameFr\":\"Http\"}")).andExpect(status().isCreated()).andExpect(jsonPath("$.code").value("HTTP"));
        mvc.perform(get("/api/v1/outpatient-clinical/scheduling/settings")).andExpect(status().isOk()).andExpect(jsonPath("$[0].key").value("overbooking_limit"));
        TenantContextHolder.set(ctx("ten_fl3", "admin", "*"));   // flag OFF (no row) => 404
        mvc.perform(get("/api/v1/outpatient-clinical/referrals/worklist")).andExpect(status().isNotFound());
    }
}
