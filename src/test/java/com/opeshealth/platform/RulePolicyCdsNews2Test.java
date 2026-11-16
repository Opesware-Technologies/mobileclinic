package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.inpatient_acute.application.News2RulePolicy;
import com.opeshealth.inpatient_acute.domain.News2;
import com.opeshealth.outpatient_clinical.application.CdsRulePolicy;
import com.opeshealth.outpatient_clinical.application.TriageRulePolicy;
import com.opeshealth.outpatient_clinical.domain.ClinicalDecisionSupport;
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
 * D1204-D1205 (BR-002 alerts, BR-003 NEWS2) on real PostgreSQL as the app role (forced RLS): the generic versioned rule-policy framework and the triage score (BR-001) on it.
 * (a) the default reproduces the golden vectors, also after a round trip through the database; (b) a changed version changes the result;
 * (c) tenants are isolated; (d) every version is retained and a past instant still resolves the policy that was in force then.
 */
class RulePolicyCdsNews2Test {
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
        java.io.File root = new java.io.File(RulePolicyCdsNews2Test.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE rp_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_c' || g, 'R' || g FROM generate_series(1, 9) g");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("rp_login", "postgres"), "rp_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        Clock moving = new Clock() {
            @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId z) { return this; }
            @Override public Instant instant() { return now[0].instant(); }
        };
        List<RuleFamilyDefinition> families = List.of(new TriageRulePolicy(), new com.opeshealth.outpatient_clinical.application.CdsRulePolicy(), new com.opeshealth.inpatient_acute.application.News2RulePolicy());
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

    private static final String CDS = com.opeshealth.outpatient_clinical.application.CdsRulePolicy.FAMILY, N2 = com.opeshealth.inpatient_acute.application.News2RulePolicy.FAMILY;

    @SuppressWarnings("unchecked")
    private static Map<String, Object> changed(Map<String, Object> base, java.util.function.Consumer<Map<String, Object>> edit) {
        Map<String, Object> m = JSON.convertValue(base, new tools.jackson.core.type.TypeReference<LinkedHashMap<String, Object>>() {});
        edit.accept(m);
        return m;
    }

    private RulePolicyService.Version approved(String tenant, String family, String label, Map<String, Object> params, long ifMatch, String key) {
        var v = svc.propose(maker(tenant), family, label, null, "SIGN-" + label, params, ifMatch, key + "-p");
        return svc.approve(checker(tenant), family, v.id(), "ok", v.versionNo(), key + "-a");
    }

    private static Double num(JsonNode n, String f) { return n.has(f) ? n.get(f).asDouble() : null; }

    private static Vitals vit(JsonNode v) { return new Vitals(num(v, "systolicBp"), num(v, "heartRate"), num(v, "respiratoryRate"), num(v, "temperatureC"), num(v, "spO2Percent"), num(v, "bloodGlucoseMgDl")); }

    private static JsonNode golden() throws Exception {
        try (InputStream in = RulePolicyCdsNews2Test.class.getResourceAsStream("/golden/clinical-rules-vectors.json")) { return JSON.readTree(in); }
    }

    @Test
    void defaultsAndStoredCopiesReproduceTheGoldenVectorsForAlertsAndNews2() throws Exception {
        var g = golden();
        var def = new CdsRulePolicy();
        assertThat(CdsRulePolicy.parse(def.defaults())).isEqualTo(ClinicalDecisionSupport.Params.legacy());
        assertThat(News2RulePolicy.parse(new News2RulePolicy().defaults())).isEqualTo(News2.Params.legacy());
        var c = maker("ten_c1");
        approved("ten_c1", CDS, "cds v1 copy", def.defaults(), 0, "a1");
        approved("ten_c1", N2, "news2 v1 copy", new News2RulePolicy().defaults(), 0, "a2");
        var cds = CdsRulePolicy.resolve(svc, c);
        var n2 = News2RulePolicy.resolve(svc, c, Instant.now());
        assertThat(cds.versionNo()).isEqualTo(1);
        assertThat(n2.versionNo()).isEqualTo(1);
        int alerts = 0;
        for (JsonNode t : g.get("cds")) {
            JsonNode vit = t.get("vitals");
            boolean zero = false;
            if (!vit.isNull()) for (JsonNode f : vit) if (f.isNumber() && f.asDouble() == 0.0) zero = true;
            if (zero) continue;
            var viaDb = ClinicalDecisionSupport.evaluate(vit(vit), t.get("age").asInt(), cds.params());
            assertThat(viaDb).isEqualTo(ClinicalDecisionSupport.evaluate(vit(vit), t.get("age").asInt()));   // identical to the legacy default, which ClinicalRulesParityTest ties to TypeScript
            JsonNode expected = t.get("out");
            assertThat(viaDb).hasSize(expected.size());
            for (int i = 0; i < viaDb.size(); i++) { assertThat(viaDb.get(i).title()).isEqualTo(expected.get(i).get("title").asString()); assertThat(viaDb.get(i).recommendation()).isEqualTo(expected.get(i).get("recommendation").asString()); alerts++; }
        }
        assertThat(alerts).isGreaterThan(500);
        int n = 0;
        for (JsonNode t : g.get("news2")) {
            JsonNode i = t.get("in");
            var in = new News2.Input(i.get("respiratoryRate").asDouble(), i.get("spo2Pct").asDouble(), i.get("onSupplementalO2").asBoolean(), i.get("systolicBp").asDouble(), i.get("heartRate").asDouble(),
                    i.get("temperatureCelsius").asDouble(), News2.Avpu.valueOf(i.get("avpuLevel").asString()));
            var r = News2.score(in, n2.params());
            JsonNode o = t.get("out");
            assertThat(r.score()).isEqualTo(o.get("score").asInt());
            assertThat(r.riskLevel().db()).isEqualTo(o.get("riskLevel").asString());
            assertThat(r.sepsisScreeningRequired()).isEqualTo(o.get("sepsisScreeningRequired").asBoolean());
            assertThat(News2.evaluate(in, News2.SpO2Scale.SCALE_1, n2.params())).isEqualTo(News2.evaluate(in, News2.SpO2Scale.SCALE_1));
            n++;
        }
        assertThat(n).isEqualTo(2500);
    }

    @Test
    @SuppressWarnings("unchecked")
    void aChangedAlertVersionChangesTheAlertsAndOthersKeepTheDefault() {
        var c = maker("ten_c2");
        var vit = new Vitals(null, null, null, null, 92.0, null);
        assertThat(ClinicalDecisionSupport.evaluate(vit, 40, CdsRulePolicy.resolve(svc, c).params())).extracting(ClinicalDecisionSupport.Alert::severity).containsExactly(ClinicalDecisionSupport.Severity.WARNING);
        var p = changed(new CdsRulePolicy().defaults(), m -> ((Map<String, Object>) m.get("hypoxia")).put("criticalBelow", 93));
        approved("ten_c2", CDS, "stricter hypoxia", p, 0, "b1");
        var r = CdsRulePolicy.resolve(svc, c);
        assertThat(r.label()).isEqualTo("stricter hypoxia");
        assertThat(ClinicalDecisionSupport.evaluate(vit, 40, r.params())).extracting(ClinicalDecisionSupport.Alert::severity).containsExactly(ClinicalDecisionSupport.Severity.CRITICAL);
        assertThat(CdsRulePolicy.resolve(svc, maker("ten_c3")).versionNo()).isZero();                               // tenant isolation
        assertThat(count("ten_c3", "select count(*) from platform.rule_policy_version")).isZero();
        assertThat(ClinicalDecisionSupport.evaluate(vit, 40, r.params()).get(0).notice()).isEqualTo(ClinicalDecisionSupport.CLINICIAN_REVIEW_NOTICE);   // the notice is not a parameter
        assertThatThrownBy(() -> svc.propose(maker("ten_c2"), CDS, "bad", null, "S", changed(new CdsRulePolicy().defaults(), m -> ((Map<String, Object>) m.get("hypoxia")).put("warningBelow", 50)), 1, "bad-1"))
                .isInstanceOf(RulePolicyException.class);
        assertThatThrownBy(() -> svc.propose(maker("ten_c2"), CDS, "bad2", null, "S", changed(new CdsRulePolicy().defaults(), m -> ((Map<String, Object>) m.get("hypertension")).put("surprise", 1)), 1, "bad-2"))
                .isInstanceOf(RulePolicyException.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void aChangedNews2VersionChangesScoreAndHistoryIsKept() {
        var c = maker("ten_c4");
        var in = new News2.Input(22, 97, false, 120, 80, 37, News2.Avpu.A);                                   // respiration 21-24 scores 2 by default
        assertThat(News2.score(in, News2RulePolicy.resolve(svc, c, Instant.now()).params()).score()).isEqualTo(2);
        var p = changed(new News2RulePolicy().defaults(), m -> ((List<Map<String, Object>>) m.get("respiration")).get(2).put("score", 3));
        approved("ten_c4", N2, "resp 21+ is red", p, 0, "d1");
        var r = News2RulePolicy.resolve(svc, c, Instant.now());
        var d = News2.evaluate(in, News2.SpO2Scale.SCALE_1, r.params());
        assertThat(d.score()).isEqualTo(3);
        assertThat(d.singleParameterRed()).isTrue();
        assertThat(d.redParameters()).containsExactly("respiration");
        approved("ten_c4", N2, "second", new News2RulePolicy().defaults(), 1, "d2");
        assertThat(svc.versions(c, N2, null, 10).items()).extracting(RulePolicyService.Version::versionNo).containsExactly(2, 1);
        assertThat(News2RulePolicy.resolve(svc, c, Instant.now()).versionNo()).isEqualTo(2);
        assertThat(svc.list(c)).extracting(RulePolicyService.FamilyView::family).contains(TriageRulePolicy.FAMILY, CDS, N2);
        assertThatThrownBy(() -> svc.propose(maker("ten_c4"), N2, "bad", null, "S", changed(new News2RulePolicy().defaults(), m -> m.put("mediumAtLeast", 9)), 2, "d3")).isInstanceOf(RulePolicyException.class);
    }

    private static int count(String tenant, String sql, Object... a) { return tx.execute(maker(tenant), () -> app.queryForObject(sql, Integer.class, a)); }
}
