package com.opeshealth.outpatient_clinical;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.inpatient_acute.application.News2Service;
import com.opeshealth.inpatient_acute.infrastructure.JdbcNews2LevelRepository;
import com.opeshealth.outpatient_clinical.application.OutpatientException;
import com.opeshealth.outpatient_clinical.application.TriageService;
import com.opeshealth.outpatient_clinical.domain.ClinicalValidationException;
import com.opeshealth.outpatient_clinical.domain.News2Observations;
import com.opeshealth.outpatient_clinical.domain.Preconsult;
import com.opeshealth.outpatient_clinical.domain.VitalSigns;
import com.opeshealth.outpatient_clinical.infrastructure.JdbcOutpatientRepository;
import com.opeshealth.outpatient_clinical.infrastructure.News2EarlyWarningScores;
import com.opeshealth.outpatient_clinical.infrastructure.OutboxOutpatientEvents;
import com.opeshealth.outpatient_clinical.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.application.ClinicalGates;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.push.StaffNotificationProducer;
import com.opeshealth.platform.application.push.StaffNotificationService;
import com.opeshealth.platform.domain.ClinicalGate;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.platform.infrastructure.push.JdbcNotificationSources;
import com.opeshealth.platform.infrastructure.push.JdbcPushDeviceRepository;
import com.opeshealth.platform.infrastructure.push.JdbcStaffNotificationRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * C-10 on real PostgreSQL as the NOBYPASSRLS app role: NEWS2 is computed server-side on every triage vitals save with inpatient-acute's policy, stored with the vitals,
 * returned with the clinic's escalation text, shown in the vitals history (trend), and raises a staff notification to the responsible clinician only for the triggers
 * the clinic configured to notify. Nothing is computed (and the reason is stored) when the gate is OFF, an input is missing, the patient is a child or pregnant. Synthetic data.
 */
class TriageNews2Test {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app, owner;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static TriageService triage;
    private static News2Service news2;
    private static final Set<String> GATES_ON = new java.util.concurrent.ConcurrentSkipListSet<>();
    private static final Clock CLOCK = Clock.systemUTC();
    private static final String T = "ten_n2a", T2 = "ten_n2b";

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(TriageNews2Test.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE n2_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_n2a','A'),('ten_n2b','B')");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("n2_login", "postgres"), "n2_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        ClinicalGates gates = (ctx, g) -> g == ClinicalGate.TRIAGE_SCORING || (g == ClinicalGate.NEWS2_SCORING && GATES_ON.contains(ctx.tenantId()));
        news2 = new News2Service(tx, new JdbcNews2LevelRepository(app), CLOCK).withGates(gates);
        triage = new TriageService(tx, new JdbcOutpatientRepository(app), new PatientAccessPatientDirectory(patients), new OutboxOutpatientEvents(app), new JdbcIdempotencyKeys(app), CLOCK)
                .withGates(gates).withEarlyWarning(new News2EarlyWarningScores(news2));
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role) { return new TenantContext(tenant, Set.of("f1"), "u-" + role + "-" + tenant, Set.of(role), false); }

    private static String patient(String tenant, int age) {
        return patients.register(ctx(tenant, "admin"), "f1", new Patient(null, null, null, null, "Synthetic News Patient", age, Patient.Gender.FEMALE, "+237600000123", "V", null, null, null, null,
                List.of(), List.of(), null, null, 0)).id();
    }

    /** RR 25 scores the red single-parameter value under the legacy-ported policy; the rest scores 0. */
    private static final VitalSigns RED_RR = new VitalSigns(120.0, 80.0, 70.0, 25.0, 36.8, 98.0, null, null);
    private static final News2Observations OBS = new News2Observations("A", false, null, null, "SCALE_1", "NOT_PREGNANT");

    private static TriageService.TriageOutcome record(TenantContext ctx, String pid, VitalSigns v, News2Observations o) {
        return triage.record(ctx, new TriageService.TriageInput(pid, "Synthetic reason", List.of(), null, 1, Preconsult.DurationUnit.fromDb("days"), false, null, 2, v, o),
                UUID.randomUUID().toString(), Set.of("clinician", "triage_nurse"));
    }

    private static void staffMember(String tenant, String subject, String role) {
        owner.update("insert into platform.roles (tenant_id, role_key, name, badge, description, sort_order, created_at) values (?,?,?,?,?,1,now()) on conflict do nothing", tenant, role, role, role, role);
        owner.update("insert into platform.user_memberships (tenant_id, subject_id, facility_ids, created_at, created_by, updated_at, updated_by) values (?,?,'{f1}'::text[],now(),'t',now(),'t') on conflict do nothing", tenant, subject);
        owner.update("insert into platform.role_assignment_events (event_id, tenant_id, subject_id, role_key, action, actor_id, occurred_at) values (gen_random_uuid(),?,?,?,'grant','t',now())", tenant, subject, role);
    }

