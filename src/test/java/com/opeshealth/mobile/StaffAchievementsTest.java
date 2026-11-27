package com.opeshealth.mobile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.diagnostics.infrastructure.achievements.DiagnosticsStaffWorkConfig;
import com.opeshealth.orders_medication.infrastructure.achievements.MedicationStaffWorkConfig;
import com.opeshealth.outpatient_clinical.infrastructure.achievements.OutpatientStaffWorkConfig;
import com.opeshealth.platform.api.FormRegisterProblemAdvice;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.achievements.StaffWorkSource;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.achievements.AchievementPortsConfig;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.revenue_cycle.infrastructure.achievements.RevenueStaffWorkConfig;
import com.opeshealth.workforce.api.achievements.MyAchievementsController;
import com.opeshealth.workforce.api.achievements.PublicAchievementVerificationController;
import com.opeshealth.workforce.application.achievements.AchievementService;
import com.opeshealth.workforce.application.achievements.AchievementService.MetricView;
import com.opeshealth.workforce.application.achievements.AchievementService.Summary;
import com.opeshealth.workforce.infrastructure.OutboxWorkforceEvents;
import com.opeshealth.workforce.infrastructure.achievements.JdbcAchievementRepository;
import com.opeshealth.workforce.infrastructure.achievements.WorkforceStaffWorkConfig;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * "My achievements" on real PostgreSQL as the NOBYPASSRLS app role: per-role counts from seeded (synthetic) records in five modules, self only (another
 * actor's and another tenant's records never count), period comparison, distinct patients, milestones; share snapshots (server-computed counts,
 * idempotency, owner-only revocation with If-Match), the public verification route (snapshot fields only, no patient data, rate limited), forced RLS,
 * role before body, flag gate, audit and outbox.
 */
class StaffAchievementsTest {
    private static final Instant NOW = Instant.parse("2026-11-20T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app, owner;
    private static AchievementService service;
    private static MockMvc mvc, pub;
    private static final List<String> AUDIT = new CopyOnWriteArrayList<>();
    private static int seq = 0;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(StaffAchievementsTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE ach_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_ac1','Synthetic Clinic One'),('ten_ac2','Synthetic Clinic Two'),('ten_ac3','Synthetic Clinic Three')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_ac1','api.mobile_practitioner',true),('ten_ac2','api.mobile_practitioner',true)");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        seed();
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("ach_login", "postgres"), "ach_login", "x");
        app = new JdbcTemplate(ds);
        RlsTenantScopedTransactions tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        List<StaffWorkSource> sources = List.of(OutpatientStaffWorkConfig.source(app), MedicationStaffWorkConfig.source(app), DiagnosticsStaffWorkConfig.source(app),
                RevenueStaffWorkConfig.source(app), WorkforceStaffWorkConfig.source(app));
        service = new AchievementService(tx, new JdbcAchievementRepository(app), sources, AchievementPortsConfig.organisationNames(app), new OutboxWorkforceEvents(app),
                new JdbcIdempotencyKeys(app), (ctx, f, action, id, details) -> AUDIT.add(action + "|" + id + "|" + ctx.actorId() + "|" + details), CLOCK,
                ZoneId.of("Africa/Douala"), "synthetic-test-secret-0123456789");
        mvc = MockMvcBuilders.standaloneSetup(new MyAchievementsController(service, new JdbcTenantFeatureFlags(tx, app))).setControllerAdvice(new FormRegisterProblemAdvice()).build();
        StaticListableBeanFactory bf = new StaticListableBeanFactory();
        bf.addBean("clock", CLOCK);
        pub = MockMvcBuilders.standaloneSetup(new PublicAchievementVerificationController(service, bf.getBeanProvider(Clock.class), 3, 0)).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    // ---- synthetic seed (owner connection, FK checks off; CHECK constraints of the seeded tables dropped in this throwaway database) ------------------

    private static final Instant THIS_MONTH = Instant.parse("2026-11-10T09:00:00Z");
    private static final Instant LAST_MONTH = Instant.parse("2026-10-15T09:00:00Z");
    private static final Instant LONG_AGO = Instant.parse("2025-03-01T09:00:00Z");

