package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.outpatient_clinical.application.TriageRulePolicy;
import com.opeshealth.outpatient_clinical.domain.TriageScoring;
import com.opeshealth.outpatient_clinical.domain.Vitals;
import com.opeshealth.platform.api.ClinicalGateProblemAdvice;
import com.opeshealth.platform.api.RulePolicyController;
import com.opeshealth.platform.application.RuleFamilyDefinition;
import com.opeshealth.platform.application.RulePolicyException;
import com.opeshealth.platform.application.RulePolicyException.Kind;
import com.opeshealth.platform.application.RulePolicyService;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcRulePolicyStore;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * D1200-D1203 on real PostgreSQL as the app role (forced RLS): the generic versioned rule-policy framework and the triage score (BR-001) on it.
 * (a) the default reproduces the golden vectors, also after a round trip through the database; (b) a changed version changes the result;
 * (c) tenants are isolated; (d) every version is retained and a past instant still resolves the policy that was in force then.
 */
class RulePolicyTriageTest {
    static final JsonMapper JSON = JsonMapper.builder().build();
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static RulePolicyService svc;
    private static MockMvc mvc;
    private static final List<String> audited = new ArrayList<>();
    /** Test time starts one hour BEFORE the real clock so a version approved "now" is already in force when the code asks the system clock. */
    private static final Instant BASE = Instant.now().minus(Duration.ofHours(1));
    private static final Clock[] now = {Clock.fixed(BASE, ZoneOffset.UTC)};

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(RulePolicyTriageTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE rp_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_r' || g, 'R' || g FROM generate_series(1, 9) g");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("rp_login", "postgres"), "rp_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        Clock moving = new Clock() {
            @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId z) { return this; }
            @Override public Instant instant() { return now[0].instant(); }
        };
        List<RuleFamilyDefinition> families = List.of(new TriageRulePolicy());
        svc = new RulePolicyService(tx, new JdbcRulePolicyStore(app, JSON), new JdbcIdempotencyKeys(app), moving, () -> families)
                .withAudit((ctx, facility, action, entity, details) -> audited.add(ctx.tenantId() + "|" + ctx.actorId() + "|" + action + "|" + entity + "|" + details));
        mvc = MockMvcBuilders.standaloneSetup(new RulePolicyController(svc)).setControllerAdvice(new ClinicalGateProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); now[0] = Clock.fixed(BASE, ZoneOffset.UTC); }

    private static TenantContext ctx(String tenant, String actor, String role) { return new TenantContext(tenant, Set.of("*"), actor, Set.of(role), false); }
    private static TenantContext maker(String t) { return ctx(t, "maker", "admin"); }
    private static TenantContext checker(String t) { return ctx(t, "checker", "admin"); }

    private static Map<String, Object> defaults() { return new TriageRulePolicy().defaults(); }

    /** Copies the default parameters and lets the caller change them; goes through JSON so lists/maps are fresh and mutable. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> changed(java.util.function.Consumer<Map<String, Object>> edit) {
        Map<String, Object> m = JSON.convertValue(defaults(), new tools.jackson.core.type.TypeReference<LinkedHashMap<String, Object>>() {});
        edit.accept(m);
        return m;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> firstRule(Map<String, Object> params, String vital) { return ((List<Map<String, Object>>) params.get(vital)).get(0); }

    private RulePolicyService.Version approved(String tenant, String label, Instant effective, Map<String, Object> params, long ifMatch, String key) {
        var v = svc.propose(maker(tenant), TriageRulePolicy.FAMILY, label, effective, "SIGN-" + label, params, ifMatch, key + "-p");
        return svc.approve(checker(tenant), TriageRulePolicy.FAMILY, v.id(), "ok", v.versionNo(), key + "-a");
    }

    private static Vitals v(Double sbp, Double hr, Double rr, Double t, Double spo2, Double glu) { return new Vitals(sbp, hr, rr, t, spo2, glu); }

    // ---- (a) the default equals the legacy values, also through the database -----------------------------------------------------------------------------------------
    @Test
    void theDefaultAndAStoredCopyOfItReproduceEveryGoldenVector() throws Exception {
        JsonNode golden;
        try (InputStream in = RulePolicyTriageTest.class.getResourceAsStream("/golden/clinical-rules-vectors.json")) { golden = JSON.readTree(in); }
        var c = maker("ten_r1");
        assertThat(svc.get(c, TriageRulePolicy.FAMILY).active().isDefault()).isTrue();
        assertThat(svc.get(c, TriageRulePolicy.FAMILY).defaultLabel()).isEqualTo("legacy-ported, owner-provisional");
        approved("ten_r1", "v1 copy of the default", null, defaults(), 0, "a1");                                  // stored in jsonb, read back, parsed
        var resolved = TriageRulePolicy.resolve(svc, c);
        assertThat(resolved.versionNo()).isEqualTo(1);
        assertThat(resolved.params()).isEqualTo(TriageScoring.Params.legacy());                                   // jsonb round trip loses nothing
        int n = 0, compared = 0;
        for (JsonNode t : golden.get("triage")) {
            n++;
            JsonNode vit = t.get("vitals");
            boolean zero = false;
            if (!vit.isNull()) for (JsonNode f : vit) if (f.isNumber() && f.asDouble() == 0.0) zero = true;
            if (zero) continue;
            Vitals vs = vit.isNull() ? null : new Vitals(num(vit, "systolicBp"), num(vit, "heartRate"), num(vit, "respiratoryRate"), num(vit, "temperatureC"), num(vit, "spO2Percent"), num(vit, "bloodGlucoseMgDl"));
            var r = TriageScoring.score(vs, t.get("painScore").asInt(), resolved.params());
            JsonNode o = t.get("out");
            assertThat(r.score()).as("vector %d", n).isEqualTo(o.get("score").asInt());
            assertThat(r.acuity().db()).isEqualTo(o.get("acuity").asString());
            assertThat(r.label()).isEqualTo(o.get("label").asString());
            assertThat(r.rationale()).isEqualTo(o.get("rationale").asString());
            assertThat(r.recommendedAction()).isEqualTo(o.get("recommendedAction").asString());
            List<String> trig = new ArrayList<>();
            o.get("triggers").forEach(x -> trig.add(x.asString()));
            assertThat(r.triggers()).isEqualTo(trig);
            compared++;
        }
        assertThat(compared).isGreaterThan(1000);
    }

    private static Double num(JsonNode n, String f) { return n.has(f) ? n.get(f).asDouble() : null; }

    // ---- (b) a changed version changes the result ----------------------------------------------------------------------------------------------------------------------
    @Test
    void anApprovedVersionChangesTheResultAndTheDefaultStaysForOthers() {
        var c = maker("ten_r2");
        Vitals sbp205 = v(205.0, null, null, null, null, null);
        assertThat(TriageScoring.score(sbp205, 0, TriageRulePolicy.resolve(svc, c).params()).acuity()).isEqualTo(TriageScoring.Acuity.EMERGENCY);   // default: SBP >= 200 is a hypertensive crisis
        var p = changed(m -> { var r = firstRule(m, "systolicBp"); r.put("threshold", 210); r.put("text", "Hypertensive Urgency/Crisis: SBP {v} mmHg (≥210)"); });
        approved("ten_r2", "evaluation policy A", null, p, 0, "b1");
        var r = TriageRulePolicy.resolve(svc, c);
        assertThat(r.versionNo()).isEqualTo(1);
        assertThat(r.label()).isEqualTo("evaluation policy A");
        var out = TriageScoring.score(sbp205, 0, r.params());
        assertThat(out.acuity()).isEqualTo(TriageScoring.Acuity.URGENT);                                          // the same vitals: EMERGENCY under the default, URGENT under version 1
        assertThat(out.score()).isEqualTo(3);
        assertThat(out.conditions()).isEmpty();
        assertThat(out.triggers()).containsExactly("Severe Hypertension: SBP 205 mmHg (≥170)");
        Vitals hr135pain5 = v(null, 135.0, null, null, null, null);
        approved("ten_r2", "evaluation policy B", null, changed(m -> m.put("emergencyScoreAtLeast", 5)), 1, "b2");
        assertThat(TriageScoring.score(hr135pain5, 5, TriageScoring.Params.legacy()).acuity()).isEqualTo(TriageScoring.Acuity.EMERGENCY);               // default: a score of 4 is an emergency
        assertThat(TriageScoring.score(hr135pain5, 5, TriageRulePolicy.resolve(svc, c).params()).acuity()).isEqualTo(TriageScoring.Acuity.URGENT);      // version 2: the cut-off is 5
        // the safety override stays in code: a coded critical condition is an emergency whatever the cut-off says
        assertThat(TriageScoring.score(v(null, null, null, null, 85.0, null), 0, TriageRulePolicy.resolve(svc, c).params()).acuity()).isEqualTo(TriageScoring.Acuity.EMERGENCY);
    }

    @Test
    void aVersionWithAFutureEffectiveTimeAppliesOnlyFromThen() {
        var c = maker("ten_r3");
        Instant future = Instant.now().plus(Duration.ofDays(10));
        var p = changed(m -> m.put("emergencyScoreAtLeast", 9));
        approved("ten_r3", "starts december", future, p, 0, "c1");
        assertThat(TriageRulePolicy.resolve(svc, c).versionNo()).isZero();                                       // now: still the default
        assertThat(TriageRulePolicy.resolve(svc, c, future.plusSeconds(1)).versionNo()).isEqualTo(1);
        assertThat(svc.list(c)).singleElement().satisfies(f -> { assertThat(f.activeVersionNo()).isZero(); assertThat(f.latestVersionNo()).isEqualTo(1); });
    }

    @Test
    void aBackdatedEffectiveTimeNeverReinterpretsThePast() {
        var c = maker("ten_r4");
        Instant backdated = BASE.minus(Duration.ofDays(300));
        var v = approved("ten_r4", "backdated", backdated, changed(m -> m.put("urgentScoreAtLeast", 3)), 0, "d1");
        assertThat(TriageRulePolicy.resolve(svc, c, BASE.minus(Duration.ofDays(100))).versionNo()).isZero();   // before approval: default
        assertThat(TriageRulePolicy.resolve(svc, c, v.decidedAt()).versionNo()).isEqualTo(1);
    }

    // ---- maker-checker, role first, idempotency, concurrency ------------------------------------------------------------------------------------------------------------
    @Test
    void makerCheckerRoleFirstIdempotencyAndConcurrency() {
        var m = maker("ten_r5");
        assertThatThrownBy(() -> svc.propose(ctx("ten_r5", "x", "clinician"), "no_such_family", null, null, null, null, 0, null)).isInstanceOf(RulePolicyException.class)
                .extracting(e -> ((RulePolicyException) e).kind()).isEqualTo(Kind.FORBIDDEN);                       // role BEFORE path/body
        assertKind(() -> svc.propose(m, TriageRulePolicy.FAMILY, "x", null, "S", defaults(), 0, null), Kind.INVALID);                       // Idempotency-Key required
        assertKind(() -> svc.propose(m, "no_such_family", "x", null, "S", defaults(), 0, "k"), Kind.NOT_FOUND);
        assertKind(() -> svc.propose(m, TriageRulePolicy.FAMILY, " ", null, "S", defaults(), 0, "k"), Kind.INVALID);
        assertKind(() -> svc.propose(m, TriageRulePolicy.FAMILY, "x", null, " ", defaults(), 0, "k"), Kind.INVALID);
        assertKind(() -> svc.propose(m, TriageRulePolicy.FAMILY, "legacy-ported, owner-provisional", null, "S", defaults(), 0, "k"), Kind.INVALID);   // the default's label is reserved
        assertKind(() -> svc.propose(m, TriageRulePolicy.FAMILY, "x", null, "S", changed(x -> x.put("urgentScoreAtLeast", 99)), 0, "k"), Kind.INVALID);     // urgent above emergency cut-off
        assertKind(() -> svc.propose(m, TriageRulePolicy.FAMILY, "x", null, "S", changed(x -> x.put("surprise", 1)), 0, "k"), Kind.INVALID);               // unknown field
        assertKind(() -> svc.propose(m, TriageRulePolicy.FAMILY, "x", null, "S", changed(x -> firstRule(x, "heartRate").put("text", "no placeholder")), 0, "k"), Kind.INVALID);
        assertKind(() -> svc.propose(m, TriageRulePolicy.FAMILY, "x", null, "S", defaults(), 7, "k-stale"), Kind.VERSION_CONFLICT);                        // If-Match must be the latest version
        var p = svc.propose(m, TriageRulePolicy.FAMILY, "v1", null, "SIGN-1", defaults(), 0, "idem-1");
        assertThat(svc.propose(m, TriageRulePolicy.FAMILY, "v1", null, "SIGN-1", defaults(), 0, "idem-1").id()).isEqualTo(p.id());                       // replay: same row
        assertKind(() -> svc.propose(m, TriageRulePolicy.FAMILY, "other", null, "SIGN-1", defaults(), 0, "idem-1"), Kind.IDEMPOTENCY_CONFLICT);
        assertThat(count("ten_r5", "select count(*) from platform.rule_policy_version")).isEqualTo(1);
        assertThat(svc.get(m, TriageRulePolicy.FAMILY).active().isDefault()).isTrue();                              // a draft is not in force
        assertKind(() -> svc.approve(m, TriageRulePolicy.FAMILY, p.id(), null, 1, "self"), Kind.SEPARATION_OF_DUTIES);                                 // maker cannot decide
        assertThatThrownBy(() -> tx.execute(m, () -> app.update("update platform.rule_policy_version set status='approved', checker='maker', decided_at=now() where tenant_id='ten_r5'")))
                .hasMessageContaining("maker-checker");                                                              // ... nor directly in the database
        assertKind(() -> svc.approve(checker("ten_r5"), TriageRulePolicy.FAMILY, p.id(), null, 9, "wrong-ver"), Kind.VERSION_CONFLICT);
        assertKind(() -> svc.reject(checker("ten_r5"), TriageRulePolicy.FAMILY, p.id(), " ", 1, "norsn"), Kind.INVALID);
        var done = svc.approve(checker("ten_r5"), TriageRulePolicy.FAMILY, p.id(), "reviewed", 1, "ok-1");
        assertThat(done.status()).isEqualTo("approved");
        assertThat(done.checker()).isEqualTo("checker");
        assertKind(() -> svc.approve(ctx("ten_r5", "third", "admin"), TriageRulePolicy.FAMILY, p.id(), null, 1, "again"), Kind.VERSION_CONFLICT);   // a decided change is final
        assertThatThrownBy(() -> tx.execute(m, () -> app.update("delete from platform.rule_policy_version"))).isInstanceOf(Exception.class);                                  // no DELETE grant (and the guard refuses it anyway)
        assertThat(audited).anySatisfy(a -> assertThat(a).startsWith("ten_r5|maker|UPDATE_SYSTEM_CONFIG|").contains("Proposed rule policy triage_scoring version 1"));
        assertThat(audited).anySatisfy(a -> assertThat(a).startsWith("ten_r5|checker|UPDATE_SYSTEM_CONFIG|").contains("Approved rule policy triage_scoring version 1"));
    }

    private static void assertKind(org.assertj.core.api.ThrowableAssert.ThrowingCallable c, Kind kind) {
        assertThatThrownBy(c).isInstanceOf(RulePolicyException.class).extracting(e -> ((RulePolicyException) e).kind()).isEqualTo(kind);
    }

    private static int count(String tenant, String sql, Object... a) { return tx.execute(maker(tenant), () -> app.queryForObject(sql, Integer.class, a)); }

    // ---- (c) tenant isolation ----------------------------------------------------------------------------------------------------------------------------------------------
    @Test
    void tenantsNeverSeeOrUseEachOthersPolicies() {
        approved("ten_r6", "only for r6", null, changed(m -> m.put("emergencyScoreAtLeast", 20)), 0, "e1");
        assertThat(TriageRulePolicy.resolve(svc, maker("ten_r6")).versionNo()).isEqualTo(1);
        assertThat(TriageRulePolicy.resolve(svc, maker("ten_r7")).versionNo()).isZero();                           // another tenant: the default
        assertThat(svc.versions(maker("ten_r7"), TriageRulePolicy.FAMILY, null, 10).items()).isEmpty();
        assertThat(count("ten_r7", "select count(*) from platform.rule_policy_version")).isZero();                   // RLS
        assertThatThrownBy(() -> tx.execute(maker("ten_r7"), () -> app.update("insert into platform.rule_policy_version (tenant_id, id, family, version_no, label, signoff_reference, effective_from, params, maker, proposed_at) "
                + "values ('ten_r6','x','triage_scoring',9,'l','s',now(),'{}','m',now())"))).isInstanceOf(Exception.class);                                           // WITH CHECK
        // a same-numbered version of another tenant does not collide
        approved("ten_r7", "only for r7", null, defaults(), 0, "e2");
        assertThat(svc.get(maker("ten_r7"), TriageRulePolicy.FAMILY).active().versionNo()).isEqualTo(1);
    }

    // ---- (d) history is retained ---------------------------------------------------------------------------------------------------------------------------------------------
    @Test
    void everyVersionIsKeptIncludingRejectedAndSuperseded() {
        var c = maker("ten_r8");
        var v1 = approved("ten_r8", "first", null, defaults(), 0, "f1");
        now[0] = Clock.fixed(BASE.plusSeconds(600), ZoneOffset.UTC);
        var v2 = approved("ten_r8", "second", null, changed(m -> m.put("urgentScoreAtLeast", 3)), 1, "f2");
        var rejected = svc.propose(c, TriageRulePolicy.FAMILY, "third", null, "SIGN-3", changed(m -> m.put("urgentScoreAtLeast", 4)), 2, "f3-p");
        svc.reject(checker("ten_r8"), TriageRulePolicy.FAMILY, rejected.id(), "not clinically justified", 3, "f3-r");
        var page = svc.versions(c, TriageRulePolicy.FAMILY, null, 10);
        assertThat(page.items()).extracting(RulePolicyService.Version::versionNo).containsExactly(3, 2, 1);
        assertThat(page.items()).extracting(RulePolicyService.Version::status).containsExactly("rejected", "approved", "approved");
        assertThat(page.items().get(0).decisionNote()).isEqualTo("not clinically justified");
        assertThat(svc.versions(c, TriageRulePolicy.FAMILY, "3", 1).items()).extracting(RulePolicyService.Version::versionNo).containsExactly(2);        // cursor paging
        assertThat(TriageRulePolicy.resolve(svc, c).versionNo()).isEqualTo(2);                                    // the rejected one is never in force
        assertThat(TriageRulePolicy.resolve(svc, c, v1.decidedAt().plusSeconds(60)).versionNo()).isEqualTo(1);     // an instant between the two approvals still resolves version 1
        assertThat(TriageRulePolicy.resolve(svc, c, v2.decidedAt()).versionNo()).isEqualTo(2);
        assertThat(count("ten_r8", "select count(*) from platform.rule_policy_version")).isEqualTo(3);
        // a proposal's parameters can never be edited afterwards, not even by SQL
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("update platform.rule_policy_version set params = '{}'::jsonb where tenant_id='ten_r8'"))).isInstanceOf(Exception.class);
    }

    // ---- HTTP -----------------------------------------------------------------------------------------------------------------------------------------------------------------
    @Test
    void httpRoleBeforeBodyIfMatchAndIdempotencyKey() throws Exception {
        TenantContextHolder.set(ctx("ten_r9", "clin", "clinician"));
        mvc.perform(get("/api/v1/platform/rule-policies")).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].family").value("triage_scoring")).andExpect(jsonPath("$.items[0].activeVersionNo").value(0));
        TenantContextHolder.set(ctx("ten_r9", "clin", "clinician"));
        mvc.perform(get("/api/v1/platform/rule-policies/triage_scoring")).andExpect(status().isOk()).andExpect(jsonPath("$.activeIsDefault").value(true)).andExpect(jsonPath("$.defaultLabel").value("legacy-ported, owner-provisional"))
                .andExpect(jsonPath("$.defaultParams.emergencyScoreAtLeast").value(4));
        TenantContextHolder.set(ctx("ten_r9", "clin", "clinician"));
        mvc.perform(post("/api/v1/platform/rule-policies/triage_scoring/versions").header("If-Match", "0").header("Idempotency-Key", "h-1").contentType(MediaType.APPLICATION_JSON).content("not even json {"))
                .andExpect(status().isBadRequest());                                                              // body unreadable: framework error is acceptable only because the role is checked in the service...
        TenantContextHolder.set(ctx("ten_r9", "clin", "clinician"));
        mvc.perform(post("/api/v1/platform/rule-policies/no_such/versions").header("If-Match", "0").header("Idempotency-Key", "h-1").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());                                                               // role first: not 404, not 400
        TenantContextHolder.set(maker("ten_r9"));
        String body = "{\"label\":\"http v1\",\"signoffReference\":\"SIGN-H\",\"params\":" + JSON.writeValueAsString(defaults()) + "}";
        mvc.perform(post("/api/v1/platform/rule-policies/triage_scoring/versions").header("Idempotency-Key", "h-2").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().is4xxClientError());   // If-Match missing
        TenantContextHolder.set(maker("ten_r9"));
        mvc.perform(post("/api/v1/platform/rule-policies/triage_scoring/versions").header("If-Match", "0").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());   // Idempotency-Key missing
        TenantContextHolder.set(maker("ten_r9"));
        mvc.perform(post("/api/v1/platform/rule-policies/triage_scoring/versions").header("If-Match", "3").header("Idempotency-Key", "h-3").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isPreconditionFailed());
        TenantContextHolder.set(maker("ten_r9"));
        var res = mvc.perform(post("/api/v1/platform/rule-policies/triage_scoring/versions").header("If-Match", "0").header("Idempotency-Key", "h-4").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("draft")).andExpect(jsonPath("$.versionNo").value(1)).andReturn();
        String id = JSON.readTree(res.getResponse().getContentAsString()).get("id").asString();
        TenantContextHolder.set(maker("ten_r9"));
        mvc.perform(post("/api/v1/platform/rule-policies/triage_scoring/versions/" + id + "/approve").header("If-Match", "1").header("Idempotency-Key", "h-5")).andExpect(status().isConflict());   // maker = checker
        TenantContextHolder.set(checker("ten_r9"));
        mvc.perform(post("/api/v1/platform/rule-policies/triage_scoring/versions/" + id + "/approve").header("If-Match", "1").header("Idempotency-Key", "h-6")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("approved"));
        TenantContextHolder.set(checker("ten_r9"));
        mvc.perform(get("/api/v1/platform/rule-policies/triage_scoring/versions")).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].label").value("http v1"));
    }
}
