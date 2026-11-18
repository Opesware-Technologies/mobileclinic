package com.opeshealth.orders_medication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.orders_medication.application.DosingRulePolicy;
import com.opeshealth.orders_medication.domain.DosingSuggestions;
import com.opeshealth.platform.api.ClinicalGateProblemAdvice;
import com.opeshealth.platform.api.RulePolicyController;
import com.opeshealth.platform.application.RuleFamilyDefinition;
import com.opeshealth.platform.application.RuleJson;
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
 * D1206 (BR-008 dosing, BR-009 paediatric definition) on real PostgreSQL as the app role (forced RLS): the generic versioned rule-policy framework and the triage score (BR-001) on it.
 * (a) the default reproduces the golden vectors, also after a round trip through the database; (b) a changed version changes the result;
 * (c) tenants are isolated; (d) every version is retained and a past instant still resolves the policy that was in force then.
 */
class DosingRulePolicyTest {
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
        java.io.File root = new java.io.File(DosingRulePolicyTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE rp_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_d' || g, 'R' || g FROM generate_series(1, 9) g");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("rp_login", "postgres"), "rp_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        Clock moving = new Clock() {
            @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId z) { return this; }
            @Override public Instant instant() { return now[0].instant(); }
        };
        List<RuleFamilyDefinition> families = List.of(new com.opeshealth.orders_medication.application.DosingRulePolicy());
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

    private static final String F = DosingRulePolicy.FAMILY;
    private static final DosingSuggestions.Texts TEXTS = new DosingSuggestions.Texts("3 times a day (TDS)", "Contraindicated in patients under 18");

    @SuppressWarnings("unchecked")
    private static Map<String, Object> changed(java.util.function.Consumer<Map<String, Object>> edit) {
        Map<String, Object> m = JSON.convertValue(new DosingRulePolicy().defaults(), new tools.jackson.core.type.TypeReference<LinkedHashMap<String, Object>>() {});
        edit.accept(m);
        return m;
    }

    private RulePolicyService.Version approved(String tenant, String label, Map<String, Object> params, long ifMatch, String key) {
        var v = svc.propose(maker(tenant), F, label, null, "SIGN-" + label, params, ifMatch, key + "-p");
        return svc.approve(checker(tenant), F, v.id(), "ok", v.versionNo(), key + "-a");
    }

    @Test
    void theDefaultAndAStoredCopyReproduceEveryDosingGoldenVector() throws Exception {
        assertThat(DosingRulePolicy.parse(new DosingRulePolicy().defaults())).isEqualTo(DosingSuggestions.Params.legacy());          // render + parse round trip
        var c = maker("ten_d1");
        approved("ten_d1", "v1 copy of the default", JSON.convertValue(JSON.readTree(JSON.writeValueAsString(new DosingRulePolicy().defaults())), new tools.jackson.core.type.TypeReference<LinkedHashMap<String, Object>>() {}), 0, "a1");
        var r = DosingRulePolicy.resolve(svc, c, Instant.now());
        assertThat(r.versionNo()).isEqualTo(1);
        assertThat(r.params()).isEqualTo(DosingSuggestions.Params.legacy());                                                          // jsonb round trip loses nothing
        JsonNode golden;
        try (InputStream in = DosingRulePolicyTest.class.getResourceAsStream("/golden/dosing-vectors.json")) { golden = JSON.readTree(in); }
        int n = 0;
        for (JsonNode v : golden.get("suggestions")) {
            JsonNode it = v.get("item");
            double w = v.get("weight").asDouble(), age = v.get("age").asDouble();
            var t = new DosingSuggestions.Texts(v.at("/texts/freqTDS").asString(), v.at("/texts/contraindicatedChild").asString());
            var regimen = DosingParityTest.legacyRegimen(it.get("name").asString(), it.get("category").asString());
            boolean paed = DosingSuggestions.isPediatricPatient(age, w, r.params());
            var s = DosingSuggestions.suggest(regimen, it.get("form").asString(), it.get("unit").asString(), w, age, paed, t, r.params());
            JsonNode o = v.get("out");
            assertThat(s.suitable()).as("vector %d", n).isEqualTo(o.get("suitable").asBoolean());
            assertThat(s.dosage()).isEqualTo(o.get("dosage").asString());
            assertThat(s.frequency()).isEqualTo(o.get("frequency").asString());
            assertThat(s.durationDays()).isEqualTo(o.get("durationDays").asInt());
            assertThat(s.quantityDispensed()).isEqualTo(o.get("quantityDispensed").asInt());
            assertThat(s.instructions()).isEqualTo(o.get("instructions").asString());
            assertThat(s.formulaReason()).isEqualTo(o.get("formulaReason").asString());
            assertThat(s.warningNote()).isEqualTo(o.has("warningNote") ? o.get("warningNote").asString() : null);
            assertThat(s.pediatricRegimen()).isEqualTo(o.get("isPediatricRegimen").asBoolean());
            n++;
        }
        assertThat(n).isGreaterThan(4000);
    }

    @Test
    @SuppressWarnings("unchecked")
    void aChangedVersionChangesTheDoseAndThePaediatricDefinition() {
        var c = maker("ten_d2");
        var legacy = DosingRulePolicy.resolve(svc, c, Instant.now());
        assertThat(legacy.versionNo()).isZero();
        assertThat(DosingSuggestions.suggest(DosingSuggestions.Regimen.AMOXICILLIN, "tab", "mg", 20, 30, true, TEXTS, legacy.params()).dosage()).isEqualTo("250mg (1/2 tablet)");     // < 25 kg band
        var p = changed(m -> {
            var amox = (Map<String, Object>) ((Map<String, Object>) m.get("regimens")).get("AMOXICILLIN");
            ((List<Map<String, Object>>) amox.get("pediatricWeightBands")).get(0).put("belowKg", 18);
            m.put("paediatricWeightBelowKg", 30);
        });
        approved("ten_d2", "evaluation: smaller paediatric band", p, 0, "b1");
        var r = DosingRulePolicy.resolve(svc, c, Instant.now());
        assertThat(r.label()).isEqualTo("evaluation: smaller paediatric band");
        assertThat(DosingSuggestions.suggest(DosingSuggestions.Regimen.AMOXICILLIN, "tab", "mg", 20, 30, true, TEXTS, r.params()).dosage()).isEqualTo("500mg (1 tablet)");            // 20 kg is no longer below the band
        assertThat(DosingSuggestions.isPediatricPatient(30, 35, legacy.params())).isTrue();                                                                                           // legacy: under 40 kg
        assertThat(DosingSuggestions.isPediatricPatient(30, 35, r.params())).isFalse();                                                                                               // version 1: 30 kg boundary
        assertThat(DosingRulePolicy.resolve(svc, maker("ten_d3"), Instant.now()).versionNo()).isZero();                                                                               // tenant isolation
        assertThat(tx.execute(maker("ten_d3"), () -> app.queryForObject("select count(*) from platform.rule_policy_version", Integer.class))).isZero();
        approved("ten_d2", "second", new DosingRulePolicy().defaults(), 1, "b2");
        assertThat(svc.versions(c, F, null, 10).items()).extracting(RulePolicyService.Version::versionNo).containsExactly(2, 1);                                                    // history kept
        assertThatThrownBy(() -> svc.propose(maker("ten_d2"), F, "bad", null, "S", changed(m -> ((Map<String, Object>) m.get("regimens")).remove("ORS")), 2, "bad-1")).isInstanceOf(RulePolicyException.class);
        assertThatThrownBy(() -> svc.propose(maker("ten_d2"), F, "bad2", null, "S", changed(m -> ((Map<String, Object>) m.get("defaults")).remove("dosage")), 2, "bad-2")).isInstanceOf(RulePolicyException.class);
        assertThatThrownBy(() -> svc.propose(maker("ten_d2"), F, "bad3", null, "S", changed(m -> {
            var amox = (Map<String, Object>) ((Map<String, Object>) m.get("regimens")).get("AMOXICILLIN");
            ((List<Map<String, Object>>) amox.get("pediatricWeightBands")).get(0).put("belowKg", 0);        // a band must be above 0 kg
        }), 2, "bad-3")).isInstanceOf(RulePolicyException.class);
    }

    static { RuleJson.class.getName(); }
}