    @Test
    void gateOffStoresTheReasonAndNoScore() {
        var nurse = ctx(T2, "triage_nurse");
        var out = record(nurse, patient(T2, 40), RED_RR, OBS);
        assertThat(out.vitals().news2().status()).isEqualTo("not_enabled");
        assertThat(out.vitals().news2().score()).isNull();
        assertThat(tx.execute(nurse, () -> app.queryForObject("select news2_status from outpatient_clinical.triage_vitals where id = ?", String.class, out.vitals().id()))).isEqualTo("not_enabled");
    }

    @Test
    void computedOnSaveStoredWithVitalsEscalationTextAndNotification() {
        GATES_ON.add(T);
        var nurse = ctx(T, "triage_nurse");
        String pid = patient(T, 40);
        // nothing configured: computed, escalation UNSET, nobody notified
        var first = record(nurse, pid, RED_RR, OBS);
        var n = first.vitals().news2();
        assertThat(n.status()).isEqualTo("computed");
        assertThat(n.score()).isEqualTo(3);
        assertThat(n.triggerCode()).isEqualTo("RED_SINGLE_PARAMETER");
        assertThat(n.redParameters()).containsExactly("respiration");
        assertThat(n.responder()).isNull();
        assertThat(n.notified()).isFalse();
        // the clinic configures the red trigger to notify (admin only); a nurse cannot
        assertThatThrownBy(() -> news2.putLevel(ctx(T, "triage_nurse"), "RED_SINGLE_PARAMETER", "Ward doctor", "Within 1 hour (synthetic)", "SIGNED synthetic", true, 0)).isInstanceOf(RuntimeException.class);
        news2.putLevel(ctx(T, "admin"), "RED_SINGLE_PARAMETER", "Ward doctor", "Within 1 hour (synthetic)", "SIGNED synthetic", true, 0);
        staffMember(T, "n2-doc", "clinician");
        var second = record(nurse, pid, RED_RR, new News2Observations("C", true, "nasal_cannula", 2.0, "SCALE_1", "NOT_PREGNANT"));
        var m = second.vitals().news2();
        assertThat(m.score()).isEqualTo(3 + 2 + 3);                    // red RR + oxygen + new confusion (scored as not Alert), legacy-ported policy
        assertThat(m.triggerCode()).isEqualTo("HIGH");                 // HIGH is not configured: no responder, no notification
        assertThat(m.responder()).isNull();
        assertThat(m.notified()).isFalse();
        var third = record(nurse, pid, RED_RR, OBS);
        assertThat(third.vitals().news2().responder()).isEqualTo("Ward doctor");
        assertThat(third.vitals().news2().responseTime()).isEqualTo("Within 1 hour (synthetic)");
        assertThat(third.vitals().news2().notified()).isTrue();
        // stored with the vitals and returned by the history (trend), with the ACVPU/O2 inputs
        var hist = triage.vitalsHistory(ctx(T, "clinician"), pid, null, 50).items();
        assertThat(hist).extracting(h -> h.news2().score()).containsExactly(3, 8, 3);
        assertThat(hist.get(1).observations().consciousness()).isEqualTo("C");
        assertThat(hist.get(1).observations().o2Device()).isEqualTo("nasal_cannula");
        // exactly one escalation event, and the producer notifies the clinician of the facility (not the recording nurse)
        assertThat(owner.queryForObject("select count(*) from platform.outbox_events where tenant_id = ? and event_type = ?", Long.class, T, TriageService.NEWS2_ESCALATION_EVENT)).isEqualTo(1);
        var feed = new StaffNotificationService(tx, new JdbcStaffNotificationRepository(app), new JdbcPushDeviceRepository(app), (t, tokens, key) -> new com.opeshealth.platform.application.push.PushNotificationSender.Outcome(com.opeshealth.platform.application.push.PushNotificationSender.Result.SENT, List.of()), CLOCK);
        var sources = new JdbcNotificationSources(app);
        var producer = new StaffNotificationProducer(tx, sources, sources, new JdbcStaffNotificationRepository(app), feed, CLOCK, 600);
        producer.run(new TenantContext(T, Set.of("*"), "system", Set.of("system"), false), 100);
        var doc = new TenantContext(T, Set.of("f1"), "n2-doc", Set.of("clinician"), false);
        assertThat(feed.mine(doc, false, null, 50).items()).extracting(StaffNotificationService.Entry::messageKey).containsExactly("news2.escalation_required");
        assertThat(feed.mine(nurse, false, null, 50).items()).isEmpty();
        // tenant isolation: the other tenant sees none of it
        assertThat(tx.execute(ctx(T2, "admin"), () -> app.queryForObject("select count(*) from outpatient_clinical.triage_vitals where news2_status = 'computed'", Long.class))).isZero();
    }