    private static void row(Connection c, String table, Map<String, Object> values) throws Exception {
        String[] parts = table.split("\\.");
        Map<String, Object> all = new LinkedHashMap<>();
        for (Map<String, Object> col : new JdbcTemplate(pg.getPostgresDatabase()).queryForList(
                "select column_name, data_type, character_maximum_length from information_schema.columns where table_schema = ? and table_name = ? and is_nullable = 'NO' and column_default is null",
                parts[0], parts[1])) {
            String name = (String) col.get("column_name"), type = (String) col.get("data_type");
            Integer len = (Integer) col.get("character_maximum_length");
            Object v = switch (type) {
                case "integer", "bigint", "smallint", "numeric" -> 1;
                case "boolean" -> false;
                case "timestamp with time zone" -> Timestamp.from(THIS_MONTH);
                case "date" -> java.sql.Date.valueOf("2026-11-10");
                case "jsonb", "json" -> "{}";
                default -> { String s = "s" + (++seq); yield len != null && s.length() > len ? s.substring(0, len) : s; }
            };
            all.put(name, v);
        }
        all.putAll(values);
        String cols = String.join(", ", all.keySet());
        String marks = all.keySet().stream().map(k -> {
            String t = new JdbcTemplate(pg.getPostgresDatabase()).queryForObject("select data_type from information_schema.columns where table_schema = ? and table_name = ? and column_name = ?",
                    String.class, parts[0], parts[1], k);
            return t != null && t.startsWith("json") ? "?::jsonb" : "?";
        }).collect(Collectors.joining(", "));
        try (PreparedStatement ps = c.prepareStatement("insert into " + table + " (" + cols + ") values (" + marks + ")")) {
            int i = 1;
            for (Object v : all.values()) ps.setObject(i++, v instanceof Instant in ? Timestamp.from(in) : v);
            ps.executeUpdate();
        }
    }

