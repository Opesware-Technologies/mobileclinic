package com.opeshealth.care_plans;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.care_plans.application.CarePlanException;
import com.opeshealth.care_plans.application.CarePlanException.Kind;
import com.opeshealth.care_plans.application.CarePlanJob;
import com.opeshealth.care_plans.application.CarePlanModels.Page;
import com.opeshealth.care_plans.application.CarePlanPorts;
import com.opeshealth.care_plans.application.CarePlanPortalService;
import com.opeshealth.care_plans.application.CarePlanService;
import com.opeshealth.care_plans.application.CarePlanService.EnrolInput;
import com.opeshealth.care_plans.application.CarePlanService.OfferingInput;
import com.opeshealth.care_plans.application.CarePlanService.TemplateInput;
import com.opeshealth.care_plans.domain.CarePlans;
import com.opeshealth.care_plans.domain.CarePlans.Check;
import com.opeshealth.care_plans.domain.CarePlans.DayRule;
import com.opeshealth.care_plans.domain.CarePlans.Definition;
import com.opeshealth.care_plans.domain.CarePlans.EscalationStep;
import com.opeshealth.care_plans.infrastructure.JdbcCarePlanStore;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * Care plans on real PostgreSQL as the NOBYPASSRLS app role, with the other modules behind fake ports: the D3 verification gate, self-subscription pending until a
 * clinician accepts (D5), every visit booked through the scheduling port (a refused slot stays planned), idempotent missed-visit escalation, patients see only
 * their own plans, the disclosure log of patient shares, payment idempotency, offering activation refused while grace/escalation are UNSET (D14).
 */
class CarePlanServiceTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app, owner;
    private static CarePlanService svc;
    private static CarePlanPortalService portal;
    private static CarePlanJob job;
    static final FakeScheduling SCHED = new FakeScheduling();
    static final AtomicInteger FOLLOW_UPS = new AtomicInteger();
    static final FakeBilling BILLING = new FakeBilling();
    static final FakeChat CHAT = new FakeChat();
    static final Map<String, String> LINKS = new HashMap<>();   // portal actor -> patient
    static final Set<String> RELEASED = new java.util.HashSet<>();

    static final class FakeScheduling implements CarePlanPorts.Scheduling {
        final List<String> keys = new ArrayList<>();
        final Map<String, String> status = new HashMap<>();
        boolean refuse;
        @Override public Booked book(TenantContext ctx, String f, String p, String vt, String prov, Instant s, Instant e, String key) {
            if (refuse) throw new RuntimeException("SLOT_FULL: the provider is already booked for that time (overbooking limit 0)");
            keys.add(key + "|" + vt + "|" + prov);
            String id = "appt-" + key;
            status.putIfAbsent(id, "requested");
            return new Booked(id, "requested");
        }
        @Override public Optional<String> status(TenantContext ctx, String id) { return Optional.ofNullable(status.get(id)); }
        @Override public void cancel(TenantContext ctx, String id, String reason) { status.put(id, "cancelled"); }
    }

    static final class FakeBilling implements CarePlanPorts.Billing {
        final Map<String, String> invoices = new HashMap<>();   // key -> invoice id
        final Map<String, String> status = new HashMap<>();
        final Map<String, Payment> payments = new HashMap<>();
        @Override public String issueInvoice(TenantContext ctx, String pid, String d, long amt, LocalDate due, String key) {
            return invoices.computeIfAbsent(key, k -> { String id = "inv-" + invoices.size(); status.put(id, "unpaid"); return id; });
        }
        @Override public Optional<String> invoiceStatus(TenantContext ctx, String id) { return Optional.ofNullable(status.get(id)); }
        @Override public Payment pay(TenantContext ctx, String pid, String inv, long amount, String provider, String phone, String key) {
            return payments.computeIfAbsent(key, k -> new Payment("col-" + payments.size(), inv, amount, "pending", null));
        }
    }

    static final class FakeChat implements CarePlanPorts.Chat {
        final List<Message> all = new ArrayList<>();
        final Map<String, String> enrolmentOf = new HashMap<>();
        @Override public Page<Message> thread(TenantContext ctx, String eid, String cursor, int limit) {
            return new Page<>(all.stream().filter(m -> eid.equals(enrolmentOf.get(m.id()))).toList(), null);
        }
        @Override public Message post(TenantContext ctx, String f, String p, String eid, boolean fromPatient, String body, String sk, String sr) {
            Message m = new Message("m" + all.size(), fromPatient ? "patient_to_clinic" : "clinic_to_patient", body, ctx.actorId(), sk, sr, Instant.now(), null);
            all.add(m);
            enrolmentOf.put(m.id(), eid);
            return m;
        }
        @Override public void markRead(TenantContext ctx, String eid, boolean byPatient) { }
    }

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(CarePlanServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE cp_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_c' || g, 'C' || g FROM generate_series(1, 9) g");
            for (String t : List.of("ten_c1", "ten_c2", "ten_c3", "ten_c4", "ten_c5", "ten_c6", "ten_c7"))
                for (String f : List.of("api.care_plans", "api.patient_engagement", "api.provider_adapters"))
                    s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('" + t + "','" + f + "',true)");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("cp_login", "postgres"), "cp_login", "x");
        app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        CarePlanPorts.Events events = (ctx, f, at, aid, type, payload) -> app.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (?,?,?,?,?,?,?::jsonb)",
                java.util.UUID.randomUUID(), ctx.tenantId(), f, at, aid, type, payload);
        svc = new CarePlanService(new JdbcTenantFeatureFlags(tx, app), tx, new JdbcCarePlanStore(app), SCHED, (ctx, e, p, d, r, a) -> "fu-" + FOLLOW_UPS.incrementAndGet(), BILLING, CHAT, events,
                new JdbcIdempotencyKeys(app), null);
        CarePlanPorts.Patients patients = new CarePlanPorts.Patients() {
            @Override public void requireLinked(TenantContext ctx, String pid) {
                if (!ctx.roles().contains("patient") || !pid.equals(LINKS.get(ctx.actorId()))) throw new CarePlanException(Kind.NOT_FOUND, "patient not found");
            }
            @Override public Optional<String> facilityOf(TenantContext ctx, String pid) { requireLinked(ctx, pid); return Optional.of("fac_1"); }
        };
        portal = new CarePlanPortalService(svc, patients, (ctx, pid, kind, id) -> RELEASED.contains(pid + "|" + kind + "|" + id));
        job = new CarePlanJob(svc, 100);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    static TenantContext who(String t, String actor, String... roles) { return new TenantContext(t, Set.of("*"), actor, Set.of(roles), false); }
    static TenantContext admin(String t) { return who(t, "adm-1", "admin"); }
    static TenantContext doc(String t) { return who(t, "doc-1", "clinician"); }
    static TenantContext doctorAdmin(String t) { return who(t, "doc-admin", "clinician", "admin"); }

    static CarePlanException fail(Runnable r) {
        try { r.run(); } catch (CarePlanException e) { return e; }
        throw new AssertionError("expected CarePlanException");
    }

    static Definition def(boolean chat) { return new Definition("weekly", 1, null, true, 30, chat, List.of(new CarePlans.Education("Foot care", "Soins des pieds", "b", "b"))); }

    /** A published, verified template with an active offering at fac_1 (horizon 4 weeks, grace 1 day, two escalation steps). */
    static String[] plan(String t, String visibility, Long price, boolean chat) {
        var d = svc.createTemplate(admin(t), new TemplateInput("DM-" + t + visibility, "Diabetes", "Diabète", "diabetes", visibility, def(chat),
                List.of(new Check("fasting_glucose", "Fasting glucose", "Glycémie à jeun", "numeric", "local unit", "lab", null, null, null))), "tpl-" + t + visibility);
        String tid = d.template().id();
        svc.verify(doctorAdmin(t), tid, 1, "reviewed");
        svc.templateTransition(admin(t), tid, d.template().version(), "publish");
        svc.putSetting(admin(t), "fac_1", "generation_horizon_weeks", 0L, "4");
        var o = svc.putOffering(admin(t), tid, 0L, new OfferingInput("fac_1", price, price == null ? null : "monthly", "chronic", 20, 1,
                List.of(new EscalationStep(1, "notify_clinician"), new EscalationStep(2, "create_follow_up")), null));
        o = svc.offeringTransition(admin(t), o.id(), o.version(), "activate");
        return new String[] {tid, o.id()};
    }

    static DayRule tuesday() { return new DayRule(DayOfWeek.TUESDAY, null, LocalTime.of(9, 0), "Africa/Douala"); }

    @Test
    void publishIsBlockedUntilAClinicianWithAdminRightsVerifiesTheVersion() {
        String t = "ten_c1";
        var d = svc.createTemplate(admin(t), new TemplateInput("HTN", "Hypertension", "Hypertension", "hypertension", "staff_only", def(false),
                List.of(new Check("sbp", "Systolic", "Systolique", "numeric", "mmHg", "vitals", new java.math.BigDecimal("1"), new java.math.BigDecimal("2"), "facility protocol"))), "k1");
        assertThat(d.versions().get(0).verificationStatus()).isEqualTo("unverified");
        assertThat(fail(() -> svc.templateTransition(admin(t), d.template().id(), d.template().version(), "publish")).getMessage()).contains("VERIFICATION_REQUIRED");
        assertThat(fail(() -> svc.verify(doc(t), d.template().id(), 1, null)).kind()).isEqualTo(Kind.FORBIDDEN);     // clinician without admin rights
        assertThat(fail(() -> svc.verify(admin(t), d.template().id(), 1, null)).kind()).isEqualTo(Kind.FORBIDDEN);   // admin who is not a clinician
        svc.verify(doctorAdmin(t), d.template().id(), 1, "checked against the facility protocol");
        var pub = svc.templateTransition(admin(t), d.template().id(), d.template().version(), "publish");
        assertThat(pub.template().status()).isEqualTo("published");
        // a new version is unverified again: publishing it is blocked
        var v2 = svc.addVersion(admin(t), d.template().id(), pub.template().version(), def(false), List.of());
        assertThat(fail(() -> svc.templateTransition(admin(t), d.template().id(), v2.template().version(), "publish")).getMessage()).contains("VERIFICATION_REQUIRED");
        // offering cannot be activated while grace / escalation are UNSET (D14)
        var o = svc.putOffering(admin(t), d.template().id(), 0L, new OfferingInput("fac_1", null, null, "chronic", null, null, null, null));
        assertThat(fail(() -> svc.offeringTransition(admin(t), o.id(), o.version(), "activate")).kind()).isEqualTo(Kind.NOT_CONFIGURED);
    }

    @Test
    void selfSubscriptionStaysPendingUntilAClinicianAccepts() {
        String t = "ten_c2";
        String[] p = plan(t, "patient_subscribable", null, false);
        LINKS.put("acct-2", "pat-2");
        var pt = who(t, "acct-2", "patient");
        assertThat(portal.catalogue(pt, "pat-2")).extracting(c -> c.offeringId()).contains(p[1]);
        var mine = portal.subscribe(pt, "pat-2", p[1], "sub-k");
        assertThat(mine.enrolment().status()).isEqualTo("pending_acceptance");
        assertThat(portal.subscribe(pt, "pat-2", p[1], "sub-k").enrolment().id()).isEqualTo(mine.enrolment().id());   // idempotent
        assertThat(svc.visits(admin(t), mine.enrolment().id())).isEmpty();                                            // nothing booked before acceptance
        int before = SCHED.keys.size();
        var accepted = svc.accept(doc(t), mine.enrolment().id(), mine.enrolment().version(), null, List.of("nurse-2"), tuesday(), null);
        assertThat(accepted.enrolment().status()).isEqualTo("active");
        assertThat(accepted.enrolment().primaryClinicianId()).isEqualTo("doc-1");
        assertThat(SCHED.keys.size()).isGreaterThan(before);
    }

    @Test
    void everyVisitIsBookedThroughSchedulingAndARefusedSlotStaysPlanned() {
        String t = "ten_c3";
        String[] p = plan(t, "staff_only", null, false);
        SCHED.refuse = true;
        var e = svc.enrol(doc(t), new EnrolInput("pat-3", p[0], "fac_1", null, List.of(), tuesday(), null, "ncd", "ncd-rec-1"), "enr-3");
        SCHED.refuse = false;
        assertThat(e.visits()).isNotEmpty().allSatisfy(v -> {
            assertThat(v.status()).isEqualTo("planned");
            assertThat(v.appointmentId()).isNull();
            assertThat(v.bookingError()).contains("SLOT_FULL");
        });
        assertThat(e.enrolment().registryRef()).isEqualTo("ncd-rec-1");   // linked by reference
        int booked = svc.generate(doc(t), e.enrolment().id());
        assertThat(booked).isGreaterThan(0);
        var vs = svc.visits(doc(t), e.enrolment().id());
        assertThat(vs.stream().filter(v -> v.status().equals("booked"))).allSatisfy(v -> assertThat(SCHED.keys).contains("cp-visit-" + v.id() + "|chronic|doc-1"));
        // re-running the generator neither duplicates visits nor re-books
        int n = vs.size();
        svc.generate(doc(t), e.enrolment().id());
        assertThat(svc.visits(doc(t), e.enrolment().id())).hasSize(n);
    }

    @Test
    void missedVisitEscalationRunsEachStepOnce() {
        String t = "ten_c4";
        String[] p = plan(t, "staff_only", null, false);
        var e = svc.enrol(doc(t), new EnrolInput("pat-4", p[0], "fac_1", null, List.of(), tuesday(), LocalDate.now(ZoneOffset.UTC), null, null), "enr-4");
        // a visit planned five days ago, booked, never checked in
        String vid = e.visits().get(0).id();
        owner.update("update care_plans.enrolment_visit set planned_at = now() - interval '5 days', status = 'booked', appointment_id = 'appt-x' where tenant_id = ? and id = ?", t, vid);
        SCHED.status.put("appt-x", "confirmed");
        int fu0 = FOLLOW_UPS.get();
        job.run(who(t, "system:jobs", "system"));
        job.run(who(t, "system:jobs", "system"));
        var v = svc.visits(doc(t), e.enrolment().id()).stream().filter(x -> x.id().equals(vid)).findFirst().orElseThrow();
        assertThat(v.status()).isEqualTo("missed");
        assertThat(v.escalationStep()).isEqualTo(2);
        assertThat(v.followUpId()).isNotNull();
        assertThat(FOLLOW_UPS.get() - fu0).isEqualTo(1);
        assertThat(owner.queryForObject("select count(*) from platform.outbox_events where tenant_id = ? and event_type = 'care_plans.visit.escalated' and payload->>'visitId' = ?", Integer.class, t, vid)).isEqualTo(2);
        assertThat(svc.enrolment(doc(t), e.enrolment().id()).enrolment().missedCount()).isEqualTo(1);
    }

    @Test
    void patientsSeeOnlyTheirOwnPlansAndOutsidersOfTheCareTeamAreRefused() {
        String t = "ten_c5";
        String[] p = plan(t, "patient_subscribable", null, true);
        var e = svc.enrol(doc(t), new EnrolInput("pat-5", p[0], "fac_1", null, List.of("nurse-5"), tuesday(), null, null, null), "enr-5");
        LINKS.put("acct-5", "pat-5");
        LINKS.put("acct-6", "pat-6");
        assertThat(portal.myPlans(who(t, "acct-5", "patient"), "pat-5")).hasSize(1);
        assertThat(portal.myPlans(who(t, "acct-6", "patient"), "pat-6")).isEmpty();
        assertThat(fail(() -> portal.myPlans(who(t, "acct-6", "patient"), "pat-5")).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> portal.progress(who(t, "acct-6", "patient"), "pat-6", e.enrolment().id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> portal.myPlans(doc(t), "pat-5")).kind()).isEqualTo(Kind.FORBIDDEN);   // staff role on the patient path
        assertThat(fail(() -> svc.enrolment(who(t, "doc-9", "clinician"), e.enrolment().id())).kind()).isEqualTo(Kind.FORBIDDEN);   // not on the care team
        assertThat(svc.enrolment(who(t, "nurse-5", "triage_nurse"), e.enrolment().id()).enrolment().id()).isEqualTo(e.enrolment().id());
        assertThat(fail(() -> svc.subscriptions(doc(t), null, null, 50)).kind()).isEqualTo(Kind.FORBIDDEN);   // billing view is cashier/admin only
        assertThat(svc.subscriptions(who(t, "cash-1", "cashier"), null, null, 50).items()).isEmpty();
        // the flag OFF answers 404 before the role
        assertThat(fail(() -> svc.templates(doc("ten_c9"), null, null, 10)).kind()).isEqualTo(Kind.NOT_FOUND);
    }

    @Test
    void everyRecordAPatientSharesInTheHealthChatIsLogged() {
        String t = "ten_c6";
        String[] p = plan(t, "patient_subscribable", null, false);
        var e = svc.enrol(doc(t), new EnrolInput("pat-7", p[0], "fac_1", null, List.of("nurse-7"), tuesday(), null, null, null), "enr-7");
        LINKS.put("acct-7", "pat-7");
        var pt = who(t, "acct-7", "patient");
        assertThat(fail(() -> portal.post(pt, "pat-7", e.enrolment().id(), "hello", null, null, "c0")).getMessage()).contains("not been opened");
        var opened = svc.openChat(doc(t), e.enrolment().id());
        assertThat(opened.open()).isTrue();
        svc.putSetting(admin(t), "fac_1", "emergency_number", 0L, "112");
        assertThat(portal.chat(pt, "pat-7", e.enrolment().id(), null, 50).emergencyNumber()).isEqualTo("112");
        assertThat(fail(() -> portal.post(pt, "pat-7", e.enrolment().id(), "see this", "lab_result", "lab-unreleased", "c1")).kind()).isEqualTo(Kind.NOT_FOUND);
        RELEASED.add("pat-7|lab|lab-1");
        var m = portal.post(pt, "pat-7", e.enrolment().id(), "my result", "lab_result", "lab-1", "c2");
        assertThat(portal.post(pt, "pat-7", e.enrolment().id(), "my result", "lab_result", "lab-1", "c2").id()).isEqualTo(m.id());   // idempotent replay
        var rows = owner.queryForList("select recipient_actor, item_type, item_id, discloser_actor from care_plans.chat_disclosure where tenant_id = ? and message_id = ? order by recipient_actor", t, m.id());
        assertThat(rows).hasSize(2);
        assertThat(rows).extracting(r -> r.get("recipient_actor")).containsExactly("doc-1", "nurse-7");
        assertThat(rows).allSatisfy(r -> { assertThat(r.get("item_id")).isEqualTo("lab-1"); assertThat(r.get("discloser_actor")).isEqualTo("acct-7"); });
        // append-only
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> owner.update("delete from care_plans.chat_disclosure where tenant_id = ?", t)).rootCause().hasMessageContaining("append-only");
        // the care team sees the share and its first view is stamped once
        var staff = svc.chatThread(doc(t), e.enrolment().id(), null, 50);
        assertThat(staff.shares()).hasSize(2);
        assertThat(owner.queryForObject("select count(*) from care_plans.chat_disclosure where tenant_id = ? and recipient_actor = 'doc-1' and first_viewed_at is not null", Integer.class, t)).isEqualTo(1);
        // the patient never sees who opened it
        assertThat(portal.chat(pt, "pat-7", e.enrolment().id(), null, 50).shares()).isEmpty();
    }

    @Test
    void paymentIsIdempotentAndActivationWaitsForTheProviderConfirmation() {
        String t = "ten_c7";
        String[] p = plan(t, "patient_subscribable", 5000L, false);
        LINKS.put("acct-8", "pat-8");
        var pt = who(t, "acct-8", "patient");
        var mine = portal.subscribe(pt, "pat-8", p[1], "s8");
        String sid = mine.subscription().orElseThrow().id();
        var pay1 = portal.pay(pt, "pat-8", sid, "mtn_momo", "+237600000000", "pay-1");
        var pay2 = portal.pay(pt, "pat-8", sid, "mtn_momo", "+237600000000", "pay-1");
        assertThat(pay2.collectionId()).isEqualTo(pay1.collectionId());
        assertThat(pay1.amount()).isEqualTo(5000L);
        assertThat(BILLING.invoices.keySet().stream().filter(k -> k.startsWith("cp-sub-" + sid))).hasSize(1);   // one invoice per period
        var accepted = svc.accept(doc(t), mine.enrolment().id(), mine.enrolment().version(), null, List.of(), tuesday(), null);
        assertThat(accepted.enrolment().status()).isEqualTo("pending_payment");   // accepted, but not paid yet
        BILLING.status.put(pay1.invoiceId(), "paid");                              // provider callback confirmed the collection
        job.run(who(t, "system:jobs", "system"));
        var after = svc.enrolment(doc(t), mine.enrolment().id());
        assertThat(after.enrolment().status()).isEqualTo("active");
        assertThat(after.subscription().orElseThrow().status()).isEqualTo("active");
        assertThat(fail(() -> portal.pay(pt, "pat-8", sid, "mtn_momo", "+237600000000", "pay-2")).kind()).isEqualTo(Kind.STATE_CONFLICT);   // nothing left to pay
    }
}
