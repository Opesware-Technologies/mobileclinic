package com.opeshealth.mobile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.outpatient_clinical.api.mobile.PractitionerController;
import com.opeshealth.outpatient_clinical.application.mobile.PractitionerService;
import com.opeshealth.outpatient_clinical.application.mobile.PractitionerService.TileStatus;
import com.opeshealth.outpatient_clinical.infrastructure.OutboxOutpatientEvents;
import com.opeshealth.outpatient_clinical.infrastructure.mobile.JdbcPractitionerReadModel;
import com.opeshealth.patient_access.api.MobilePatientController;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.application.mobile.PatientBannerService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.patient_access.infrastructure.mobile.JdbcWristbandRepository;
import com.opeshealth.platform.api.FormRegisterProblemAdvice;
import com.opeshealth.platform.api.MyNotificationsController;
import com.opeshealth.platform.api.PushDevicesController;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.application.push.PushDeviceRepository;
import com.opeshealth.platform.application.push.PushDeviceService;
import com.opeshealth.platform.application.push.PushNotificationSender;
import com.opeshealth.platform.application.push.StaffNotificationService;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.platform.infrastructure.push.JdbcPushDeviceRepository;
import com.opeshealth.platform.infrastructure.push.JdbcStaffNotificationRepository;
import com.opeshealth.platform.infrastructure.push.PushConfig;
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
 * Mobile practitioner gaps (flag api.mobile_practitioner) on real PostgreSQL as the NOBYPASSRLS app role: banner, wristband, patient lookup, dashboard,
 * result acknowledgement, push devices, staff notification feed. Roles, facility scope, tenant isolation, idempotency, If-Match, outbox, audit. Synthetic data only.
 */
class MobilePractitionerGapsTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app, owner;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static PatientBannerService banner;
    private static PractitionerService practitioner;
    private static com.opeshealth.outpatient_clinical.application.mobile.ResultLoopService loop;
    private static PushDeviceService push;
    private static StaffNotificationService feed;
    private static final List<String> AUDIT = new CopyOnWriteArrayList<>();
    private static final List<String> SENT = new CopyOnWriteArrayList<>();
    private static MockMvc mvc;
    private static final Clock CLOCK = Clock.systemUTC();
    private static final String TOKEN = "ExponentPushToken[SyntheticTok3n_abcdef]";

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(MobilePractitionerGapsTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE mp_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_mp1','M1'),('ten_mp2','M2'),('ten_mp3','M3')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_mp1','api.mobile_practitioner',true),('ten_mp2','api.mobile_practitioner',true)");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("mp_login", "postgres"), "mp_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        var repo = new JdbcPatientRepository(app);
        patients = new PatientService(tx, repo, new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        var idem = new JdbcIdempotencyKeys(app);
        AuditRecorder audit = (ctx, f, action, id, details) -> AUDIT.add(action + "|" + id + "|" + ctx.actorId());
        banner = new PatientBannerService(tx, repo, new JdbcWristbandRepository(app), new OutboxPatientEvents(app), idem, audit, CLOCK)
                .withPrecautions(new com.opeshealth.patient_access.infrastructure.mobile.JdbcPrecautionRepository(app));
        practitioner = new PractitionerService(tx, new JdbcPractitionerReadModel(app), new OutboxOutpatientEvents(app), idem, audit, CLOCK);
        PushNotificationSender sender0 = (t, tokens, key) -> new PushNotificationSender.Outcome(PushNotificationSender.Result.SENT, List.of());
        var feed0 = new StaffNotificationService(tx, new JdbcStaffNotificationRepository(app), new JdbcPushDeviceRepository(app), sender0, CLOCK);
        loop = new com.opeshealth.outpatient_clinical.application.mobile.ResultLoopService(tx, new JdbcPractitionerReadModel(app), practitioner, new OutboxOutpatientEvents(app), idem, audit,
                com.opeshealth.outpatient_clinical.infrastructure.mobile.PractitionerConfig.alerts(feed0), CLOCK);
        PushNotificationSender sender = (t, tokens, key) -> { SENT.add(t + "|" + tokens.size() + "|" + key); return new PushNotificationSender.Outcome(PushNotificationSender.Result.SENT, tokens.stream().filter(x -> x.contains("Gone")).toList()); };
        push = new PushDeviceService(tx, new JdbcPushDeviceRepository(app), PushConfig.outbox(app), audit, sender, CLOCK);
        feed = new StaffNotificationService(tx, new JdbcStaffNotificationRepository(app), new JdbcPushDeviceRepository(app), sender, CLOCK);
        mvc = MockMvcBuilders.standaloneSetup(new MobilePatientController(banner, flags), new PractitionerController(practitioner, loop, flags), new PushDevicesController(push, flags),
                new MyNotificationsController(feed, flags)).setControllerAdvice(new FormRegisterProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role + "-" + tenant, Set.of(role), false); }

    private static Patient patient(String tenant, String fac, List<String> allergies) {
        return patients.register(ctx(tenant, "admin", fac), fac, new Patient(null, null, null, null, "Synthetic Mobile Patient", 52, Patient.Gender.FEMALE, "+237600000099", "V", null, null, null, null,
                allergies, List.of(), null, null, 0));
    }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    private static void labOrder(String tenant, String id, String fac, String patientId, String status, boolean critical, String urgency) {
        boolean done = status.equals("completed");
        owner.update("INSERT INTO diagnostics.lab_order (tenant_id,id,facility_id,accession_number,patient_id,patient_name,clinic_number,test_category,test_name,specimen_type,specimen_status,urgency,"
                + "requested_by,requested_by_actor,requested_at,completed_at,status,verified_by_actor,has_critical) VALUES (?,?,?,?,?,'n','c','hematology','FBC','blood',?,?,'d',?,now(),?,?,?,?)",
                tenant, id, fac, "A-" + id, patientId, done ? "completed" : "pending_collection", urgency, "u-clinician-" + tenant, done ? new java.sql.Timestamp(System.currentTimeMillis()) : null, status, done ? "v" : null, critical);
    }

    @Test
    void bannerWristbandAndLookup() {
        var p = patient("ten_mp1", "f1", List.of("Synthetic allergen"));
        var nurse = ctx("ten_mp1", "triage_nurse", "f1");
        var b = banner.banner(nurse, p.id());
        assertThat(b.allergies()).containsExactly("Synthetic allergen");
        assertThat(b.allergiesRecorded()).isTrue();
        assertThat(b.isolation()).isEqualTo("none_recorded");
        // precautions: nurse/clinician start and end (audited); the banner shows the active ones
        assertThat(fail(() -> banner.startPrecaution(ctx("ten_mp1", "pharmacist", "f1"), p.id(), "contact", null, "mp-pr-0"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> banner.startPrecaution(nurse, p.id(), "quarantine", null, "mp-pr-0"))).isEqualTo(Kind.INVALID);
        var pc = banner.startPrecaution(nurse, p.id(), "droplet", "Synthetic note", "mp-pr-1");
        assertThat(banner.startPrecaution(nurse, p.id(), "droplet", "Synthetic note", "mp-pr-1").id()).isEqualTo(pc.id());
        assertThat(fail(() -> banner.startPrecaution(ctx("ten_mp1", "clinician", "f1"), p.id(), "droplet", null, "mp-pr-2"))).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(banner.banner(nurse, p.id()).precautions()).containsExactly("droplet");
        assertThat(banner.banner(nurse, p.id()).isolation()).isEqualTo("active");
        assertThat(fail(() -> banner.endPrecaution(nurse, p.id(), pc.id(), "9"))).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(banner.endPrecaution(nurse, p.id(), pc.id(), "1").active()).isFalse();
        assertThat(fail(() -> banner.endPrecaution(nurse, p.id(), pc.id(), "2"))).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(banner.banner(nurse, p.id()).precautions()).isEmpty();
        assertThat(banner.precautions(ctx("ten_mp1", "lab_technician", "f1"), p.id())).hasSize(1);
        assertThat(fail(() -> banner.precautions(ctx("ten_mp2", "admin", "*"), p.id()))).isEqualTo(Kind.NOT_FOUND);
        assertThat(tx.execute(ctx("ten_mp2", "admin", "*"), () -> app.queryForObject("select count(*) from patient_access.patient_precaution", Long.class))).isZero();
        assertThat(b.mrn()).isEqualTo(p.clinicNumber());
        assertThat(fail(() -> banner.banner(ctx("ten_mp1", "cashier", "f1"), p.id()))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> banner.banner(ctx("ten_mp1", "triage_nurse", "f2"), p.id()))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(fail(() -> banner.banner(ctx("ten_mp2", "admin", "*"), p.id()))).isEqualTo(Kind.NOT_FOUND);

        var w1 = banner.issue(nurse, p.id(), "mp-wb-1");
        assertThat(w1.code()).matches("^WB-[A-Z2-7]{26}$");
        assertThat(banner.issue(nurse, p.id(), "mp-wb-1").code()).isEqualTo(w1.code());   // replay
        assertThat(fail(() -> banner.issue(ctx("ten_mp1", "pharmacist", "f1"), p.id(), "mp-wb-x"))).isEqualTo(Kind.FORBIDDEN);
        var lab = ctx("ten_mp1", "lab_technician", "f1");
        assertThat(banner.lookup(lab, w1.code()).banner().patientId()).isEqualTo(p.id());
        var w2 = banner.issue(nurse, p.id(), "mp-wb-2");
        assertThat(fail(() -> banner.lookup(lab, w1.code()))).isEqualTo(Kind.STATE_CONFLICT);   // revoked by the new one
        assertThat(banner.lookup(lab, w2.code()).wristband().active()).isTrue();
        assertThat(fail(() -> banner.lookup(ctx("ten_mp2", "admin", "*"), w2.code()))).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> banner.lookup(lab, "garbage"))).isEqualTo(Kind.NOT_FOUND);
        // forced RLS: another tenant's transaction sees no wristband rows at all
        assertThat(tx.execute(ctx("ten_mp2", "admin", "*"), () -> app.queryForObject("select count(*) from patient_access.patient_wristband", Long.class))).isZero();
        assertThat(AUDIT).anyMatch(a -> a.startsWith("UPDATE_PATIENT|" + p.id()));
        assertThat(tx.execute(nurse, () -> app.queryForObject("select count(*) from platform.outbox_events where aggregate_id = ? and event_type = 'patient_access.wristband.issued'", Long.class, p.id())))
                .isEqualTo(2);

        var found = banner.search(nurse, "Synthetic Mobile", null, 25);
        assertThat(found.items()).extracting(PatientBannerService.LookupRow::patientId).contains(p.id());
        assertThat(banner.search(ctx("ten_mp1", "radiographer", "f2"), "Synthetic Mobile", null, 25).items()).extracting(PatientBannerService.LookupRow::patientId).doesNotContain(p.id());
        assertThat(fail(() -> banner.search(nurse, "S", null, 25))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> banner.search(nurse, "Synthetic", "%%bad", 25))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> banner.search(ctx("ten_mp1", "cashier", "f1"), "Synthetic", null, 25))).isEqualTo(Kind.FORBIDDEN);
    }

    @Test
    void dashboardAndResultAcknowledgement() {
        var p = patient("ten_mp1", "f1", List.of());
        labOrder("ten_mp1", "mp-lo-crit", "f1", p.id(), "completed", true, "routine");
        labOrder("ten_mp1", "mp-lo-pend", "f1", p.id(), "pending", false, "stat_emergency");
        labOrder("ten_mp2", "mp-lo-other", "f9", "x", "completed", true, "routine");
        owner.update("INSERT INTO hospital_operations.worklist_item (tenant_id,id,facility_id,queue,dedupe_key,patient_id,ref_type,ref_id,title,priority,created_at,updated_at) "
                + "VALUES ('ten_mp1','mp-wl-1','f1','pharmacy','d1',?,'rx','r1','Synthetic dispense','stat',now(),now())", p.id());

        var nurse = ctx("ten_mp1", "triage_nurse", "f1");
        var d = practitioner.dashboard(nurse, null);
        assertThat(d.roles()).containsExactly("triage_nurse");
        assertThat(d.tiles()).anyMatch(t -> t.key().equals("emar_doses_due") && t.status() == TileStatus.NOT_CONFIGURED && t.count() == null);
        assertThat(d.tiles()).anyMatch(t -> t.key().equals("early_warning_alerts") && t.status() == TileStatus.NOT_CONFIGURED);
        owner.update("INSERT INTO orders_medication.emar_config (tenant_id, version, window_minutes, time_critical_window_minutes, updated_by, updated_at) VALUES ('ten_mp1',1,30,15,'synthetic',now())");
        d = practitioner.dashboard(nurse, null);
        assertThat(d.emarWindowMinutes()).isEqualTo(30);
        assertThat(d.tiles()).anyMatch(t -> t.key().equals("emar_doses_overdue") && t.status() == TileStatus.OK && t.count() == 0);

        var pharm = practitioner.dashboard(ctx("ten_mp1", "pharmacist", "f1"), "f1");
        assertThat(pharm.tiles()).anyMatch(t -> t.key().equals("worklist_pharmacy_urgent") && t.count() == 1);
        assertThat(practitioner.dashboard(ctx("ten_mp1", "lab_technician", "f1"), null).tiles()).anyMatch(t -> t.key().equals("lab_orders_stat_open") && t.count() == 1);
        assertThat(fail(() -> practitioner.dashboard(nurse, "f2"))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(fail(() -> practitioner.dashboard(ctx("ten_mp1", "accountant", "f1"), null))).isEqualTo(Kind.FORBIDDEN);
        assertThat(practitioner.dashboard(ctx("ten_mp1", "admin", "*"), null).roles()).containsExactly("triage_nurse", "ward_nurse", "clinician", "pharmacist", "lab_technician", "radiographer", "cashier");

        var doc = ctx("ten_mp1", "clinician", "f1");
        assertThat(critical(doc)).isEqualTo(1);   // tenant 2's critical result is never counted
        assertThat(fail(() -> practitioner.acknowledge(doc, "mp-lo-pend", "1", "mp-ack-0", null))).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(fail(() -> practitioner.acknowledge(doc, "mp-lo-crit", "7", "mp-ack-1", null))).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(fail(() -> practitioner.acknowledge(doc, "mp-lo-crit", null, "mp-ack-1", null))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> practitioner.acknowledge(ctx("ten_mp1", "admin", "*"), "mp-lo-crit", "1", "mp-ack-1", null))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> practitioner.acknowledge(ctx("ten_mp2", "clinician", "*"), "mp-lo-crit", "1", "mp-ack-x", null))).isEqualTo(Kind.NOT_FOUND);
        var a = practitioner.acknowledge(doc, "mp-lo-crit", "1", "mp-ack-1", "Seen");
        assertThat(a.acknowledgedBy()).isEqualTo("u-clinician-ten_mp1");
        assertThat(practitioner.acknowledge(doc, "mp-lo-crit", "1", "mp-ack-1", "Seen").id()).isEqualTo(a.id());
        assertThat(fail(() -> practitioner.acknowledge(doc, "mp-lo-crit", "1", "mp-ack-1", "Other"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> practitioner.acknowledge(doc, "mp-lo-crit", "1", "mp-ack-2", null))).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(critical(doc)).isZero();
        assertThat(practitioner.acknowledgements(doc, "mp-lo-crit")).hasSize(1);
        assertThatThrownBy(() -> practitioner.acknowledgements(ctx("ten_mp1", "admin", "*"), "mp-lo-crit"))   // feat/rbac-tightening: an admin only through break-glass
                .isInstanceOf(com.opeshealth.platform.application.access.ClinicalAccessDeniedException.class);
        assertThat(fail(() -> practitioner.acknowledgements(nurse, "mp-lo-crit"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(AUDIT).anyMatch(x -> x.startsWith("UPDATE_LAB_ORDER|mp-lo-crit"));
        assertThat(tx.execute(doc, () -> app.queryForObject("select count(*) from platform.outbox_events where aggregate_id = ? and event_type = 'outpatient_clinical.result_acknowledgement.recorded'",
                Long.class, a.id()))).isEqualTo(1);
        assertThat(tx.execute(ctx("ten_mp2", "admin", "*"), () -> app.queryForObject("select count(*) from outpatient_clinical.result_acknowledgement", Long.class))).isZero();
    }

    private static long critical(TenantContext c) {
        return practitioner.dashboard(c, null).tiles().stream().filter(t -> t.key().equals("critical_results_unacknowledged")).findFirst().orElseThrow().count();
    }

    @Test
    void pushDevicesAndNotificationFeedAreOwnOnly() {
        var nurse = ctx("ten_mp1", "triage_nurse", "f1");
        var r = new PushDeviceService.Registration("android", TOKEN, "1.0.0");
        var s1 = push.register(nurse, "dev-1", r, null);
        assertThat(s1.created()).isTrue();
        var s2 = push.register(nurse, "dev-1", r, null);
        assertThat(s2.created()).isFalse();
        assertThat(s2.device().version()).isEqualTo(2);
        assertThat(fail(() -> push.register(nurse, "dev-1", r, 1L))).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(fail(() -> push.register(nurse, "dev-1", new PushDeviceService.Registration("android", "not-a-token", null), null))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> push.register(ctx("ten_mp1", "patient", "f1"), "dev-1", r, null))).isEqualTo(Kind.FORBIDDEN);
        assertThat(push.mine(ctx("ten_mp1", "clinician", "f1"))).extracting(d -> d.deviceId()).doesNotContain("dev-1");   // another user never sees it
        assertThat(PushDeviceService.mask(TOKEN)).doesNotContain("SyntheticTok3n");

        var e = feed.publish(nurse, nurse.actorId(), "f1", "result", "result.critical_available", "lab_order", "mp-lo-x");
        assertThat(SENT).anyMatch(x -> x.equals("ten_mp1|1|result.critical_available"));
        var page = feed.mine(nurse, true, null, 50);
        assertThat(page.unread()).isEqualTo(1);
        assertThat(fail(() -> feed.markRead(ctx("ten_mp1", "clinician", "f1"), e.id(), null))).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> feed.markRead(ctx("ten_mp2", "triage_nurse", "f1"), e.id(), null))).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> feed.mine(ctx("ten_mp1", "patient", "f1"), false, null, 50))).isEqualTo(Kind.FORBIDDEN);
        var read = feed.markRead(nurse, e.id(), 1L);
        assertThat(read.readAt()).isNotNull();
        assertThat(feed.markRead(nurse, e.id(), null).version()).isEqualTo(2);   // idempotent
        assertThat(feed.mine(nurse, true, null, 50).unread()).isZero();
        assertThat(feed.mine(ctx("ten_mp1", "cashier", "f1"), false, null, 50).items()).isEmpty();
        // S-10: shared phone - another user re-registers the same device/token: it moves to them, the nurse no longer receives here
        var doc = ctx("ten_mp1", "clinician", "f1");
        push.register(doc, "dev-1", r, null);
        assertThat(push.mine(doc)).extracting(d -> d.deviceId()).containsExactly("dev-1");
        assertThat(push.mine(nurse)).isEmpty();
        push.register(nurse, "dev-1", r, null);
        assertThat(push.mine(doc)).isEmpty();
        push.register(doc, "dev-2", r, null);   // same token under a new device id also moves
        assertThat(push.mine(nurse)).isEmpty();
        push.register(nurse, "dev-1", r, null);
        assertThat(tx.execute(nurse, () -> app.queryForObject("select count(*) from platform.push_device where push_token = ?", Long.class, TOKEN))).isEqualTo(1L);
        push.remove(nurse, "dev-1");
        assertThat(fail(() -> push.remove(nurse, "dev-1"))).isEqualTo(Kind.NOT_FOUND);
        assertThat(tx.execute(ctx("ten_mp2", "admin", "*"), () -> app.queryForObject("select count(*) from platform.staff_notification", Long.class))).isZero();
    }

    private static void staffMember(String tenant, String subject, String role, String facility) {
        owner.update("insert into platform.roles (tenant_id, role_key, name, badge, description, sort_order, created_at) values (?,?,?,?,?,1,now()) on conflict do nothing", tenant, role, role, role, role);
        owner.update("insert into platform.user_memberships (tenant_id, subject_id, facility_ids, created_at, created_by, updated_at, updated_by) values (?,?,?::text[],now(),'t',now(),'t') on conflict do nothing",
                tenant, subject, "{" + facility + "}");
        owner.update("insert into platform.role_assignment_events (event_id, tenant_id, subject_id, role_key, action, actor_id, occurred_at) values (gen_random_uuid(),?,?,?,'grant','t',now())", tenant, subject, role);
    }

    /** C-12/C-13: only the ordering clinician or an active cover/delegate acknowledges; covers are routed; unacknowledged critical results escalate after the
     *  clinic's interval (none configured = nothing escalates); a critical result is communicated only with a read-back-confirmed call. */
    @Test
    void closedLoopAcknowledgementRoutingEscalationAndCriticalCallLog() {
        String t = "ten_mp3";
        var p = patient(t, "f1", List.of());
        var orderer = ctx(t, "clinician", "f1");                                     // u-clinician-ten_mp3 orders every helper lab order
        var other = new TenantContext(t, Set.of("f1"), "cl-other", Set.of("clinician"), false);
        var cover = new TenantContext(t, Set.of("f1"), "cl-cover", Set.of("clinician"), false);
        var sys = new TenantContext(t, Set.of("*"), "system", Set.of("system"), false);
        var admin = ctx(t, "admin", "*");
        labOrder(t, "cl-crit", "f1", p.id(), "completed", true, "routine");
        labOrder(t, "cl-crit2", "f1", p.id(), "completed", true, "routine");
        owner.update("update diagnostics.lab_order set completed_at = now() - interval '2 hours' where tenant_id = ? and id in ('cl-crit','cl-crit2')", t);

        // server-enforced routing: a clinician who neither ordered nor covers is refused (403), even with the right version
        assertThat(fail(() -> practitioner.acknowledge(other, "cl-crit", "1", "cl-ack-o", null))).isEqualTo(Kind.FORBIDDEN);
        var view = loop.loop(other, "cl-crit");
        assertThat(view.canAcknowledge()).isFalse();
        assertThat(view.orderingClinician()).isEqualTo("u-clinician-ten_mp3");
        assertThat(loop.loop(orderer, "cl-crit").canAcknowledge()).isTrue();
        assertThat(view.escalation().status()).isEqualTo("not_configured");

        // no setting: the job routes nothing for escalation
        assertThat(loop.route(sys, 100)).isZero();
        assertThat(fail(() -> loop.route(admin, 100))).isEqualTo(Kind.FORBIDDEN);

        // the ordering clinician names a covering clinician; another clinician cannot name covers for someone else
        assertThat(fail(() -> loop.createCover(other, new com.opeshealth.outpatient_clinical.application.mobile.ResultLoopService.CoverInput("u-clinician-ten_mp3", "cl-other", "covering", null, null), "cl-cv-x")))
                .isEqualTo(Kind.UNPROCESSABLE);
        assertThat(fail(() -> loop.createCover(orderer, new com.opeshealth.outpatient_clinical.application.mobile.ResultLoopService.CoverInput(null, "u-clinician-ten_mp3", "covering", null, null), "cl-cv-s")))
                .isEqualTo(Kind.INVALID);
        var cin = new com.opeshealth.outpatient_clinical.application.mobile.ResultLoopService.CoverInput(null, "cl-cover", "covering", java.time.Instant.now().minus(java.time.Duration.ofDays(1)), null);
        var cv = loop.createCover(orderer, cin, "cl-cv-1");
        assertThat(loop.createCover(orderer, cin, "cl-cv-1").id()).isEqualTo(cv.id());                       // idempotent replay
        assertThat(fail(() -> loop.createCover(orderer, new com.opeshealth.outpatient_clinical.application.mobile.ResultLoopService.CoverInput(null, "cl-cover", "delegate", null, null), "cl-cv-1")))
                .isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(loop.covers(cover)).extracting(c -> c.id()).contains(cv.id());
        assertThat(loop.covers(other)).isEmpty();

        // level 0: released results of the orderer are routed once to the cover (staff notification), replay-safe
        int routed = loop.route(sys, 100);
        assertThat(routed).isEqualTo(2);
        assertThat(loop.route(sys, 100)).isZero();
        assertThat(feed.mine(cover, false, null, 50).items()).anyMatch(e -> e.messageKey().equals("result.routed_to_cover") && e.refId().equals("cl-crit"));

        // the cover may acknowledge, in the capacity "covering"
        assertThat(loop.loop(cover, "cl-crit").actingAs()).isEqualTo("covering");
        var ack = practitioner.acknowledge(cover, "cl-crit", "1", "cl-ack-c", null);
        assertThat(ack.actingAs()).isEqualTo("covering");
        assertThat(loop.loop(orderer, "cl-crit").escalation().status()).isEqualTo("acknowledged");

        // escalation setting: admin only, no default; If-Match on change
        assertThat(loop.setting(orderer).status()).isEqualTo("not_configured");
        var sin = new com.opeshealth.outpatient_clinical.application.mobile.ResultLoopService.SettingInput(30, "cl-head", true);
        assertThat(fail(() -> loop.putSetting(orderer, sin, null))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> loop.putSetting(admin, new com.opeshealth.outpatient_clinical.application.mobile.ResultLoopService.SettingInput(null, "cl-head", true), null))).isEqualTo(Kind.INVALID);
        var set = loop.putSetting(admin, sin, null);
        assertThat(set.setting().version()).isEqualTo(1);
        assertThat(fail(() -> loop.putSetting(admin, sin, null))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> loop.putSetting(admin, sin, "7"))).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(loop.loop(orderer, "cl-crit2").escalation().status()).isEqualTo("pending");

        // owner re-alert (level 3) + level 1: the unacknowledged critical result (released 2 h ago > 30 min) re-alerts the orderer and escalates to the next level
        // and the cover, once; the acknowledged one does not
        assertThat(loop.route(sys, 100)).isEqualTo(3);
        assertThat(loop.route(sys, 100)).isZero();
        var head = new TenantContext(t, Set.of("*"), "cl-head", Set.of("clinician"), false);
        assertThat(feed.mine(head, false, null, 50).items()).extracting(e -> e.refId() + "|" + e.messageKey()).containsExactly("cl-crit2|result.critical_unacknowledged");
        assertThat(loop.loop(orderer, "cl-crit2").escalation().status()).isEqualTo("escalated");
        assertThat(tx.execute(admin, () -> app.queryForObject("select count(*) from platform.outbox_events where aggregate_id = 'cl-crit2' and event_type = 'outpatient_clinical.result.critical_escalated'", Long.class))).isEqualTo(1);

        // ending the cover removes the right to acknowledge; If-Match required; only the principal or an admin
        assertThat(fail(() -> loop.endCover(other, cv.id(), "1"))).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> loop.endCover(orderer, cv.id(), "9"))).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(loop.endCover(orderer, cv.id(), "1").endedAt()).isNotNull();
        assertThat(fail(() -> practitioner.acknowledge(cover, "cl-crit2", "1", "cl-ack-c2", null))).isEqualTo(Kind.FORBIDDEN);
        assertThat(practitioner.acknowledge(orderer, "cl-crit2", "1", "cl-ack-o2", null).actingAs()).isEqualTo("ordering");

        // C-13: a critical-call entry without read-back does not count as communicated; one with read-back does
        assertThat(loop.loop(orderer, "cl-crit2").communicated()).isFalse();
        owner.update("insert into diagnostics.lab_critical_escalation (tenant_id,id,lab_order_id,facility_id,result_version_no,recorded_by_actor,called_person_name,called_person_role,method,called_at,read_back_confirmed,recorded_at)"
                + " values (?,'cl-call-1','cl-crit2','f1',1,'lab-1','Synthetic Doctor','clinician','telephone',now(),false,now())", t);
        assertThat(loop.loop(orderer, "cl-crit2").communicated()).isFalse();
        owner.update("insert into diagnostics.lab_critical_escalation (tenant_id,id,lab_order_id,facility_id,result_version_no,recorded_by_actor,called_person_name,called_person_role,method,called_at,read_back_confirmed,recorded_at)"
                + " values (?,'cl-call-2','cl-crit2','f1',1,'lab-1','Synthetic Doctor','clinician','telephone',now(),true,now())", t);
        var l2 = loop.loop(orderer, "cl-crit2");
        assertThat(l2.communicated()).isTrue();
        assertThat(l2.communications()).hasSize(2);
        assertThat(fail(() -> loop.loop(ctx(t, "triage_nurse", "f1"), "cl-crit2"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> loop.loop(ctx("ten_mp2", "clinician", "*"), "cl-crit2"))).isEqualTo(Kind.NOT_FOUND);
    }

    @Test
    void producerNotifiesOrdererNursesAssigneeAndApproversOncePerEvent() {
        String t = "ten_mp2";
        var sys = new TenantContext(t, Set.of("*"), "system", Set.of("system"), false);
        var p = patient(t, "f5", List.of());
        staffMember(t, "mp-nurse-f5", "triage_nurse", "f5");
        staffMember(t, "mp-nurse-f6", "triage_nurse", "f6");
        staffMember(t, "mp-acct", "accountant", "*");
        staffMember(t, "mp-maker", "admin", "*");
        labOrder(t, "mp-p-crit", "f5", p.id(), "completed", true, "routine");
        labOrder(t, "mp-p-norm", "f5", p.id(), "completed", false, "routine");
        owner.update("update diagnostics.lab_order set requested_by_actor = 'mp-doc' where tenant_id = ? and id in ('mp-p-crit','mp-p-norm')", t);
        owner.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values "
                + "(gen_random_uuid(), ?, 'f5', 'lab_order', 'mp-p-crit', 'diagnostics.lab_result.recorded', '{}'::jsonb),"
                + "(gen_random_uuid(), ?, 'f5', 'lab_order', 'mp-p-norm', 'diagnostics.lab_result.recorded', '{}'::jsonb),"
                + "(gen_random_uuid(), ?, null, 'payslip', 'mp-slip', 'workforce.payslip.submitted', '{\"payslipId\":\"mp-slip\",\"actor\":\"mp-maker\"}'::jsonb)", t, t, t);
        var sources = new com.opeshealth.platform.infrastructure.push.JdbcNotificationSources(app);
        var producer = new com.opeshealth.platform.application.push.StaffNotificationProducer(tx, sources, sources, new JdbcStaffNotificationRepository(app), feed, CLOCK, 600);
        assertThat(fail(() -> producer.run(ctx(t, "admin", "*"), 100))).isEqualTo(Kind.FORBIDDEN);
        int n = producer.run(sys, 100);
        assertThat(n).isEqualTo(3);   // doctor: critical + normal; acct: payroll (maker excluded); the patient is not admitted so no nurse
        assertThat(producer.run(sys, 100)).isZero();   // lookback re-read is deduplicated
        var doc = new TenantContext(t, Set.of("f5"), "mp-doc", Set.of("clinician"), false);
        assertThat(feed.mine(doc, false, null, 50).items()).extracting(StaffNotificationService.Entry::messageKey).containsExactlyInAnyOrder("result.critical_available", "result.available");
        assertThat(feed.mine(new TenantContext(t, Set.of("*"), "mp-acct", Set.of("accountant"), false), false, null, 50).items()).extracting(StaffNotificationService.Entry::messageKey).containsExactly("payroll.submitted");
        assertThat(feed.mine(new TenantContext(t, Set.of("*"), "mp-maker", Set.of("admin"), false), false, null, 50).items()).isEmpty();
        // a later release event of the same order is a new fact: one more entry for the orderer (the patient is not admitted, so no nurse)
        owner.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (gen_random_uuid(), ?, 'f5', 'lab_order', 'mp-p-crit', 'diagnostics.lab_result.released', '{}'::jsonb)", t);
        assertThat(producer.run(sys, 100)).isEqualTo(1);
        // push: a device the provider reports as gone is removed
        var nurse5 = new TenantContext(t, Set.of("f5"), "mp-doc", Set.of("clinician"), false);
        push.register(nurse5, "dev-gone", new PushDeviceService.Registration("ios", "ExpoPushToken[Gone_abcdefghijk]", null), null);
        feed.push(nurse5, List.of("mp-doc"), "result.available");
        assertThat(push.mine(nurse5)).extracting(PushDeviceRepository.Device::deviceId).doesNotContain("dev-gone");
        // an event type no source listens to produces nothing; eMAR overdue produces nothing without the clinic window
        owner.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (gen_random_uuid(), ?, 'f5', 'x', 'x', 'diagnostics.lab_result.critical', '{}'::jsonb)", t);
        assertThat(producer.run(sys, 100)).isZero();
    }

    @Test
    void expoAdapterChunksRetriesAndReportsUnregisteredTokens() {
        List<String> bodies = new CopyOnWriteArrayList<>();
        int[] calls = {0};
        List<Long> sleeps = new CopyOnWriteArrayList<>();
        var expo = new com.opeshealth.platform.infrastructure.push.ExpoPushNotificationSender(json -> {
            bodies.add(json);
            if (calls[0]++ == 0) return new com.opeshealth.platform.infrastructure.push.ExpoPushNotificationSender.Response(503, "");
            return new com.opeshealth.platform.infrastructure.push.ExpoPushNotificationSender.Response(200,
                    "{\"data\":[{\"status\":\"ok\",\"id\":\"a\"},{\"status\":\"error\",\"message\":\"x\",\"details\":{\"error\":\"DeviceNotRegistered\"}}]}");
        }, 3, 100, sleeps::add);
        var out = expo.send("ten_x", List.of("ExpoPushToken[aaaaaaaaaaaa]", "ExpoPushToken[bbbbbbbbbbbb]"), "result.critical_available");
        assertThat(out.result()).isEqualTo(PushNotificationSender.Result.SENT);
        assertThat(out.invalidTokens()).containsExactly("ExpoPushToken[bbbbbbbbbbbb]");
        assertThat(sleeps).containsExactly(100L);
        assertThat(bodies.get(1)).contains("You have a new critical result").contains("\"key\":\"result.critical_available\"").doesNotContain("Synthetic");
        var down = new com.opeshealth.platform.infrastructure.push.ExpoPushNotificationSender(json -> { throw new java.io.IOException("down"); }, 3, 10, sleeps::add);
        assertThat(down.send("ten_x", List.of("ExpoPushToken[aaaaaaaaaaaa]"), "task.assigned").result()).isEqualTo(PushNotificationSender.Result.FAILED);
    }

    @Test
    void httpFlagGateAndRoleBeforeValidation() throws Exception {
        TenantContextHolder.set(ctx("ten_mp3", "clinician", "f1"));
        mvc.perform(get("/api/v1/outpatient-clinical/practitioner-dashboard")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/platform/my-notifications")).andExpect(status().isNotFound());
        TenantContextHolder.set(ctx("ten_mp1", "triage_nurse", "f1"));
        // refused role: 403 before the missing If-Match / Idempotency-Key and the bad body are looked at
        mvc.perform(post("/api/v1/outpatient-clinical/lab-results/nope/acknowledgements").contentType(MediaType.APPLICATION_JSON).content("{bad")).andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/outpatient-clinical/result-escalation-settings").contentType(MediaType.APPLICATION_JSON).content("{bad")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/outpatient-clinical/result-covers").contentType(MediaType.APPLICATION_JSON).content("{bad")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/outpatient-clinical/lab-results/nope/loop")).andExpect(status().isForbidden());
        TenantContextHolder.set(ctx("ten_mp1", "accountant", "f1"));
        mvc.perform(put("/api/v1/platform/push-devices/bad id!").header("If-Match", "x").contentType(MediaType.APPLICATION_JSON).content("{bad")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/patient-access/patients/nope/wristbands")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/patient-access/patient-lookup")).andExpect(status().isForbidden());
        TenantContextHolder.set(ctx("ten_mp1", "clinician", "f1"));
        mvc.perform(post("/api/v1/outpatient-clinical/lab-results/nope/acknowledgements").contentType(MediaType.APPLICATION_JSON).content("{bad")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/patient-access/patient-lookup").param("q", "x")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/outpatient-clinical/result-covers").contentType(MediaType.APPLICATION_JSON).content("{bad")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/outpatient-clinical/lab-results/nope/loop")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/outpatient-clinical/result-escalation-settings")).andExpect(status().isOk());
        mvc.perform(put("/api/v1/platform/push-devices/dev-http").contentType(MediaType.APPLICATION_JSON).content("{\"platform\":\"ios\",\"pushToken\":\"" + TOKEN.replace("[", "\\u005b") + "\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.pushTokenMasked").value(PushDeviceService.mask(TOKEN)));
        mvc.perform(get("/api/v1/outpatient-clinical/practitioner-dashboard")).andExpect(status().isOk()).andExpect(jsonPath("$.roles[0]").value("clinician"));
        mvc.perform(get("/api/v1/platform/my-notifications").param("unread", "maybe")).andExpect(status().isBadRequest());
    }

    // ---- mobile audit wave: S-08 / S-09 / S-21 -------------------------------------------------------------------------------------
    @Test
    void s08LookupBoundsRateLimitAndS09ReadAudit() {
        var reads = new com.opeshealth.platform.infrastructure.persistence.AsyncPatientReadAudit(tx, app, CLOCK, 100);
        try {
            var svc = new PatientBannerService(tx, new JdbcPatientRepository(app), new JdbcWristbandRepository(app), new OutboxPatientEvents(app), new JdbcIdempotencyKeys(app), AuditRecorder.NONE, CLOCK)
                    .withPrecautions(new com.opeshealth.patient_access.infrastructure.mobile.JdbcPrecautionRepository(app)).withReadAudit(reads)
                    .withLookupLimiter(new com.opeshealth.platform.application.ratelimit.RateLimiter("t", com.opeshealth.platform.application.ratelimit.RateLimiter.Config.of(3, 60), CLOCK));
            for (int i = 0; i < 22; i++) patient("ten_mp1", "f1", List.of());
            var nurse = ctx("ten_mp1", "triage_nurse", "f1");
            assertThat(fail(() -> svc.search(nurse, "Sy", null, 25))).isEqualTo(Kind.INVALID);          // < 3 characters (counts against the limit too)
            var page = svc.search(nurse, "Synthetic Mobile", null, 50);
            assertThat(page.items()).hasSize(PatientBannerService.LOOKUP_MAX_ROWS);                         // capped at 20
            var p = svc.banner(nurse, page.items().get(0).patientId()).patientId();
            svc.precautions(nurse, p);
            svc.search(nurse, "Synthetic Mobile", null, 5);
            assertThatThrownBy(() -> svc.search(nurse, "Synthetic Mobile", null, 5)).isInstanceOf(com.opeshealth.platform.application.ratelimit.RateLimitedException.class);
            // another user has their own bucket
            svc.search(ctx("ten_mp1", "clinician", "f1"), "Synthetic Mobile", null, 5);
            reads.flush();
            var kinds = tx.execute(nurse, () -> app.queryForList("select record_kind from platform.sensitive_read_log where actor_id = ? and category = 'patient_read'", String.class, nurse.actorId()));
            assertThat(kinds).contains("patient_banner", "patient_precautions", "patient_lookup");
            // the search is stored as a hash with the row count; the query text never appears
            var row = tx.execute(nurse, () -> app.queryForMap("select record_id, result_count, patient_id from platform.sensitive_read_log where actor_id = ? and record_kind = 'patient_lookup' and result_count = 20", nurse.actorId()));
            assertThat((String) row.get("record_id")).hasSize(64).doesNotContain("Synthetic");
            assertThat(row.get("patient_id")).isNull();
            assertThat(tx.execute(ctx("ten_mp2", "admin", "*"), () -> app.queryForObject("select count(*) from platform.sensitive_read_log", Long.class))).isZero();   // RLS
        } finally { reads.close(); }
    }

    @Test
    void s21WristbandExpiresUniform404AndRevokedOnDischarge() {
        var svc = new PatientBannerService(tx, new JdbcPatientRepository(app), new JdbcWristbandRepository(app), new OutboxPatientEvents(app), new JdbcIdempotencyKeys(app), AuditRecorder.NONE, CLOCK)
                .withWristbandTtl(java.time.Duration.ofHours(1));
        var nurse = ctx("ten_mp1", "triage_nurse", "f1");
        var p = patient("ten_mp1", "f1", List.of());
        var w = svc.issue(nurse, p.id(), "s21-1");
        assertThat(svc.lookup(nurse, w.code()).banner().patientId()).isEqualTo(p.id());
        // a facility the caller cannot see answers like an unknown code (no state oracle)
        assertThat(fail(() -> svc.lookup(ctx("ten_mp1", "triage_nurse", "f2"), w.code()))).isEqualTo(Kind.NOT_FOUND);
        // expired -> 404
        owner.update("update patient_access.patient_wristband set issued_at = now() - interval '3 hour', expires_at = now() - interval '1 hour' where code = ?", w.code());
        assertThat(fail(() -> svc.lookup(nurse, w.code()))).isEqualTo(Kind.NOT_FOUND);
        // discharge: the consumer revokes bands issued before the discharge, not a later one
        var w2 = svc.issue(nurse, p.id(), "s21-2");
        java.time.Instant dischargedAt = java.time.Instant.now();
        var events = new java.util.ArrayList<com.opeshealth.platform.application.OutboxReader.Event>();
        events.add(new com.opeshealth.platform.application.OutboxReader.Event("e1", "f1", "admission", "adm-1", "inpatient_acute.admission.discharged",
                "{\"admissionId\":\"adm-1\",\"patientId\":\"" + p.id() + "\",\"dischargedAt\":\"" + dischargedAt + "\"}", dischargedAt));
        com.opeshealth.platform.application.OutboxReader reader = (c, type, at, id, limit) -> type.equals("inpatient_acute.admission.discharged") ? List.copyOf(events) : List.of();
        var job = new com.opeshealth.patient_access.application.mobile.WristbandDischargeJob(tx, reader, new com.opeshealth.patient_access.infrastructure.mobile.JdbcWristbandDischargeCursor(app), svc, null, 100, 300, CLOCK);
        var sys = new TenantContext("ten_mp1", Set.of(TenantContext.ALL_FACILITIES), "system:jobs", Set.of("system"), false);
        assertThat(job.run(sys)).isEqualTo(1);
        assertThat(fail(() -> svc.lookup(nurse, w2.code()))).isEqualTo(Kind.STATE_CONFLICT);
        var w3 = svc.issue(nurse, p.id(), "s21-3");                                   // re-admission later
        assertThat(job.run(sys)).isZero();                                             // replay (lookback) does not touch the newer band
        assertThat(svc.lookup(nurse, w3.code()).wristband().active()).isTrue();
        assertThat(tx.execute(nurse, () -> app.queryForObject("select count(*) from platform.outbox_events where aggregate_id = ? and event_type = 'patient_access.wristband.revoked'", Long.class, p.id()))).isEqualTo(1);
    }

    @Test
    void rateLimiterTokenBucket() {
        long[] now = {0};
        Clock c = new Clock() {
            public java.time.ZoneId getZone() { return java.time.ZoneOffset.UTC; }
            public Clock withZone(java.time.ZoneId z) { return this; }
            public java.time.Instant instant() { return java.time.Instant.ofEpochMilli(now[0]); }
        };
        var rl = new com.opeshealth.platform.application.ratelimit.RateLimiter("x", com.opeshealth.platform.application.ratelimit.RateLimiter.Config.of(2, 60), c);
        assertThat(rl.tryAcquire("a")).isZero();
        assertThat(rl.tryAcquire("a")).isZero();
        assertThat(rl.tryAcquire("a")).isEqualTo(30);
        assertThat(rl.tryAcquire("b")).isZero();
        now[0] = 30_000;
        assertThat(rl.tryAcquire("a")).isZero();
        assertThat(rl.tryAcquire("a")).isPositive();
        assertThatThrownBy(() -> rl.acquireOrThrow("a")).isInstanceOf(com.opeshealth.platform.application.ratelimit.RateLimitedException.class);
        var small = new com.opeshealth.platform.application.ratelimit.RateLimiter("y", new com.opeshealth.platform.application.ratelimit.RateLimiter.Config(1, 60, 3), c);
        for (int i = 0; i < 10; i++) small.tryAcquire("k" + i);   // bounded map never throws
        assertThat(small.tryAcquire("k9")).isPositive();
        assertThat(com.opeshealth.patient_access.infrastructure.HttpPortalAccess.scopeOf("/api/v1/diagnostics/portal/patients/p/lab-results")).isEqualTo("results");
        assertThat(com.opeshealth.patient_access.infrastructure.HttpPortalAccess.scopeOf("/api/v1/patient-access/portal/patients/p/contact")).isEqualTo("contact");
        assertThat(com.opeshealth.patient_access.infrastructure.HttpPortalAccess.scopeOf("/api/v1/patient-access/portal/patients/p")).isEqualTo("demographics");
        assertThat(com.opeshealth.patient_access.infrastructure.HttpPortalAccess.scopeOf("/api/v1/telehealth/portal/x")).isEqualTo("unknown");
    }
}