    @Test
    void notComputedForChildPregnancyMissingInputsOrScale2() {
        GATES_ON.add(T);
        var nurse = ctx(T, "triage_nurse");
        assertThat(record(nurse, patient(T, 9), RED_RR, OBS).vitals().news2().status()).isEqualTo("not_applicable");
        String adult = patient(T, 30);
        assertThat(record(nurse, adult, RED_RR, new News2Observations("A", false, null, null, "SCALE_1", "PREGNANT")).vitals().news2().status()).isEqualTo("not_applicable");
        assertThat(record(nurse, adult, RED_RR, new News2Observations("A", false, null, null, "SCALE_1", null)).vitals().news2().status()).isEqualTo("not_applicable");
        assertThat(record(nurse, adult, RED_RR, null).vitals().news2().status()).isEqualTo("not_requested");
        assertThat(record(nurse, adult, new VitalSigns(120.0, null, 70.0, null, 36.8, 98.0, null, null), OBS).vitals().news2().status()).isEqualTo("not_applicable");   // RR missing: never assumed
        var s2 = record(nurse, adult, RED_RR, new News2Observations("A", false, null, null, "SCALE_2", "NOT_PREGNANT")).vitals().news2();
        assertThat(s2.status()).isEqualTo("not_configured");
        assertThat(s2.score()).isNull();
    }

    @Test
    void observationsAreValidated() {
        assertThatThrownBy(() -> new News2Observations("X", false, null, null, "SCALE_1", "NOT_PREGNANT")).isInstanceOf(ClinicalValidationException.class);
        assertThat(new News2Observations("A", false, "venturi_mask", 4.0, "SCALE_1", "NOT_PREGNANT").o2Device()).isNull();   // room air: device/flow not stored
        assertThatThrownBy(() -> new News2Observations("A", true, null, -1.0, "SCALE_1", "NOT_PREGNANT")).isInstanceOf(ClinicalValidationException.class);
        assertThatThrownBy(() -> new News2Observations("A", true, null, null, "SCALE_3", "NOT_PREGNANT")).isInstanceOf(ClinicalValidationException.class);
        assertThatThrownBy(() -> record(ctx(T, "cashier"), "p", RED_RR, OBS)).isInstanceOf(OutpatientException.class);   // role first
    }

    /** Nurse audit (X1): the triage nurse reads the waiting queue and the vitals history and scores NEWS2, but the clinical POST /preconsults stays clinician-only (nurses save through /nursing/preconsults). */
    @Test
    void aTriageNurseReadsTheQueueAndHistoryAndScoresNews2ButNotTheClinicalSave() {
        GATES_ON.add(T);
        var nurse = ctx(T, "triage_nurse");
        String pid = patient(T, 52);
        var saved = record(nurse, pid, RED_RR, OBS);                                                            // the nursing route (NURSING_ROLES)
        assertThat(triage.queue(nurse, null, null, 200).items()).extracting(e -> e.preconsult().id()).contains(saved.preconsult().id());
        assertThat(triage.vitalsHistory(nurse, pid, null, 50).items()).extracting(h -> h.news2().score()).containsExactly(3);
        // the clinical save (POST /preconsults) is refused before anything is written
        assertThatThrownBy(() -> triage.record(nurse, new TriageService.TriageInput(pid, "Synthetic reason", List.of(), null, 1, Preconsult.DurationUnit.fromDb("days"), false, null, 2, RED_RR, OBS), UUID.randomUUID().toString()))
                .isInstanceOfSatisfying(OutpatientException.class, e -> assertThat(e.kind()).isEqualTo(OutpatientException.Kind.FORBIDDEN));
        assertThat(triage.vitalsHistory(nurse, pid, null, 50).items()).hasSize(1);
        // NEWS2 evaluation and the escalation levels (read); configuring them stays admin
        var eval = news2.evaluate(nurse, new News2Service.Input(52, 25.0, 98.0, "SCALE_1", false, 120.0, 70.0, 36.8, "A", "NOT_PREGNANT"));
        assertThat(eval.detail().score()).isEqualTo(3);
        assertThat(news2.levels(nurse)).isNotNull();
        assertThatThrownBy(() -> news2.putLevel(nurse, "HIGH", "Ward doctor", "Now (synthetic)", "SIGNED synthetic", false, 0)).isInstanceOf(RuntimeException.class);
        // encounters, follow-ups and the decision-support alerts (TriageService.READ_ROLES) are unchanged
        assertThat(TriageService.READ_ROLES).doesNotContain("triage_nurse");
        assertThat(TriageService.QUEUE_READ_ROLES).contains("clinician", "triage_nurse").doesNotContain("admin", "ward_nurse");   // feat/rbac-tightening: no admin; the queue is triage-only
        assertThat(TriageService.VITALS_READ_ROLES).contains("clinician", "triage_nurse", "ward_nurse").doesNotContain("admin");
        assertThat(TriageService.CLINICAL_WRITE_ROLES).containsExactly("clinician");
        assertThatThrownBy(() -> triage.queue(ctx(T, "cashier"), null, null, 10)).isInstanceOf(OutpatientException.class);
    }
}
