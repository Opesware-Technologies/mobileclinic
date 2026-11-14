package com.opeshealth.governance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.governance.api.ChangeRequestsController;
import com.opeshealth.governance.api.FormSubmissionsController;
import com.opeshealth.governance.api.FormsController;
import com.opeshealth.governance.api.GovernanceProblemAdvice;
import com.opeshealth.governance.api.TerminologyController;
import com.opeshealth.governance.api.WorkflowRulesController;
import com.opeshealth.governance.application.FormService;
import com.opeshealth.governance.application.GovernanceException;
import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.governance.application.GovernanceService;
import com.opeshealth.governance.domain.Forms.*;
import com.opeshealth.governance.domain.Governance.*;
import com.opeshealth.governance.infrastructure.JdbcGovernanceRepository;
import com.opeshealth.governance.infrastructure.OutboxGovernanceEvents;
import com.opeshealth.governance.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDate;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Programme enrolments and advisories on real PostgreSQL as the NOBYPASSRLS app role: services (RLS read+write, roles, idempotency, confidentiality) and the HTTP layer. */
class GovernanceServiceTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static FormService forms;
    private static GovernanceService gov;
        private static MockMvc mvc;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(GovernanceServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE gv_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_g' || g, 'G' || g FROM generate_series(1, 10) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_g9','api.governance',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("gv_login", "postgres"), "gv_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        var idem = new JdbcIdempotencyKeys(app);
        var repo = new JdbcGovernanceRepository(app);
        var events = new OutboxGovernanceEvents(app);
        forms = new FormService(tx, repo, new PatientAccessPatientDirectory(patients), events, idem, CLOCK);
        gov = new GovernanceService(tx, repo, events, idem, CLOCK);
        mvc = MockMvcBuilders.standaloneSetup(new FormsController(forms, flags), new FormSubmissionsController(forms, flags), new TerminologyController(gov, flags), new WorkflowRulesController(gov, flags), new ChangeRequestsController(gov, flags))
                .setControllerAdvice(new GovernanceProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String actor, String... fac) { return new TenantContext(tenant, Set.of(fac), actor, Set.of(role), false); }
    private static TenantContext admin(String tenant) { return ctx(tenant, "admin", "u-admin", "f1"); }
    private static void as(String tenant, String role, String... fac) { TenantContextHolder.set(new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false)); }

    private static Patient patient(String tenant) {
        return patients.register(admin(tenant), "f1", new Patient(null, null, null, null, "Form Patient", 29, Patient.Gender.FEMALE, "+237600000120", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    private static Field field(String key, FieldType type, boolean required, List<String> options) { return new Field("i-" + key, key, key + " en", key + " fr", type, required, options, null, null, null); }

    private static FormService.FormInput formInput(String code, String note, Field... extra) {
        List<Field> fs = new ArrayList<>(List.of(field("name", FieldType.TEXT, true, null), field("age", FieldType.NUMBER, false, null)));
        fs.addAll(List.of(extra));
        return new FormService.FormInput(code, "sec-1", 7, "Title " + code, "Titre " + code, fs, note);
    }

    private static int count(TenantContext c, String sql) { return tx.execute(c, () -> app.queryForObject(sql, Integer.class)); }

    private static GovernanceException fail(Runnable r) {
        try { r.run(); } catch (GovernanceException e) { return e; }
        throw new AssertionError("expected GovernanceException");
    }

    private static ResultActions send(String url, String body, String key) throws Exception {
        var r = post(url).contentType(MediaType.APPLICATION_JSON).content(body);
        if (key != null) r.header("Idempotency-Key", key);
        return mvc.perform(r);
    }

    private static JsonNode body(ResultActions a) throws Exception { return JSON.readTree(a.andReturn().getResponse().getContentAsString()); }

    @Test
    void revisingAFormKeepsEveryVersionAndSubmissionsStayLockedToTheirOwn() {
        var a = admin("ten_g1");
        var clin = ctx("ten_g1", "clinician", "u-clin", "f1");
        var p = patient("ten_g1");
        var v1 = forms.create(a, formInput("FRM-A", null), "k1");
        assertThat(v1.template().currentVersion()).isEqualTo(1);
        assertThat(v1.current().changelogNote()).isEqualTo("Initial v1.0 schema publication.");
        assertThat(forms.create(a, formInput("FRM-A", null), "k1").template().id()).isEqualTo(v1.template().id());                         // idempotent
        assertThat(fail(() -> forms.create(a, formInput("FRM-A", "again"), "k2")).kind()).isEqualTo(Kind.INVALID);                      // duplicate code
        var s1 = forms.submit(clin, v1.template().id(), p.id(), Map.of("name", "Ada", "age", 30), "s1");
        assertThat(s1.lockedVersion()).isEqualTo(1);
        assertThat(s1.lockedVersionLabel()).isEqualTo("v1.0");
        assertThat(s1.verificationHash()).matches("SHA256-[0-9A-F]{64}");
        var v2 = forms.revise(a, v1.template().id(), formInput("FRM-A", "added ASA", field("asa", FieldType.SELECT, true, List.of("ASA I", "ASA II"))));
        assertThat(v2.template().currentVersion()).isEqualTo(2);
        assertThat(v2.current().versionLabel()).isEqualTo("v2.0");
        assertThat(forms.versions(a, v1.template().id())).hasSize(2).extracting(Version::version).containsExactly(1, 2);
        assertThat(forms.versions(a, v1.template().id()).get(0).fields()).hasSize(2);                                                      // v1 structure is still intact
        assertThat(forms.getSubmission(clin, s1.id()).lockedVersion()).isEqualTo(1);                                                       // old submission unchanged
        assertThat(fail(() -> forms.submit(clin, v1.template().id(), p.id(), Map.of("name", "Bo"), "s2")).kind()).isEqualTo(Kind.INVALID);   // v2 requires asa
        var s3 = forms.submit(clin, v1.template().id(), p.id(), Map.of("name", "Bo", "asa", "ASA I"), "s3");
        assertThat(s3.lockedVersion()).isEqualTo(2);
        assertThat(forms.submissions(a, v1.template().id(), p.id(), null, 10).items()).hasSize(2);
        assertThat(forms.submit(clin, v1.template().id(), p.id(), Map.of("name", "Bo", "asa", "ASA I"), "s3").id()).isEqualTo(s3.id());   // idempotent
        assertThat(count(a, "select count(*) from governance.form_submission")).isEqualTo(2);
    }

    @Test
    void submissionsAreValidatedSealedAndImmutable() {
        var a = admin("ten_g2");
        var clin = ctx("ten_g2", "clinician", "u-clin", "f1");
        var p = patient("ten_g2");
        var f = forms.create(a, formInput("FRM-B", null), "k");
        assertThat(fail(() -> forms.submit(clin, f.template().id(), p.id(), Map.of("age", 3), "a")).kind()).isEqualTo(Kind.INVALID);                // name required
        assertThat(fail(() -> forms.submit(clin, f.template().id(), p.id(), Map.of("name", "x", "nope", 1), "b")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> forms.submit(clin, f.template().id(), "ghost", Map.of("name", "x"), "c")).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> forms.submit(clin, "ghost", p.id(), Map.of("name", "x"), "d")).kind()).isEqualTo(Kind.NOT_FOUND);
        var s = forms.submit(clin, f.template().id(), p.id(), Map.of("name", "x"), "e");
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update governance.form_submission set values_json = '{}'::jsonb"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update governance.form_template_version set title_en = 'x'"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("delete from governance.form_submission"))).isInstanceOf(Exception.class);
        assertThat(forms.getSubmission(a, s.id()).verificationHash()).isEqualTo(s.verificationHash());
    }

    @Test
    void terminologyConceptsAreUniquePerSystemSearchableAndKeepMappings() {
        var a = admin("ten_g3");
        var in = new GovernanceService.ConceptInput(Domain.DIAGNOSIS, "B50.9", CodeSystem.ICD_10, "Plasmodium falciparum malaria", "Paludisme a Plasmodium falciparum", "Infectious",
                List.of(new Mapping(CodeSystem.SNOMED_CT, "62676009", "Malaria", Equivalence.EXACT), new Mapping(CodeSystem.ICD_11, "1F40", null, Equivalence.NARROWER)));
        var c = gov.addConcept(a, in, "k1");
        assertThat(c.active()).isTrue();
        assertThat(gov.getConcept(a, c.id()).mappings()).hasSize(2).extracting(Mapping::system).containsExactly(CodeSystem.SNOMED_CT, CodeSystem.ICD_11);
        assertThat(gov.addConcept(a, in, "k1").id()).isEqualTo(c.id());
        assertThat(fail(() -> gov.addConcept(a, in, "k2")).kind()).isEqualTo(Kind.INVALID);                                                // same system + code
        gov.addConcept(a, new GovernanceService.ConceptInput(Domain.DIAGNOSIS, "B50.9", CodeSystem.ICD_11, "x", "x", "c", null), "k3");         // same code in another system is fine
        assertThat(gov.concepts(a, null, null, "paludisme", null, 10).items()).hasSize(1);
        assertThat(gov.concepts(a, null, CodeSystem.ICD_11, null, null, 10).items()).hasSize(1);
        assertThat(gov.concepts(a, Domain.MEDICATION, null, null, null, 10).items()).isEmpty();
        assertThat(gov.concepts(a, null, null, "100%", null, 10).items()).isEmpty();                                                      // LIKE wildcards are escaped
        assertThat(fail(() -> gov.addConcept(a, new GovernanceService.ConceptInput(Domain.DIAGNOSIS, " ", CodeSystem.ICD_10, "x", "x", "c", null), "k4")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> gov.addConcept(ctx("ten_g3", "clinician", "u-c", "f1"), in, "k5")).kind()).isEqualTo(Kind.FORBIDDEN);
    }

    @Test
    void workflowRulesAreARegistryThatCanBeToggled() {
        var a = admin("ten_g4");
        var in = new GovernanceService.RuleInput("RULE-1", "n", "n", 19, "ON_VITALS_SAVED", "news2_score >= 7", "TRIGGER_CLINICAL_ALERT", "Inbox", true);
        var r = gov.registerRule(a, in, "k1");
        assertThat(r.enabled()).isTrue();
        assertThat(r.triggerCount()).isZero();
        assertThat(gov.toggleRule(a, r.id()).enabled()).isFalse();
        assertThat(gov.toggleRule(a, r.id()).enabled()).isTrue();
        assertThat(gov.rules(a, false, null, 10).items()).isEmpty();
        assertThat(fail(() -> gov.registerRule(a, in, "k2")).kind()).isEqualTo(Kind.INVALID);                                             // duplicate code
        assertThat(fail(() -> gov.toggleRule(a, "ghost")).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> gov.toggleRule(ctx("ten_g4", "clinician", "u-c", "f1"), r.id())).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(count(a, "select count(*) from platform.outbox_events where event_type = 'governance.rule.toggled'")).isEqualTo(2);
    }

    @Test
    void changeRequestsFollowTheApprovalPathWithSeparationOfDuties() {
        var req = ctx("ten_g5", "admin", "u-requester", "f1");
        var appr = ctx("ten_g5", "admin", "u-approver", "f1");
        var in = new GovernanceService.ChangeInput("Add module", "Wave 2", List.of(12, 14), true, "snap-1", "flag.x", "ten_g5", "restore snapshot", false);
        var c = gov.requestChange(req, in, "k1");
        int y = java.time.Year.now(java.time.ZoneOffset.UTC).getValue();
        assertThat(c.crNumber()).isEqualTo("CR-" + y + "-WAVE-001");
        assertThat(c.status()).isEqualTo(CrStatus.DRAFT);
        assertThat(c.deployedAt()).isNull();
        assertThat(gov.requestChange(req, in, "k1").id()).isEqualTo(c.id());
        assertThat(gov.requestChange(req, new GovernanceService.ChangeInput("Second", "Wave 2", List.of(), true, null, null, null, "undo", true), "k2").crNumber()).isEqualTo("CR-" + y + "-WAVE-002");
        assertThat(fail(() -> gov.transitionChange(req, c.id(), CrStatus.APPROVED_DEPLOYED)).kind()).isEqualTo(Kind.INVALID);               // cannot skip the submission
        assertThat(gov.transitionChange(req, c.id(), CrStatus.PENDING_APPROVAL).status()).isEqualTo(CrStatus.PENDING_APPROVAL);
        assertThat(fail(() -> gov.transitionChange(req, c.id(), CrStatus.APPROVED_DEPLOYED)).kind()).isEqualTo(Kind.INVALID);                // requester cannot approve
        var done = gov.transitionChange(appr, c.id(), CrStatus.APPROVED_DEPLOYED);
        assertThat(done.approvedByActor()).isEqualTo("u-approver");
        assertThat(done.deployedAt()).isNotNull();
        assertThat(gov.transitionChange(req, c.id(), CrStatus.ROLLED_BACK).status()).isEqualTo(CrStatus.ROLLED_BACK);
        assertThat(fail(() -> gov.transitionChange(req, c.id(), CrStatus.DRAFT)).kind()).isEqualTo(Kind.INVALID);
        var unverified = gov.requestChange(req, new GovernanceService.ChangeInput("Risky", "W", List.of(1), false, null, null, null, "undo", true), "k3");
        assertThat(fail(() -> gov.transitionChange(appr, unverified.id(), CrStatus.APPROVED_DEPLOYED)).kind()).isEqualTo(Kind.INVALID);      // additive-only not verified
        assertThat(fail(() -> gov.requestChange(req, new GovernanceService.ChangeInput(" ", "W", List.of(), true, null, null, null, "undo", false), "k4")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> gov.requestChange(req, new GovernanceService.ChangeInput("t", "W", List.of(), true, null, null, null, " ", false), "k5")).kind()).isEqualTo(Kind.INVALID);
        assertThatThrownBy(() -> tx.execute(req, () -> app.update("update governance.change_request set approved_by_actor = requested_by_actor, deployed_at = now(), status = 'approved_deployed'"))).isInstanceOf(Exception.class);   // DB-level separation of duties
        assertThat(fail(() -> gov.getChange(ctx("ten_g5", "clinician", "u-c", "f1"), c.id())).kind()).isEqualTo(Kind.FORBIDDEN);
    }

    @Test
    void tenantIsolationAndFacilityScope() {
        var a = admin("ten_g6");
        var p = patient("ten_g6");
        var f = forms.create(a, formInput("FRM-ISO", null), "k");
        var s = forms.submit(ctx("ten_g6", "clinician", "u-c", "f1"), f.template().id(), p.id(), Map.of("name", "x"), "s");
        var other = admin("ten_g7");
        assertThat(forms.list(other, null, null, 10).items()).isEmpty();
        assertThat(fail(() -> forms.get(other, f.template().id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> forms.getSubmission(other, s.id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(gov.concepts(other, null, null, null, null, 10).items()).isEmpty();
        assertThatThrownBy(() -> tx.execute(other, () -> app.update("insert into governance.form_template (tenant_id, id, form_code, current_version, status, created_by_actor, created_at) values ('ten_g6','x','c',1,'published','a',now())"))).isInstanceOf(Exception.class);
        var f2 = ctx("ten_g6", "admin", "u-f2", "f2");
        assertThat(forms.submissions(f2, null, null, null, 10).items()).isEmpty();
        assertThat(fail(() -> forms.getSubmission(f2, s.id())).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(fail(() -> forms.create(ctx("ten_g6", "nurse", "u-n", "f1"), formInput("FRM-N", null), "n")).kind()).isEqualTo(Kind.FORBIDDEN);
    }

    @Test
    void httpLayerCoversFormsTerminologyRulesAndChangeRequests() throws Exception {
        var p = patient("ten_g9");
        as("ten_g9", "admin", "*");
        String form = "{\"formCode\":\"FRM-H\",\"blueprintSection\":\"s\",\"moduleNumber\":3,\"titleEn\":\"T\",\"titleFr\":\"T\",\"fields\":[{\"key\":\"name\",\"labelEn\":\"n\",\"labelFr\":\"n\",\"type\":\"text\",\"required\":true},"
                + "{\"key\":\"asa\",\"labelEn\":\"a\",\"labelFr\":\"a\",\"type\":\"select\",\"options\":[\"I\",\"II\"]}]}";
        send("/api/v1/governance/forms", form, null).andExpect(status().isBadRequest());
        JsonNode f = body(send("/api/v1/governance/forms", form, "h1").andExpect(status().isCreated()));
        String id = f.get("id").asString();
        assertThat(f.get("versionLabel").asString()).isEqualTo("v1.0");
        send("/api/v1/governance/forms", form.replace("\"type\":\"text\"", "\"type\":\"hologram\""), "h2").andExpect(status().isBadRequest());
        send("/api/v1/governance/forms/" + id + "/versions", form.replace("Title", "x"), null).andExpect(status().isCreated());
        assertThat(body(mvc.perform(get("/api/v1/governance/forms/" + id + "/versions").param("limit", "1")).andExpect(status().isOk())).get("nextCursor").asString()).isEqualTo("1");
        assertThat(body(mvc.perform(get("/api/v1/governance/forms/" + id + "/versions").param("cursor", "1")).andExpect(status().isOk())).get("items")).hasSize(1);
        send("/api/v1/governance/forms/" + id + "/submissions", "{\"patientId\":\"" + p.id() + "\",\"values\":{\"name\":\"Ada\",\"asa\":\"III\"}}", "h3").andExpect(status().isBadRequest());
        JsonNode sub = body(send("/api/v1/governance/forms/" + id + "/submissions", "{\"patientId\":\"" + p.id() + "\",\"values\":{\"name\":\"Ada\",\"asa\":\"II\"}}", "h4").andExpect(status().isCreated()));
        assertThat(sub.get("lockedVersion").asInt()).isEqualTo(2);
        assertThat(sub.get("verificationHash").asString()).startsWith("SHA256-");
        mvc.perform(get("/api/v1/governance/form-submissions/" + sub.get("id").asString())).andExpect(status().isOk());
        send("/api/v1/governance/terminology-concepts", "{\"domain\":\"diagnosis\",\"primaryCode\":\"B50\",\"primarySystem\":\"ICD-10\",\"displayEn\":\"Malaria\",\"displayFr\":\"Paludisme\",\"minsanteCategory\":\"c\",\"mappings\":[{\"system\":\"LOINC\",\"code\":\"1\",\"equivalence\":\"related\"}]}", "h5").andExpect(status().isCreated());
        assertThat(body(mvc.perform(get("/api/v1/governance/terminology-concepts").param("q", "palu")).andExpect(status().isOk())).get("items")).hasSize(1);
        send("/api/v1/governance/terminology-concepts", "{\"domain\":\"diagnosis\",\"primaryCode\":\"X\",\"primarySystem\":\"ICD-99\",\"displayEn\":\"a\",\"displayFr\":\"a\",\"minsanteCategory\":\"c\"}", "h6").andExpect(status().isBadRequest());
        JsonNode rule = body(send("/api/v1/governance/workflow-rules", "{\"ruleCode\":\"R-H\",\"nameEn\":\"n\",\"nameFr\":\"n\",\"moduleNumber\":1,\"triggerEvent\":\"E\",\"conditionExpression\":\"x > 1\",\"actionType\":\"A\",\"actionTarget\":\"T\"}", "h7").andExpect(status().isCreated()));
        assertThat(rule.get("isEnabled").asBoolean()).isTrue();
        assertThat(body(send("/api/v1/governance/workflow-rules/" + rule.get("id").asString() + "/toggle", "", null).andExpect(status().isOk())).get("isEnabled").asBoolean()).isFalse();
        JsonNode cr = body(send("/api/v1/governance/change-requests", "{\"title\":\"CR\",\"waveOrPhase\":\"W\",\"modulesAffected\":[1,2],\"additiveOnlyVerified\":true,\"rollbackPlan\":\"undo\",\"submit\":true}", "h8").andExpect(status().isCreated()));
        assertThat(cr.get("status").asString()).isEqualTo("pending_approval");
        send("/api/v1/governance/change-requests/" + cr.get("id").asString() + "/transitions", "{\"status\":\"approved_deployed\"}", null).andExpect(status().isBadRequest());     // same actor requested it
        send("/api/v1/governance/change-requests/" + cr.get("id").asString() + "/transitions", "{\"status\":\"bogus\"}", null).andExpect(status().isBadRequest());
        as("ten_g9", "clinician", "*");
        send("/api/v1/governance/forms", form.replace("FRM-H", "FRM-Z"), "h9").andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/governance/change-requests")).andExpect(status().isForbidden());
        as("ten_g1", "admin", "*");
        mvc.perform(get("/api/v1/governance/forms")).andExpect(status().isNotFound());                                                  // flag off
    }
}