    private static Map<String, Object> m(Object... kv) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) out.put((String) kv[i], kv[i + 1]);
        return out;
    }

    private static void seed() throws Exception {
        List<String> tables = List.of("outpatient_clinical.triage_vitals", "outpatient_clinical.shift_handover", "outpatient_clinical.encounter", "outpatient_clinical.result_acknowledgement",
                "outpatient_clinical.appointment", "outpatient_clinical.referral", "outpatient_clinical.progress_note", "orders_medication.emar_administration", "orders_medication.rx_order",
                "orders_medication.rx_dispensing", "orders_medication.rx_verification_override", "diagnostics.lab_order", "diagnostics.radiology_study", "diagnostics.lab_result_version",
                "diagnostics.lab_critical_escalation", "revenue_cycle.payment", "revenue_cycle.payment_reconciliation", "workforce.payslip", "workforce.staff_employee");
        for (String t : tables) {
            String[] p = t.split("\\.");
            for (String con : owner.queryForList("select conname from pg_constraint c join pg_class r on r.oid = c.conrelid join pg_namespace n on n.oid = r.relnamespace "
                    + "where n.nspname = ? and r.relname = ? and c.contype = 'c'", String.class, p[0], p[1])) owner.execute("alter table " + t + " drop constraint \"" + con + "\"");
        }
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("SET session_replication_role = replica");
            String tv = "outpatient_clinical.triage_vitals";
            // u-nurse, ten_ac1, this month: 6 vitals sets for 5 patients (p1 twice)
            for (int i = 0; i < 6; i++) row(c, tv, m("tenant_id", "ten_ac1", "id", "tv" + i, "patient_id", "p" + Math.max(1, i), "recorded_by", "u-nurse", "recorded_at", THIS_MONTH.plusSeconds(i * 86400L),
                    "temperature_c", 37.0, "systolic_bp", i < 4 ? 120 : null, "diastolic_bp", i < 4 ? 80 : null, "spo2_percent", i < 3 ? 98 : null, "heart_rate", 80,
                    "news2_status", i < 2 ? "computed" : "not_requested"));
            row(c, tv, m("tenant_id", "ten_ac1", "id", "tv-last", "patient_id", "p9", "recorded_by", "u-nurse", "recorded_at", LAST_MONTH, "temperature_c", 36.5));
            for (int i = 0; i < 4; i++) row(c, tv, m("tenant_id", "ten_ac1", "id", "tv-other" + i, "patient_id", "p1", "recorded_by", "u-other", "recorded_at", THIS_MONTH, "temperature_c", 37.0));
            for (int i = 0; i < 5; i++) row(c, tv, m("tenant_id", "ten_ac2", "id", "tv-t2-" + i, "patient_id", "q" + i, "recorded_by", "u-nurse", "recorded_at", THIS_MONTH, "temperature_c", 37.0));
            for (int i = 0; i < 3; i++) row(c, "orders_medication.emar_administration", m("tenant_id", "ten_ac1", "id", "em" + i, "patient_id", "p2", "status", "given", "administered_by", "u-nurse", "administered_at", THIS_MONTH));
            row(c, "orders_medication.emar_administration", m("tenant_id", "ten_ac1", "id", "em-held", "patient_id", "p2", "status", "held", "administered_by", "u-nurse", "administered_at", THIS_MONTH));
            for (int i = 0; i < 2; i++) row(c, "outpatient_clinical.shift_handover", m("tenant_id", "ten_ac1", "id", "ho" + i, "patient_id", "p3", "written_by", "u-nurse", "written_at", THIS_MONTH));
            // u-doc
            for (int i = 0; i < 3; i++) row(c, "outpatient_clinical.encounter", m("tenant_id", "ten_ac1", "id", "en" + i, "patient_id", i < 2 ? "p1" : "p7", "clinician_actor_id", "u-doc", "created_at", THIS_MONTH));
            row(c, "outpatient_clinical.encounter", m("tenant_id", "ten_ac1", "id", "en-last", "patient_id", "p1", "clinician_actor_id", "u-doc", "created_at", LAST_MONTH));
            row(c, "orders_medication.rx_order", m("tenant_id", "ten_ac1", "id", "rx1", "patient_id", "p1", "origin", "native", "created_by", "u-doc", "created_at", THIS_MONTH, "verified_by", "u-pharm", "verified_at", THIS_MONTH));
            row(c, "orders_medication.rx_order", m("tenant_id", "ten_ac1", "id", "rx2", "patient_id", "p7", "origin", "native", "created_by", "u-doc", "created_at", THIS_MONTH, "verified_by", "u-pharm", "verified_at", THIS_MONTH));
            row(c, "orders_medication.rx_order", m("tenant_id", "ten_ac1", "id", "rx3", "patient_id", "p7", "origin", "legacy_import", "created_by", "u-doc", "created_at", THIS_MONTH));
            for (int i = 0; i < 2; i++) row(c, "diagnostics.lab_order", m("tenant_id", "ten_ac1", "id", "lo" + i, "patient_id", "p1", "requested_by_actor", "u-doc", "requested_at", THIS_MONTH,
                    "performed_by_actor", "u-lab", "verified_by_actor", i == 0 ? "u-lab" : "u-lab2", "completed_at", THIS_MONTH));
            row(c, "diagnostics.radiology_study", m("tenant_id", "ten_ac1", "id", "rs1", "patient_id", "p1", "ordered_by_actor", "u-doc", "ordered_at", THIS_MONTH, "completed_by_actor", "u-rad",
                    "completed_at", THIS_MONTH, "signed_by_actor", "u-rad", "signed_at", THIS_MONTH));
            row(c, "outpatient_clinical.result_acknowledgement", m("tenant_id", "ten_ac1", "id", "ra1", "patient_id", "p1", "acknowledged_by", "u-doc", "acknowledged_at", THIS_MONTH));
            row(c, "outpatient_clinical.referral", m("tenant_id", "ten_ac1", "id", "rf1", "patient_id", "p7", "requested_by", "u-doc", "created_at", THIS_MONTH));
            row(c, "outpatient_clinical.progress_note", m("tenant_id", "ten_ac1", "id", "pn1", "patient_id", "p1", "author", "u-doc", "status", "signed", "signed_at", THIS_MONTH));
            row(c, "outpatient_clinical.progress_note", m("tenant_id", "ten_ac1", "id", "pn2", "patient_id", "p1", "author", "u-doc", "status", "draft"));
            row(c, "outpatient_clinical.appointment", m("tenant_id", "ten_ac1", "id", "ap1", "patient_id", "p7", "created_by", "u-doc", "created_at", THIS_MONTH));
            // u-lab
            for (int i = 0; i < 2; i++) row(c, "diagnostics.lab_result_version", m("tenant_id", "ten_ac1", "lab_order_id", "lo" + i, "version_no", 1, "signed_by_actor", "u-lab", "signed_at", THIS_MONTH));
            row(c, "diagnostics.lab_critical_escalation", m("tenant_id", "ten_ac1", "id", "ce1", "lab_order_id", "lo0", "recorded_by_actor", "u-lab", "recorded_at", THIS_MONTH));
            // u-pharm
            for (int i = 0; i < 3; i++) row(c, "orders_medication.rx_dispensing", m("tenant_id", "ten_ac1", "id", "ds" + i, "kind", "dispense", "actor", "u-pharm", "occurred_at", THIS_MONTH));
            row(c, "orders_medication.rx_dispensing", m("tenant_id", "ten_ac1", "id", "ds-ret", "kind", "return", "actor", "u-pharm", "occurred_at", THIS_MONTH));
            row(c, "orders_medication.rx_verification_override", m("tenant_id", "ten_ac1", "id", "ov1", "actor", "u-pharm", "occurred_at", THIS_MONTH));
            // back office
            for (int i = 0; i < 4; i++) row(c, "revenue_cycle.payment", m("tenant_id", "ten_ac1", "id", "pay" + i, "recorded_by_actor", "u-cash", "paid_at", THIS_MONTH));
            for (int i = 0; i < 2; i++) row(c, "revenue_cycle.payment_reconciliation", m("tenant_id", "ten_ac1", "payment_id", "pay" + i, "reconciled_by", "u-acct", "reconciled_at", THIS_MONTH));
            for (int i = 0; i < 3; i++) row(c, "workforce.payslip", m("tenant_id", "ten_ac1", "id", "ps" + i, "generated_by_actor", "u-hr", "generated_at", THIS_MONTH,
                    "approved_by_actor", i == 0 ? "u-acct" : null, "approved_at", i == 0 ? THIS_MONTH : null));
            // u-star: 12 distinct patients this month (crosses the 10-patients milestone), 3 long ago
            for (int i = 0; i < 12; i++) row(c, tv, m("tenant_id", "ten_ac1", "id", "st" + i, "patient_id", "sp" + i, "recorded_by", "u-star", "recorded_at", THIS_MONTH));
            for (int i = 0; i < 3; i++) row(c, tv, m("tenant_id", "ten_ac1", "id", "st-old" + i, "patient_id", "sp" + i, "recorded_by", "u-star", "recorded_at", LONG_AGO));
            // the nurse's staff record, linked to her login
            row(c, "workforce.staff_employee", m("tenant_id", "ten_ac1", "id", "emp-n", "full_name", "Synthetic Nurse Ada", "role", "Triage Nurse", "department", "Clinical OPD", "employee_number", "EMP-0042"));
            row(c, "workforce.employee_login_link", m("tenant_id", "ten_ac1", "employee_id", "emp-n", "subject_id", "u-nurse"));
        }
    }

    // ---- helpers ----------------------------------------------------------------------------------------------------------------------

    private static TenantContext ctx(String tenant, String actor, String... roles) { return new TenantContext(tenant, Set.of("*"), actor, Set.of(roles), false); }

    private static Map<String, Long> counts(Summary s) { return s.metrics().stream().collect(Collectors.toMap(MetricView::key, MetricView::count)); }

    private static JsonNode body(org.springframework.test.web.servlet.ResultActions r) throws Exception { return JSON.readTree(r.andReturn().getResponse().getContentAsString()); }

    // ---- tests ------------------------------------------------------------------------------------------------------------------------

    @Test
    void triageNurseCountsHerOwnRecordedWorkOnly() {
        Summary s = service.summary(ctx("ten_ac1", "u-nurse", "triage_nurse"), "month");
        Map<String, Long> c = counts(s);
        assertThat(s.roles()).containsExactly("triage_nurse");
        assertThat(c).containsEntry("triage.vitals_sets", 6L).containsEntry("triage.patients_triaged", 5L).containsEntry("vitals.temperature", 6L)
                .containsEntry("vitals.blood_pressure", 4L).containsEntry("vitals.spo2", 3L).containsEntry("vitals.pulse", 6L).containsEntry("vitals.news2", 2L)
                .containsEntry("emar.doses_given", 3L).containsEntry("handover.written", 2L);
        assertThat(c).doesNotContainKeys("consult.encounters", "payments.recorded", "lab.results_verified");   // other roles' groups are not shown
        assertThat(s.metrics().stream().filter(m -> m.key().equals("triage.vitals_sets")).findFirst().orElseThrow().previousCount()).isEqualTo(1);
        assertThat(s.distinctPatients()).isEqualTo(5);   // p1..p5 (vitals) + p2 (eMAR) + p3 (handover)
        assertThat(s.previousDistinctPatients()).isEqualTo(1);
        assertThat(s.tasks()).isEqualTo(6 + 3 + 2);   // details (temperature, BP...) are not double counted
        assertThat(s.staff().displayName()).isEqualTo("Synthetic Nurse Ada");
        assertThat(s.period().from()).isEqualTo(Instant.parse("2026-10-31T23:00:00Z"));   // 1 November, Africa/Douala
        assertThat(s.thankYou().en()).contains("Synthetic Nurse Ada").doesNotContainIgnoringCase("patient");
        assertThat(s.thankYou().fr()).startsWith("Merci");
    }

    @Test
    void eachRoleGetsItsMetricsFromItsOwnDataSource() {
        Map<String, Long> doc = counts(service.summary(ctx("ten_ac1", "u-doc", "clinician"), "month"));
        assertThat(doc).containsEntry("consult.encounters", 3L).containsEntry("consult.patients_seen", 2L).containsEntry("rx.prescriptions_written", 2L)
                .containsEntry("lab.orders_placed", 2L).containsEntry("imaging.orders_placed", 1L).containsEntry("results.acknowledged", 1L).containsEntry("referrals.made", 1L)
                .containsEntry("notes.signed", 1L).containsEntry("appointments.booked", 1L).containsEntry("handover.written", 0L);
        assertThat(counts(service.summary(ctx("ten_ac1", "u-lab", "lab_technician"), "month"))).containsEntry("lab.results_performed", 2L).containsEntry("lab.results_verified", 1L)
                .containsEntry("lab.results_released", 2L).containsEntry("lab.critical_communicated", 1L);
        assertThat(counts(service.summary(ctx("ten_ac1", "u-pharm", "pharmacist"), "month"))).containsEntry("rx.verified", 2L).containsEntry("rx.dispensed", 3L).containsEntry("rx.interventions", 1L);
        assertThat(counts(service.summary(ctx("ten_ac1", "u-rad", "radiographer"), "month"))).containsEntry("imaging.studies_completed", 1L).containsEntry("imaging.reports_signed", 1L);
        assertThat(counts(service.summary(ctx("ten_ac1", "u-cash", "cashier"), "month"))).containsOnlyKeys("payments.recorded").containsEntry("payments.recorded", 4L);
        assertThat(counts(service.summary(ctx("ten_ac1", "u-acct", "accountant"), "month"))).containsEntry("payments.reconciled", 2L).containsEntry("payslips.approved", 1L);
        assertThat(counts(service.summary(ctx("ten_ac1", "u-hr", "hr_payroll"), "month"))).containsEntry("payslips.prepared", 3L);
        Summary admin = service.summary(ctx("ten_ac1", "u-admin", "admin"), "week");
        assertThat(admin.roles()).hasSize(9);   // feat/rbac-tightening: + ward_nurse
        assertThat(admin.metrics()).allMatch(m -> m.count() == 0 && m.source().matches("[a-z_]+\\.[a-z_]+\\.[a-z_]+"));
    }

    @Test
    void periodsAndMilestones() {
        TenantContext star = ctx("ten_ac1", "u-star", "triage_nurse");
        assertThat(service.summary(star, "week").distinctPatients()).isZero();   // week of 16 November; the records are on 10 November
        Summary month = service.summary(star, "month");
        assertThat(month.distinctPatients()).isEqualTo(12);
        assertThat(month.milestones()).anySatisfy(m -> {
            assertThat(m.kind()).isEqualTo("patients");
            assertThat(m.threshold()).isEqualTo(10);
            assertThat(m.reachedInPeriod()).isTrue();   // 3 patients before November, 12 after
            assertThat(m.message().en()).contains("10 patients").contains("Medicabria");
            assertThat(m.message().fr()).contains("10 patients");
        });
        Summary year = service.summary(star, "year");
        assertThat(year.distinctPatients()).isEqualTo(12);
        assertThat(year.previousDistinctPatients()).isEqualTo(3);
        assertThat(service.summary(ctx("ten_ac1", "u-nurse", "triage_nurse"), "quarter").period().from()).isEqualTo(Instant.parse("2026-09-30T23:00:00Z"));
    }

    @Test
    void selfOnlyRoleBeforeBodyAndFlag() throws Exception {
        TenantContextHolder.set(ctx("ten_ac1", "u-nurse", "triage_nurse"));
        // an actor/staff parameter does not exist; anything a client adds is ignored, the caller's own counts come back
        mvc.perform(get("/api/v1/workforce/my-achievements").param("period", "month").param("actorId", "u-other").param("staffId", "u-other"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.metrics[?(@.key=='triage.vitals_sets')].count").value(6));
        mvc.perform(get("/api/v1/workforce/my-achievements").param("period", "decade")).andExpect(status().isBadRequest());
        for (String role : List.of("patient", "research_officer", "fhir_partner", "saas_admin")) {
            TenantContextHolder.set(ctx("ten_ac1", "u-x", role));
            mvc.perform(get("/api/v1/workforce/my-achievements")).andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/workforce/my-achievements/shares").contentType(MediaType.APPLICATION_JSON).content("not json")).andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/workforce/my-achievements/shares/x/revocation")).andExpect(status().isForbidden());   // role before If-Match
        }
        TenantContextHolder.set(ctx("ten_ac3", "u-nurse", "triage_nurse"));
        mvc.perform(get("/api/v1/workforce/my-achievements")).andExpect(status().isNotFound());   // flag OFF
    }

    @Test
    void shareSnapshotVerificationAndRevocation() throws Exception {
        TenantContextHolder.set(ctx("ten_ac1", "u-nurse", "triage_nurse"));
        String req = "{\"period\":\"month\",\"metricKeys\":[\"triage.vitals_sets\",\"vitals.temperature\",\"patients.distinct\"],\"includeStaffNumber\":true,\"includeOrganisation\":true}";
        JsonNode share = body(mvc.perform(post("/api/v1/workforce/my-achievements/shares").header("Idempotency-Key", "ach-1").contentType(MediaType.APPLICATION_JSON).content(req))
                .andExpect(status().isCreated()));
        String id = share.get("id").asString(), code = share.get("code").asString();
        assertThat(share.get("verificationUrl").asString()).isEqualTo("https://medicabria.com/verify/achievement/" + code);
        assertThat(share.get("metrics").toString()).contains("\"count\":6").contains("patients.distinct");
        assertThat(share.get("staffNumber").asString()).isEqualTo("EMP-0042");
        assertThat(share.get("organisationName").asString()).isEqualTo("Synthetic Clinic One");
        // replay -> the same snapshot; same key with another body -> 409
        assertThat(body(mvc.perform(post("/api/v1/workforce/my-achievements/shares").header("Idempotency-Key", "ach-1").contentType(MediaType.APPLICATION_JSON).content(req))
                .andExpect(status().isCreated())).get("id").asString()).isEqualTo(id);
        mvc.perform(post("/api/v1/workforce/my-achievements/shares").header("Idempotency-Key", "ach-1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"period\":\"week\",\"metricKeys\":[\"triage.vitals_sets\"]}")).andExpect(status().isConflict());
        // validation: counts come from the server; unknown/foreign metrics, too many, missing key
        mvc.perform(post("/api/v1/workforce/my-achievements/shares").header("Idempotency-Key", "ach-2").contentType(MediaType.APPLICATION_JSON)
                .content("{\"period\":\"month\",\"metricKeys\":[\"payments.recorded\"]}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/workforce/my-achievements/shares").header("Idempotency-Key", "ach-3").contentType(MediaType.APPLICATION_JSON)
                .content("{\"period\":\"month\",\"metricKeys\":[\"a\",\"b\",\"c\",\"d\",\"e\",\"f\",\"g\"]}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/workforce/my-achievements/shares").contentType(MediaType.APPLICATION_JSON).content(req)).andExpect(status().isBadRequest());
        assertThat(AUDIT).anyMatch(a -> a.startsWith("GENERATE_DOCUMENT|" + id + "|u-nurse|Achievement share card created"));
        assertThat(owner.queryForObject("select count(*) from platform.outbox_events where aggregate_id = ? and event_type = 'workforce.achievement_share.created'", Integer.class, id)).isEqualTo(1);
        assertThat(owner.queryForObject("select payload::text from platform.outbox_events where aggregate_id = ?", String.class, id)).doesNotContain("p1").doesNotContain("Ada");

        // public verification: snapshot fields only, never patient data or internal ids
        String v = pub.perform(get("/api/v1/public/achievements/verify/" + code)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode vb = JSON.readTree(v);
        assertThat(vb.get("status").asString()).isEqualTo("valid");
        assertThat(vb.get("displayName").asString()).isEqualTo("Synthetic Nurse Ada");
        assertThat(vb.get("message").get("fr").asString()).isNotBlank();
        List<String> fields = new ArrayList<>();
        vb.propertyNames().forEach(fields::add);
        assertThat(fields).containsExactlyInAnyOrder("status", "displayName", "nameVerified", "roleLabel", "department", "staffNumber", "organisationName", "period", "periodFrom",
                "periodTo", "zone", "metrics", "message", "issuedAt");
        assertThat(v).doesNotContain("\"p1\"").doesNotContain("p2").doesNotContain("u-nurse").doesNotContain("ten_ac1").doesNotContain(id).doesNotContainIgnoringCase("patientId");

        // other people cannot see or revoke it (404 like a missing one); the owner revokes with If-Match, once
        TenantContextHolder.set(ctx("ten_ac1", "u-other", "triage_nurse"));
        mvc.perform(post("/api/v1/workforce/my-achievements/shares/" + id + "/revocation").header("If-Match", "1")).andExpect(status().isNotFound());
        assertThat(body(mvc.perform(get("/api/v1/workforce/my-achievements/shares")).andExpect(status().isOk())).get("items")).isEmpty();
        TenantContextHolder.set(ctx("ten_ac2", "u-nurse", "triage_nurse"));   // same login id, other tenant
        mvc.perform(post("/api/v1/workforce/my-achievements/shares/" + id + "/revocation").header("If-Match", "1")).andExpect(status().isNotFound());
        TenantContextHolder.set(ctx("ten_ac1", "u-nurse", "triage_nurse"));
        mvc.perform(post("/api/v1/workforce/my-achievements/shares/" + id + "/revocation")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/workforce/my-achievements/shares/" + id + "/revocation").header("If-Match", "7")).andExpect(status().isPreconditionFailed());
        mvc.perform(post("/api/v1/workforce/my-achievements/shares/" + id + "/revocation").header("If-Match", "1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("revoked")).andExpect(jsonPath("$.version").value(2));
        mvc.perform(post("/api/v1/workforce/my-achievements/shares/" + id + "/revocation").header("If-Match", "2")).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/workforce/my-achievements/shares")).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].status").value("revoked"));
        assertThat(AUDIT).anyMatch(a -> a.equals("GENERATE_DOCUMENT|" + id + "|u-nurse|Achievement share card revoked"));
        JsonNode revoked = JSON.readTree(pub.perform(get("/api/v1/public/achievements/verify/" + code)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(revoked.get("status").asString()).isEqualTo("revoked");
        assertThat(revoked.get("displayName").isNull()).isTrue();
        // a revoked snapshot is final, even for the database owner path
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> owner.update("update workforce.achievement_share set display_name = 'x' where id = ?", id)).hasMessageContaining("final");
    }

    @Test
    void forgedAndUnknownCodesLookTheSameAndTheRouteIsRateLimited() throws Exception {
        StaticListableBeanFactory bf = new StaticListableBeanFactory();
        bf.addBean("clock", CLOCK);
        MockMvc limited = MockMvcBuilders.standaloneSetup(new PublicAchievementVerificationController(service, bf.getBeanProvider(Clock.class), 2, 0)).build();
        limited.perform(get("/api/v1/public/achievements/verify/AAAAAAAAAAAAAAAAAAAA")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("unknown"))
                .andExpect(jsonPath("$.displayName").doesNotExist());
        limited.perform(get("/api/v1/public/achievements/verify/not-a-code")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("unknown"));
        limited.perform(get("/api/v1/public/achievements/verify/x")).andExpect(status().isTooManyRequests()).andExpect(header().exists("Retry-After"));
    }

    @Test
    void sharesAreUnderForcedRlsAndTheVerifierSeesOneCodeOnly() {
        TenantContext nurse = ctx("ten_ac1", "u-nurse", "triage_nurse");
        var share = service.createShare(nurse, new AchievementService.ShareInput("week", List.of("triage.vitals_sets"), false, false, null), "ach-rls");
        assertThat(share.staffNumber()).isNull();
        assertThat(share.organisationName()).isNull();
        // the app role sees nothing without a tenant, and nothing of ten_ac1 as ten_ac2
        assertThat(app.queryForObject("select count(*) from workforce.achievement_share", Integer.class)).isZero();
        assertThat(service.shares(ctx("ten_ac2", "u-nurse", "triage_nurse"))).isEmpty();
        assertThat(owner.queryForObject("select relforcerowsecurity from pg_class where oid = 'workforce.achievement_share'::regclass", Boolean.class)).isTrue();
        // the verifier function answers exactly one code, never a wildcard
        assertThat(app.queryForObject("select count(*) from workforce.verify_achievement_share(?)", Integer.class, share.code())).isEqualTo(1);
        assertThat(app.queryForObject("select count(*) from workforce.verify_achievement_share(?)", Integer.class, "%")).isZero();
        assertThat(app.queryForObject("select count(*) from workforce.verify_achievement_share(?)", Integer.class, "")).isZero();
        assertThat(owner.queryForObject("select rolbypassrls or rolsuper or rolcanlogin from pg_roles where rolname = 'opes_achievement_verifier'", Boolean.class)).isFalse();
        // a name is required when no staff record is linked to the login
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.createShare(ctx("ten_ac1", "u-doc", "clinician"),
                new AchievementService.ShareInput("month", List.of("consult.encounters"), false, false, null), "ach-noname")).hasMessageContaining("displayName");
        var named = service.createShare(ctx("ten_ac1", "u-doc", "clinician"), new AchievementService.ShareInput("month", List.of("consult.encounters"), true, false, "Dr Synthetic"), "ach-named");
        assertThat(named.nameVerified()).isFalse();
        assertThat(named.staffNumber()).isNull();
    }
}
