package com.opeshealth.mobile;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.outpatient_clinical.application.mobile.PractitionerService;
import com.opeshealth.outpatient_clinical.application.mobile.PractitionerService.Tile;
import com.opeshealth.outpatient_clinical.application.mobile.PractitionerService.TileStatus;
import com.opeshealth.outpatient_clinical.application.mobile.ResultLoopService;
import com.opeshealth.outpatient_clinical.application.mobile.ResultLoopService.SettingInput;
import com.opeshealth.outpatient_clinical.infrastructure.OutboxOutpatientEvents;
import com.opeshealth.outpatient_clinical.infrastructure.mobile.JdbcPractitionerReadModel;
import com.opeshealth.outpatient_clinical.infrastructure.mobile.PractitionerConfig;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.application.push.PushNotificationSender;
import com.opeshealth.platform.application.push.StaffNotificationService;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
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
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * Alerting standard on real PostgreSQL as the NOBYPASSRLS app role: the critical-result escalation ladder (owner re-alert, next level / on-call role, charge
 * person; idempotent; no double escalation across two instances), the NEWS2 tiles ("not configured" until the clinic sets the window and escalation levels),
 * radiographer and cashier dashboards (cashier: no clinical field), tile order/severity and the pinned alert list. Synthetic data only.
 */
class DashboardAlertingTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app, owner;
    private static RlsTenantScopedTransactions tx;
    private static PractitionerService practitioner;
    private static ResultLoopService loop;
    private static final List<String> AUDIT = new CopyOnWriteArrayList<>();
    private static final List<String> PUSHED = new CopyOnWriteArrayList<>();
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(DashboardAlertingTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE da_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_da1','D1'),('ten_da2','D2'),('ten_da3','D3')");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("da_login", "postgres"), "da_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var idem = new JdbcIdempotencyKeys(app);
        AuditRecorder audit = (ctx, f, action, id, details) -> AUDIT.add(action + "|" + id + "|" + details);
        practitioner = new PractitionerService(tx, new JdbcPractitionerReadModel(app), new OutboxOutpatientEvents(app), idem, audit, CLOCK);
        PushNotificationSender sender = new PushNotificationSender() {
            @Override public Outcome send(String t, List<String> tokens, String key) { return send(t, tokens, key, PushNotificationSender.severity(key), false); }
            @Override public Outcome send(String t, List<String> tokens, String key, Severity sev, boolean crit) { PUSHED.add(key + "|" + sev.db()); return Outcome.of(Result.SENT); }
        };
        var feed = new StaffNotificationService(tx, new JdbcStaffNotificationRepository(app), new JdbcPushDeviceRepository(app), sender, CLOCK);
        loop = new ResultLoopService(tx, new JdbcPractitionerReadModel(app), practitioner, new OutboxOutpatientEvents(app), idem, audit, PractitionerConfig.alerts(feed), CLOCK);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String actor, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), actor, Set.of(role), false); }
    private static TenantContext sys(String tenant) { return new TenantContext(tenant, Set.of("*"), "system", Set.of("system"), false); }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    private static void criticalResult(String tenant, String id, String fac, String orderer, int minutesAgo) {
        owner.update("INSERT INTO diagnostics.lab_order (tenant_id,id,facility_id,accession_number,patient_id,patient_name,clinic_number,test_category,test_name,specimen_type,specimen_status,urgency,"
                + "requested_by,requested_by_actor,requested_at,completed_at,status,verified_by_actor,has_critical) VALUES (?,?,?,?,'pt-syn','n','c','hematology','FBC','blood','completed','routine','d',?,now(),"
                + "now() - make_interval(mins => ?),'completed','v',true)", tenant, id, fac, "A-" + id, orderer, minutesAgo);
    }

    private static void staffMember(String tenant, String subject, String role, String facility) {
        owner.update("insert into platform.roles (tenant_id, role_key, name, badge, description, sort_order, created_at) values (?,?,?,?,?,1,now()) on conflict do nothing", tenant, role, role, role, role);
        owner.update("insert into platform.user_memberships (tenant_id, subject_id, facility_ids, created_at, created_by, updated_at, updated_by) values (?,?,?::text[],now(),'t',now(),'t') on conflict do nothing",
                tenant, subject, "{" + facility + "}");
        owner.update("insert into platform.role_assignment_events (event_id, tenant_id, subject_id, role_key, action, actor_id, occurred_at) values (gen_random_uuid(),?,?,?,'grant','t',now())", tenant, subject, role);
    }

    private static long routings(String tenant, String labOrderId, int level) {
        return tx.execute(sys(tenant), () -> app.queryForObject("select count(*) from outpatient_clinical.result_routing where tenant_id = ? and lab_order_id = ? and level = ?", Long.class,
                tenant, labOrderId, level));
    }

    private static List<String> feed(String tenant, String actor) {
        return tx.execute(sys(tenant), () -> app.queryForList("select ref_id || '|' || message_key from platform.staff_notification where tenant_id = ? and recipient_actor = ? order by created_at, id",
                String.class, tenant, actor));
    }

    /** Ladder: owner re-alert at the interval, next level (on-call role) after the delay, charge person after the charge delay. Each step once, audited. */
    @Test
    void escalationLadderOwnerThenOnCallRoleThenChargeOnce() {
        String t = "ten_da1";
        var admin = ctx(t, "da-admin", "admin", "*");
        staffMember(t, "da-oncall", "clinician", "f1");
        staffMember(t, "da-offduty", "clinician", "f2");
        criticalResult(t, "da-crit-a", "f1", "da-doc", 50);    // past interval (30) + next delay (15), not past charge delay (60)
        criticalResult(t, "da-crit-b", "f1", "da-doc", 20);    // not yet due

        // validation: a charge actor needs its delay, the delay must exceed the next-level delay, the role must be known; no default interval
        assertThat(fail(() -> loop.putSetting(admin, new SettingInput(30, null, true, null, null, null, null), null))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> loop.putSetting(admin, new SettingInput(30, null, true, "cashier", null, null, null), null))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> loop.putSetting(admin, new SettingInput(30, null, true, "clinician", 15, "da-charge", null), null))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> loop.putSetting(admin, new SettingInput(30, null, true, "clinician", 15, "da-charge", 10), null))).isEqualTo(Kind.INVALID);
        var set = loop.putSetting(admin, new SettingInput(30, null, true, "clinician", 15, "da-charge", 60), null);
        assertThat(set.setting().escalateToRole()).isEqualTo("clinician");
        assertThat(set.setting().nextLevelMinutes()).isEqualTo(45);

        AUDIT.clear();
        assertThat(loop.route(sys(t), 100)).isEqualTo(2);   // owner re-alert + on-call clinician at f1 (not the f2 one)
        assertThat(feed(t, "da-doc")).containsExactly("da-crit-a|result.critical_realert");
        assertThat(feed(t, "da-oncall")).containsExactly("da-crit-a|result.critical_unacknowledged");
        assertThat(feed(t, "da-offduty")).isEmpty();
        assertThat(feed(t, "da-charge")).isEmpty();
        assertThat(loop.route(sys(t), 100)).isZero();       // idempotent
        assertThat(AUDIT).hasSize(2).allMatch(a -> a.startsWith("UPDATE_LAB_ORDER|da-crit-a|"));
        assertThat(loop.loop(ctx(t, "da-doc", "clinician", "f1"), "da-crit-a").escalation().status()).isEqualTo("escalated");
        assertThat(loop.loop(ctx(t, "da-doc", "clinician", "f1"), "da-crit-b").escalation().status()).isEqualTo("pending");

        // the charge person is reached once the charge delay passed; the critical push is URGENT on the "stat" channel family
        owner.update("update diagnostics.lab_order set completed_at = now() - interval '100 minutes' where tenant_id = ? and id = 'da-crit-a'", t);
        assertThat(loop.route(sys(t), 100)).isEqualTo(1);
        assertThat(feed(t, "da-charge")).containsExactly("da-crit-a|result.critical_unacknowledged");
        assertThat(loop.route(sys(t), 100)).isZero();
        assertThat(PushNotificationSender.severity("result.critical_realert")).isEqualTo(PushNotificationSender.Severity.URGENT);
        assertThat(PushNotificationSender.channel("result.critical_unacknowledged")).isEqualTo("stat");
    }

    /** Two instances run the job at the same moment: the run lock (FOR UPDATE SKIP LOCKED) and the unique routing rows give exactly one escalation. */
    @Test
    void noDoubleEscalationAcrossTwoInstances() throws Exception {
        String t = "ten_da2";
        loop.putSetting(ctx(t, "da2-admin", "admin", "*"), new SettingInput(10, "da2-head", true), null);
        for (int i = 0; i < 5; i++) criticalResult(t, "da2-crit-" + i, "f1", "da2-doc", 60);

        // while another instance holds the run lock, this instance escalates nothing
        try (Connection other = pg.getPostgresDatabase().getConnection()) {
            other.setAutoCommit(false);
            try (Statement s = other.createStatement()) { s.execute("select 1 from outpatient_clinical.result_escalation_setting where tenant_id = 'ten_da2' for update"); }
            assertThat(loop.route(sys(t), 100)).isZero();
            other.rollback();
        }
        assertThat(routings(t, "da2-crit-0", 1)).isZero();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CyclicBarrier go = new CyclicBarrier(2);
            List<Future<Integer>> runs = new ArrayList<>();
            for (int i = 0; i < 2; i++) runs.add(pool.submit(() -> { go.await(); return loop.route(sys(t), 100); }));
            int total = 0;
            for (Future<Integer> f : runs) total += f.get();
            int late = loop.route(sys(t), 100);   // whatever a skipped instance left is picked up by the next run, never repeated
            assertThat(total + late).isEqualTo(10);   // 5 results x (owner re-alert + next level)
        } finally {
            pool.shutdownNow();
        }
        assertThat(loop.route(sys(t), 100)).isZero();
        for (int i = 0; i < 5; i++) {
            assertThat(routings(t, "da2-crit-" + i, 1)).isEqualTo(1);
            assertThat(routings(t, "da2-crit-" + i, 3)).isEqualTo(1);
        }
        assertThat(feed(t, "da2-head")).hasSize(5);
        assertThat(feed(t, "da2-doc")).hasSize(5);
        assertThat(tx.execute(sys(t), () -> app.queryForObject("select count(*) from platform.outbox_events where tenant_id = ? and event_type = 'outpatient_clinical.result.critical_escalated'",
                Long.class, t))).isEqualTo(5);
    }

    /** NEWS2: "not configured" without the clinic's window or escalation levels; live counts once both exist. Thresholds are the configured escalation levels. */
    @Test
    void news2TilesNotConfiguredUntilWindowAndLevelsExist() {
        String t = "ten_da3";
        var nurse = ctx(t, "da3-nurse", "triage_nurse", "f1");
        var admin = ctx(t, "da3-admin", "admin", "*");
        Tile ew = tile(practitioner.dashboard(nurse, null), "early_warning_alerts");
        assertThat(ew.status()).isEqualTo(TileStatus.NOT_CONFIGURED);
        assertThat(ew.count()).isNull();
        assertThat(ew.note()).startsWith("Not configured");
        assertThat(tile(practitioner.dashboard(nurse, null), "early_warning_obs_due").status()).isEqualTo(TileStatus.NOT_CONFIGURED);
        assertThat(practitioner.news2Setting(nurse).status()).isEqualTo("not_configured");

        // admin only, no default, If-Match on change
        assertThat(fail(() -> practitioner.putNews2Setting(nurse, new PractitionerService.News2SettingInput(60, 240), null))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> practitioner.putNews2Setting(admin, new PractitionerService.News2SettingInput(null, 240), null))).isEqualTo(Kind.INVALID);
        assertThat(practitioner.putNews2Setting(admin, new PractitionerService.News2SettingInput(60, null), null).setting().version()).isEqualTo(1);
        assertThat(fail(() -> practitioner.putNews2Setting(admin, new PractitionerService.News2SettingInput(60, 240), null))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> practitioner.putNews2Setting(admin, new PractitionerService.News2SettingInput(60, 240), "5"))).isEqualTo(Kind.VERSION_CONFLICT);

        // window set, but no escalation level and no observation interval: still not configured
        assertThat(tile(practitioner.dashboard(nurse, null), "early_warning_alerts").note()).contains("escalation level");
        assertThat(tile(practitioner.dashboard(nurse, null), "early_warning_obs_due").status()).isEqualTo(TileStatus.NOT_CONFIGURED);

        // the clinic configures HIGH as an escalation level and an observation interval: counts go live
        owner.update("insert into inpatient_acute.news2_escalation_level (tenant_id, trigger_code, responder, response_time, signoff_reference, updated_by, updated_at) values (?,'HIGH','synthetic team','synthetic','SYN-1','t',now())", t);
        practitioner.putNews2Setting(admin, new PractitionerService.News2SettingInput(60, 240), "1");
        owner.update("insert into outpatient_clinical.preconsult (tenant_id,id,facility_id,patient_id,patient_name,clinic_number,reason_for_visit,duration_value,duration_unit,took_prior_medication,pain_score,triage_acuity,created_by) "
                + "values (?,'da3-pc','f1','da3-pt','Synthetic','C1','synthetic',1,'days',false,0,'urgent','t')", t);
        owner.update("insert into outpatient_clinical.triage_vitals (tenant_id,id,facility_id,preconsult_id,patient_id,acuity,recorded_by,recorded_at,news2_status,news2_score,news2_risk,news2_trigger) "
                + "values (?,'da3-v1','f1','da3-pc','da3-pt','urgent','t',now(),'computed',7,'high','HIGH'),(?,'da3-v2','f1','da3-pc','da3-pt2','urgent','t',now(),'computed',1,'low','LOW')", t, t);
        var d = practitioner.dashboard(nurse, null);
        assertThat(tile(d, "early_warning_alerts").status()).isEqualTo(TileStatus.OK);
        assertThat(tile(d, "early_warning_alerts").count()).isEqualTo(1);   // LOW is not a configured escalation level
        assertThat(tile(d, "early_warning_obs_due").status()).isEqualTo(TileStatus.OK);
        assertThat(practitioner.news2Setting(nurse).escalationTriggers()).containsExactly("HIGH");

        // NEWS2 escalations in the pinned strip respect the dashboard facility scope (two facilities; the clinician only has f1)
        owner.update("insert into platform.staff_notification (tenant_id,id,recipient_actor,facility_id,category,message_key,ref_type,ref_id,created_at) values "
                + "(?,'da3-n1','da3-doc','f1','system','news2.escalation_required','triage_vitals','da3-v1',now()),(?,'da3-n2','da3-doc','f2','system','news2.escalation_required','triage_vitals','da3-vf2',now())", t, t);
        var docF1 = ctx(t, "da3-doc", "clinician", "f1");
        assertThat(practitioner.dashboard(docF1, null).alerts()).filteredOn(a -> a.kind().equals("news2_escalation")).extracting(a -> a.refId()).containsExactly("da3-v1");
        assertThat(practitioner.dashboard(ctx(t, "da3-doc", "clinician", "f1", "f2"), "f2").alerts()).filteredOn(a -> a.kind().equals("news2_escalation")).extracting(a -> a.refId()).containsExactly("da3-vf2");
        assertThat(practitioner.dashboard(ctx(t, "da3-doc", "clinician", "f1", "f2"), null).alerts()).filteredOn(a -> a.kind().equals("news2_escalation")).hasSize(2);
        assertThat(tile(practitioner.dashboard(ctx("ten_da1", "x", "triage_nurse", "f1"), null), "early_warning_alerts").status()).isEqualTo(TileStatus.NOT_CONFIGURED);   // tenant isolation
    }

    /** Radiographer: urgent/STAT imaging, today's studies, pending reports. Cashier: payments only, no clinical tile, no eMAR window, no clinical alert. */
    @Test
    void radiographerAndCashierDashboards() {
        String t = "ten_da1";
        owner.update("INSERT INTO hospital_operations.worklist_item (tenant_id,id,facility_id,queue,dedupe_key,patient_id,ref_type,ref_id,title,priority,created_at,updated_at) VALUES "
                + "(?,'da-wl-img','f1','imaging','dimg','pt-syn','rad','r1','Synthetic study','stat',now(),now()),(?,'da-wl-cash','f1','cashier','dcash','pt-syn','inv','i1','Synthetic invoice','routine',now(),now())", t, t);
        owner.update("INSERT INTO diagnostics.radiology_study (tenant_id,id,facility_id,study_number,patient_id,patient_name,study_type,body_part,ordered_at,ordered_by_actor,status) VALUES "
                + "(?,'da-rs1','f1','RS-1','pt-syn','Synthetic','xray','chest',now(),'d','ordered'),(?,'da-rs2','f1','RS-2','pt-syn','Synthetic','ct','head',now() - interval '3 days','d','performed')", t, t);
        owner.update("INSERT INTO revenue_cycle.invoice (tenant_id,id,facility_id,invoice_number,patient_id,patient_name,issued_at,due_date,status,subtotal,tax,discount,total_amount,balance_due,created_by_actor) "
                + "VALUES (?,'da-inv','f1','INV-1','pt-syn','Synthetic',now(),current_date,'unpaid',5000,0,0,5000,5000,'t')", t);
        owner.update("INSERT INTO revenue_cycle.payment_collection (tenant_id,id,facility_id,invoice_id,provider,amount,currency,payer_masked,status,requested_by,requested_at,updated_at) VALUES "
                + "(?,'da-pc1','f1','da-inv','MTN MoMo',1000,'XAF','2376****99','failed','t',now(),now()),(?,'da-pc2','f1','da-inv','Orange Money',2000,'XAF','2376****98','pending','t',now(),now())", t, t);
        owner.update("INSERT INTO revenue_cycle.payment (tenant_id,id,facility_id,payment_number,invoice_id,amount,method,paid_at,recorded_by_actor) VALUES (?,'da-pay','f1','PAY-1','da-inv',1500,'cash',now(),'t')", t);

        var rad = practitioner.dashboard(ctx(t, "da-rad", "radiographer", "f1"), null);
        assertThat(rad.roles()).containsExactly("radiographer");
        assertThat(tile(rad, "worklist_imaging_urgent").count()).isEqualTo(1);
        assertThat(tile(rad, "worklist_imaging_urgent").severity()).isEqualTo("urgent");
        assertThat(tile(rad, "imaging_studies_today").count()).isEqualTo(1);
        assertThat(tile(rad, "imaging_reports_pending").count()).isEqualTo(1);
        assertThat(rad.tiles()).extracting(Tile::order).isSorted();

        var cash = practitioner.dashboard(ctx(t, "da-cash", "cashier", "f1"), null);
        assertThat(cash.roles()).containsExactly("cashier");
        assertThat(cash.tiles()).extracting(Tile::key).containsExactlyInAnyOrder("payment_collections_pending", "payment_collections_failed_today", "worklist_cashier_open",
                "payments_today_count", "payments_today_amount");
        assertThat(tile(cash, "payment_collections_failed_today").count()).isEqualTo(1);
        assertThat(tile(cash, "payment_collections_pending").count()).isEqualTo(1);
        assertThat(tile(cash, "payments_today_count").count()).isEqualTo(1);
        assertThat(tile(cash, "payments_today_amount").count()).isEqualTo(1500);
        assertThat(cash.emarWindowMinutes()).isNull();
        assertThat(cash.alerts()).noneMatch(a -> a.kind().equals("critical_result_unacknowledged") || a.kind().equals("news2_escalation"));
        assertThat(tile(practitioner.dashboard(ctx("ten_da2", "x", "cashier", "f1"), null), "payments_today_count").count()).isZero();   // tenant isolation
        assertThat(fail(() -> practitioner.dashboard(ctx(t, "da-acct", "accountant", "*"), null))).isEqualTo(Kind.FORBIDDEN);

        // the clinician's pinned alerts: critical results awaiting MY acknowledgement only
        criticalResult(t, "da-crit-mine", "f1", "da-me", 5);
        var mine = practitioner.dashboard(ctx(t, "da-me", "clinician", "f1"), null);
        assertThat(mine.alerts()).anyMatch(a -> a.kind().equals("critical_result_unacknowledged") && a.refId().equals("da-crit-mine") && a.severity().equals("urgent"));
        assertThat(practitioner.dashboard(ctx(t, "da-someone", "clinician", "f1"), null).alerts()).noneMatch(a -> a.refId().equals("da-crit-mine"));
        assertThat(mine.tiles().get(0).key()).isEqualTo("critical_results_unacknowledged");   // clinical sort: urgent first
    }

    private static Tile tile(PractitionerService.Dashboard d, String key) { return d.tiles().stream().filter(x -> x.key().equals(key)).findFirst().orElseThrow(); }
}
