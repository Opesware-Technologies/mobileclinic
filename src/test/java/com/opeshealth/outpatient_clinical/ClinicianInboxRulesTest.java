package com.opeshealth.outpatient_clinical;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.outpatient_clinical.api.inbox.ClinicianInboxTasksController;
import com.opeshealth.outpatient_clinical.application.inbox.InboxRepository;
import com.opeshealth.outpatient_clinical.application.inbox.InboxService;
import com.opeshealth.outpatient_clinical.application.inbox.InboxRuleService;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxRule.AssigneeMode;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask.*;
import com.opeshealth.outpatient_clinical.infrastructure.OutboxOutpatientEvents;
import com.opeshealth.outpatient_clinical.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.outpatient_clinical.infrastructure.inbox.JdbcInboxRepository;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.api.FormRegisterProblemAdvice;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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

/** Module 6 inbox task-creation rules on real PostgreSQL as the NOBYPASSRLS app role: RLS read/write isolation, idempotency, roles, workflow, flag gate. */
class ClinicianInboxRulesTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static InboxService inbox;
    private static MockMvc mvc;
    private static InboxRuleService rules;
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ClinicianInboxRulesTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE ir_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_ir1','I1'),('ten_ir2','I2'),('ten_ir3','I3'),('ten_ir4','I4')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_ir1','api.clinician_inbox',true),('ten_ir2','api.clinician_inbox',true),('ten_ir4','api.clinician_inbox',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("ir_login", "postgres"), "ir_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        var idem = new JdbcIdempotencyKeys(app);
        inbox = new InboxService(tx, new JdbcInboxRepository(app), new PatientAccessPatientDirectory(patients), new OutboxOutpatientEvents(app), idem, CLOCK);
        rules = new InboxRuleService(tx, new com.opeshealth.outpatient_clinical.infrastructure.inbox.JdbcInboxRuleRepository(app), new JdbcInboxRepository(app), new PatientAccessPatientDirectory(patients), new OutboxOutpatientEvents(app), CLOCK);
        mvc = MockMvcBuilders.standaloneSetup(new com.opeshealth.outpatient_clinical.api.inbox.ClinicianInboxRulesController(rules, flags))
                .setControllerAdvice(new FormRegisterProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role + "-" + tenant, Set.of(role), false); }

    private static Patient patient(String tenant) {
        return patients.register(ctx(tenant, "admin", "f1"), "f1", new Patient(null, null, null, null, "Synthetic Inbox Patient", 40, Patient.Gender.FEMALE, "+237600000011", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }


    private static InboxService.CreateInput in(String patientId, String code) {
        return new InboxService.CreateInput(patientId, TaskType.RESULT_SIGN_OFF, Priority.CRITICAL, "u-clinician-ten_ir1", code, "Synthetic result to sign", "Resultat synthetique a signer");
    }

    private static InboxRuleService.RuleInput fixed() { return new InboxRuleService.RuleInput(TaskType.RESULT_SIGN_OFF, Priority.HIGH, AssigneeMode.FIXED, "u-clinician-ten_ir1", "Synthetic rule en", "Synthetic rule fr", true); }

    @Test
    void emptyByDefaultRulesNeedAdminAndIfMatchAndTriggersAreIdempotent() {
        var admin = ctx("ten_ir1", "admin", "f1");
        var doc = ctx("ten_ir1", "clinician", "f1");
        var p = patient("ten_ir1");
        assertThat(rules.list(admin)).isEmpty();
        assertThat(fail(() -> rules.list(doc))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> rules.put(doc, "lab.critical", null, fixed()))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> rules.trigger(doc, "lab.critical", new InboxRuleService.TriggerInput(p.id(), "s1", null)))).isEqualTo(Kind.NOT_FOUND);   // no rule, no task
        assertThat(fail(() -> rules.put(admin, "Bad Code", null, fixed()))).isEqualTo(Kind.INVALID);
        var r = rules.put(admin, "lab.critical", null, fixed());
        assertThat(r.version()).isEqualTo(1);
        assertThat(fail(() -> rules.put(admin, "lab.critical", null, fixed()))).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(fail(() -> rules.put(admin, "lab.critical", 9L, fixed()))).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(rules.put(admin, "lab.critical", 1L, fixed()).version()).isEqualTo(2);
        var a = rules.trigger(doc, "lab.critical", new InboxRuleService.TriggerInput(p.id(), "s1", null));
        assertThat(a.created()).isTrue();
        assertThat(a.task().assignedClinician()).isEqualTo("u-clinician-ten_ir1");
        var b = rules.trigger(doc, "lab.critical", new InboxRuleService.TriggerInput(p.id(), "s1", null));
        assertThat(b.created()).isFalse();
        assertThat(b.task().id()).isEqualTo(a.task().id());
        assertThat(fail(() -> rules.trigger(ctx("ten_ir1", "clinician", "f2"), "lab.critical", new InboxRuleService.TriggerInput(p.id(), "s1", null)))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        rules.put(admin, "lab.critical", 2L, new InboxRuleService.RuleInput(TaskType.RESULT_SIGN_OFF, Priority.HIGH, AssigneeMode.SUPPLIED, null, "e", "f", false));
        assertThat(fail(() -> rules.trigger(doc, "lab.critical", new InboxRuleService.TriggerInput(p.id(), "s2", null)))).isEqualTo(Kind.NOT_FOUND);   // inactive rule creates nothing
    }

    @Test
    void rlsIsolatesRulesAndTheHttpGateIsFlagThenRoleThenBody() throws Exception {
        var admin = ctx("ten_ir4", "admin", "f1");
        rules.put(admin, "rls.event", null, fixed());
        assertThat(rules.list(ctx("ten_ir2", "admin", "*"))).isEmpty();
        assertThatThrownBy(() -> tx.execute(ctx("ten_ir2", "admin", "*"), () -> app.update("insert into outpatient_clinical.clinician_inbox_rule (tenant_id, event_type, task_type, priority, assignee_mode, assignee, summary_en, summary_fr, active, updated_by, updated_at) values ('ten_ir1','x.y','verbal_order','high','fixed','a','e','f',true,'a',now())"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(admin, () -> app.update("delete from outpatient_clinical.clinician_inbox_rule"))).isInstanceOf(Exception.class);
        String base = "/api/v1/outpatient-clinical/clinician-inbox-rules";
        TenantContextHolder.set(ctx("ten_ir3", "admin", "*"));
        mvc.perform(get(base)).andExpect(status().isNotFound());
        TenantContextHolder.set(ctx("ten_ir4", "clinician", "*"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(base + "/a.b").contentType(MediaType.APPLICATION_JSON).content("{\"taskType\":42}")).andExpect(status().isForbidden());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(base + "/a.b").contentType(MediaType.APPLICATION_JSON).content("{not json")).andExpect(status().isForbidden());   // role refused before the body is parsed
        TenantContextHolder.set(ctx("ten_ir4", "cashier", "*"));
        mvc.perform(post(base + "/a.b/trigger").contentType(MediaType.APPLICATION_JSON).content("{not json")).andExpect(status().isForbidden());
        TenantContextHolder.set(ctx("ten_ir4", "admin", "*"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(base + "/a.b").contentType(MediaType.APPLICATION_JSON).content("{\"taskType\":\"nope\"}")).andExpect(status().isBadRequest());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(base + "/a.b").contentType(MediaType.APPLICATION_JSON)
                .content("{\"taskType\":\"verbal_order\",\"priority\":\"high\",\"assigneeMode\":\"fixed\",\"assignee\":\"u\",\"summaryEn\":\"e\",\"summaryFr\":\"f\"}")).andExpect(status().isOk());
    }
}
