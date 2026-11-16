package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.inpatient_acute.application.InpatientException;
import com.opeshealth.inpatient_acute.application.News2Service;
import com.opeshealth.inpatient_acute.infrastructure.JdbcNews2LevelRepository;
import com.opeshealth.orders_medication.application.DosingService;
import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.domain.DosingSuggestions.Regimen;
import com.opeshealth.orders_medication.infrastructure.JdbcRegimenMapRepository;
import com.opeshealth.platform.api.ClinicalGateProblemAdvice;
import com.opeshealth.platform.api.ClinicalGatesController;
import com.opeshealth.platform.application.ClinicalGateService;
import com.opeshealth.platform.application.ClinicalGateService.GateException;
import com.opeshealth.platform.application.FeatureNotEnabledException;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.ClinicalGate;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcClinicalGateStore;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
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

/**
 * W1 on real PostgreSQL as the app role (forced RLS): per-tenant clinical gates (default OFF, sign-off, audit, history, concurrency, idempotency, tenant isolation),
 * the FEATURE_NOT_ENABLED problem over HTTP, and the gated dosing and NEWS2 services with their clinic-configurable (empty by default) data.
 */
class ClinicalGatesTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static ClinicalGateService gates;
    private static DosingService dosing;
    private static News2Service news2;
    private static MockMvc mvc;
    private static final List<String> audited = new ArrayList<>();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ClinicalGatesTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE cg_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_g' || g, 'G' || g FROM generate_series(1, 6) g");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("cg_login", "postgres"), "cg_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        gates = new ClinicalGateService(tx, new JdbcClinicalGateStore(app), new JdbcIdempotencyKeys(app), Clock.systemUTC())
                .withAudit((ctx, facility, action, entity, details) -> audited.add(ctx.tenantId() + "|" + ctx.actorId() + "|" + action + "|" + entity + "|" + details));
        dosing = new DosingService(tx, new JdbcRegimenMapRepository(app), Clock.systemUTC()).withGates(gates);
        news2 = new News2Service(tx, new JdbcNews2LevelRepository(app), Clock.systemUTC()).withGates(gates);
        mvc = MockMvcBuilders.standaloneSetup(new ClinicalGatesController(gates)).setControllerAdvice(new ClinicalGateProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role) { return new TenantContext(tenant, Set.of("*"), "u-" + role, Set.of(role), false); }

    private static int count(String tenant, String sql, Object... a) { return tx.execute(ctx(tenant, "admin"), () -> app.queryForObject(sql, Integer.class, a)); }

    @Test
    void everyGateIsOffByDefaultAndTheListShowsAllFive() {
        var c = ctx("ten_g1", "clinician");
        var list = gates.list(c);
        assertThat(list).hasSize(ClinicalGate.values().length).allSatisfy(s -> {
            assertThat(s.enabled()).isFalse();
            assertThat(s.version()).isZero();
        });
        for (ClinicalGate g : ClinicalGate.values()) assertThat(gates.isOn(c, g)).isFalse();
        assertThatThrownBy(() -> gates.require(c, ClinicalGate.TRIAGE_SCORING)).isInstanceOf(FeatureNotEnabledException.class);
    }

    @Test
    void turningOnNeedsAnAdminRoleAndASignoffReferenceAndPolicyVersionAndIsAudited() {
        var admin = ctx("ten_g2", "admin");
        // role BEFORE body validation: a clinician gets FORBIDDEN even with an invalid body
        assertThatThrownBy(() -> gates.set(ctx("ten_g2", "clinician"), ClinicalGate.TRIAGE_SCORING, true, null, null, 0, "k0")).isInstanceOf(GateException.class)
                .extracting(e -> ((GateException) e).kind()).isEqualTo(GateException.Kind.FORBIDDEN);
        for (String bad : new String[] {null, " "})
            assertThatThrownBy(() -> gates.set(admin, ClinicalGate.TRIAGE_SCORING, true, bad, "policy-1", 0, "k1")).isInstanceOf(GateException.class)
                    .extracting(e -> ((GateException) e).kind()).isEqualTo(GateException.Kind.INVALID);
        assertThatThrownBy(() -> gates.set(admin, ClinicalGate.TRIAGE_SCORING, true, "SIGN-1", " ", 0, "k2")).isInstanceOf(GateException.class);
        assertThat(gates.isOn(admin, ClinicalGate.TRIAGE_SCORING)).isFalse();
        var on = gates.set(admin, ClinicalGate.TRIAGE_SCORING, true, "SIGN-2026-11-15 clinical lead", "policy-1", 0, "k3");
        assertThat(on.enabled()).isTrue();
        assertThat(on.version()).isEqualTo(1);
        assertThat(on.changedBy()).isEqualTo("u-admin");
        assertThat(gates.isOn(admin, ClinicalGate.TRIAGE_SCORING)).isTrue();
        assertThat(gates.isOn(admin, ClinicalGate.NEWS2_SCORING)).isFalse();                       // gates are independent
        assertThat(audited).anySatisfy(a -> assertThat(a).startsWith("ten_g2|u-admin|UPDATE_SYSTEM_CONFIG|triage_scoring|").contains("ON").contains("SIGN-2026-11-15 clinical lead").contains("policy-1"));
        // platform_admin may also change it; turning it OFF is recorded as well
        var off = gates.set(ctx("ten_g2", "platform_admin"), ClinicalGate.TRIAGE_SCORING, false, null, null, 1, "k4");
        assertThat(off.enabled()).isFalse();
        var history = gates.history(admin, null, 10);
        assertThat(history.items()).extracting(h -> h.fromEnabled() + ">" + h.toEnabled()).containsExactly("true>false", "false>true");
        assertThat(history.items().get(1).signoffReference()).isEqualTo("SIGN-2026-11-15 clinical lead");
        assertThat(history.items().get(1).policyVersion()).isEqualTo("policy-1");
        assertThatThrownBy(() -> gates.history(ctx("ten_g2", "clinician"), null, 10)).isInstanceOf(GateException.class);
    }

    @Test
    void optimisticConcurrencyAndIdempotentReplay() {
        var admin = ctx("ten_g3", "admin");
        var first = gates.set(admin, ClinicalGate.NEWS2_SCORING, true, "S-1", "p-1", 0, "idem-1");
        assertThat(gates.set(admin, ClinicalGate.NEWS2_SCORING, true, "S-1", "p-1", 0, "idem-1").version()).isEqualTo(first.version());          // replay: same result, no second change
        assertThat(count("ten_g3", "select count(*) from platform.clinical_gate_history where tenant_id = 'ten_g3'")).isEqualTo(1);
        assertThatThrownBy(() -> gates.set(admin, ClinicalGate.NEWS2_SCORING, true, "S-2", "p-1", 0, "idem-1")).isInstanceOf(GateException.class)
                .extracting(e -> ((GateException) e).kind()).isEqualTo(GateException.Kind.IDEMPOTENCY_CONFLICT);
        assertThatThrownBy(() -> gates.set(admin, ClinicalGate.NEWS2_SCORING, false, null, null, 0, "idem-2")).isInstanceOf(GateException.class)       // stale version
                .extracting(e -> ((GateException) e).kind()).isEqualTo(GateException.Kind.VERSION_CONFLICT);
        assertThatThrownBy(() -> gates.set(admin, ClinicalGate.NEWS2_SCORING, false, null, null, 1, null)).isInstanceOf(GateException.class);         // Idempotency-Key required
    }

    @Test
    void tenantsNeverSeeEachOthersGatesAndHistoryIsAppendOnly() {
        gates.set(ctx("ten_g4", "admin"), ClinicalGate.DOSING_SUGGESTIONS, true, "S-4", "p-4", 0, "iso-1");
        assertThat(gates.isOn(ctx("ten_g5", "admin"), ClinicalGate.DOSING_SUGGESTIONS)).isFalse();
        assertThat(count("ten_g5", "select count(*) from platform.clinical_gate")).isZero();                          // RLS: tenant 5 sees no row of tenant 4
        assertThat(count("ten_g5", "select count(*) from platform.clinical_gate_history")).isZero();
        assertThatThrownBy(() -> tx.execute(ctx("ten_g4", "admin"), () -> app.update("update platform.clinical_gate_history set to_enabled = false"))).isInstanceOf(Exception.class);   // no UPDATE grant
        assertThatThrownBy(() -> tx.execute(ctx("ten_g4", "admin"), () -> app.update("delete from platform.clinical_gate_history"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(ctx("ten_g5", "admin"), () -> app.update("insert into platform.clinical_gate (tenant_id, gate, enabled, changed_by, changed_at) values ('ten_g4','news2_scoring',false,'x',now())")))
                .isInstanceOf(Exception.class);                                                                        // WITH CHECK: cannot write another tenant's row
        assertThatThrownBy(() -> tx.execute(ctx("ten_g5", "admin"), () -> app.update("insert into platform.clinical_gate (tenant_id, gate, enabled, changed_by, changed_at) values ('ten_g5','triage_scoring',true,'x',now())")))
                .isInstanceOf(Exception.class);                                                                        // CHECK: ON needs a sign-off reference and policy version, even by SQL
    }

    @Test
    void httpGatesAreReadableAndAnOffGateIsAnRfc9457Problem() throws Exception {
        TenantContextHolder.set(ctx("ten_g6", "clinician"));
        mvc.perform(get("/api/v1/platform/clinical-gates")).andExpect(status().isOk()).andExpect(jsonPath("$.gates.length()").value(ClinicalGate.values().length)).andExpect(jsonPath("$.gates[0].enabled").value(false));
        TenantContextHolder.set(ctx("ten_g6", "clinician"));
        mvc.perform(put("/api/v1/platform/clinical-gates").header("If-Match", "0").header("Idempotency-Key", "h-1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"gate\":\"triage_scoring\",\"enabled\":true,\"signoffReference\":\"S\",\"policyVersion\":\"p\"}")).andExpect(status().isForbidden());
        TenantContextHolder.set(ctx("ten_g6", "admin"));
        mvc.perform(put("/api/v1/platform/clinical-gates").header("If-Match", "0").header("Idempotency-Key", "h-2").contentType(MediaType.APPLICATION_JSON)
                .content("{\"gate\":\"triage_scoring\",\"enabled\":true}")).andExpect(status().isBadRequest());
        mvc.perform(put("/api/v1/platform/clinical-gates").header("If-Match", "0").header("Idempotency-Key", "h-3").contentType(MediaType.APPLICATION_JSON)
                .content("{\"gate\":\"nonsense\",\"enabled\":false}")).andExpect(status().isBadRequest());
        mvc.perform(put("/api/v1/platform/clinical-gates").header("If-Match", "0").header("Idempotency-Key", "h-4").contentType(MediaType.APPLICATION_JSON)
                .content("{\"gate\":\"triage_scoring\",\"enabled\":true,\"signoffReference\":\"S-http\",\"policyVersion\":\"p-http\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(true)).andExpect(jsonPath("$.version").value(1));
        mvc.perform(get("/api/v1/platform/clinical-gates/history")).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].signoffReference").value("S-http"));
    }

    @Test
    void anOffGateIsAProblemWithCodeFeatureNotEnabledNeverASilentDefault() throws Exception {
        var standalone = MockMvcBuilders.standaloneSetup(new Probe()).setControllerAdvice(new ClinicalGateProblemAdvice()).build();
        standalone.perform(get("/probe")).andExpect(status().isForbidden()).andExpect(jsonPath("$.title").value("FEATURE_NOT_ENABLED")).andExpect(jsonPath("$.code").value("FEATURE_NOT_ENABLED"))
                .andExpect(jsonPath("$.gate").value("decision_support_alerts"));
    }

    @org.springframework.web.bind.annotation.RestController
    static class Probe {
        @org.springframework.web.bind.annotation.GetMapping("/probe")
        public String probe() { gates.require(ctx("ten_g1", "clinician"), ClinicalGate.DECISION_SUPPORT_ALERTS); return "ran"; }
    }

    // ---- dosing (BR-008 / BR-009) -------------------------------------------------------------------------------------------------
    private static DosingService.SuggestInput sugg(String drug, Double kg, Integer age) { return new DosingService.SuggestInput(drug, kg, age, "tablet", "strips", "3 times a day", "contraindicated for children"); }

    @Test
    void dosingIsRefusedWhileGatesAreOffAndNeedsAMeasuredWeightAndAnIdentifierMapping() {
        var clin = ctx("ten_g1", "clinician");
        assertThatThrownBy(() -> dosing.suggest(clin, sugg("drug-1", 70.0, 40))).isInstanceOf(FeatureNotEnabledException.class);
        assertThatThrownBy(() -> dosing.paediatricDose(clin, 10.0, 5.0, null)).isInstanceOf(FeatureNotEnabledException.class);
        var admin = ctx("ten_g3", "admin");
        gates.set(admin, ClinicalGate.DOSING_SUGGESTIONS, true, "S-D", "p-D", 0, "dos-1");
        var doc = ctx("ten_g3", "clinician");
        assertThat(dosing.list(doc, null, 10).items()).isEmpty();                                                      // empty by default (UNSET)
        assertThatThrownBy(() -> dosing.suggest(doc, sugg("drug-1", 70.0, 40))).isInstanceOf(StockException.class).extracting(e -> ((StockException) e).kind()).isEqualTo(StockException.Kind.NOT_CONFIGURED);
        for (Double w : new Double[] {null, 0.0, -3.0, Double.NaN})
            assertThatThrownBy(() -> dosing.suggest(doc, sugg("drug-1", w, 40))).isInstanceOf(StockException.class).extracting(e -> ((StockException) e).kind()).isEqualTo(StockException.Kind.INVALID);
        assertThatThrownBy(() -> dosing.suggest(doc, sugg("drug-1", 70.0, null))).isInstanceOf(StockException.class);   // the age is not assumed either
        // only admin may map; a clinician may not; role before body
        assertThatThrownBy(() -> dosing.put(doc, "", null, null, 0)).isInstanceOf(StockException.class).extracting(e -> ((StockException) e).kind()).isEqualTo(StockException.Kind.FORBIDDEN);
        var m = dosing.put(ctx("ten_g3", "admin"), "drug-1", Regimen.PARACETAMOL, "S-MAP-1", 0);
        assertThat(m.version()).isEqualTo(1);
        assertThatThrownBy(() -> dosing.put(ctx("ten_g3", "admin"), "drug-1", Regimen.AMOXICILLIN, "S-MAP-2", 0)).isInstanceOf(StockException.class)
                .extracting(e -> ((StockException) e).kind()).isEqualTo(StockException.Kind.VERSION_CONFLICT);
        var r = dosing.suggest(doc, sugg("drug-1", 70.0, 40));
        assertThat(r.regimen()).isEqualTo(Regimen.PARACETAMOL);
        assertThat(r.suggestion().formulaReason()).startsWith("Adult Standard");
        assertThat(r.guard()).isEqualTo("NOT_CONFIGURED");
        assertThat(r.notice()).contains("Clinician review required");
        // another tenant has no mapping: a drug is mapped per tenant by identifier only
        assertThat(count("ten_g5", "select count(*) from orders_medication.drug_regimen_map")).isZero();
        // a paediatric patient also needs the paediatric gate
        assertThatThrownBy(() -> dosing.suggest(doc, sugg("drug-1", 12.0, 3))).isInstanceOf(FeatureNotEnabledException.class).extracting(e -> ((FeatureNotEnabledException) e).gate()).isEqualTo(ClinicalGate.PAEDIATRIC_AUTO_DOSE);
        gates.set(admin, ClinicalGate.PAEDIATRIC_AUTO_DOSE, true, "S-P", "p-P", 0, "dos-2");
        assertThat(dosing.suggest(doc, sugg("drug-1", 12.0, 3)).pediatric()).isTrue();
        var dose = dosing.paediatricDose(doc, 12.0, 15.0, 24.0);
        assertThat(dose.dose().mg()).isEqualTo(180.0);
        assertThat(dose.dose().ml()).isEqualTo(7.5);
        assertThatThrownBy(() -> dosing.paediatricDose(doc, 12.0, null, null)).isInstanceOf(StockException.class);     // the mg/kg is the prescriber's, never defaulted
    }

    // ---- NEWS2 (BR-003) -----------------------------------------------------------------------------------------------------------
    private static News2Service.Input n2(Integer age, String scale, double rr, double spo2, double sbp, double hr, double temp, String avpu) {
        return new News2Service.Input(age, rr, spo2, scale, false, sbp, hr, temp, avpu, "NOT_PREGNANT");
    }

    @Test
    void news2NeedsItsGateAdultsAnExplicitScaleAndTheEscalationResponseIsUnsetUntilConfigured() {
        var nurse = ctx("ten_g1", "clinician");
        assertThatThrownBy(() -> news2.evaluate(nurse, n2(40, "SCALE_1", 16, 98, 120, 70, 36.8, "A"))).isInstanceOf(FeatureNotEnabledException.class);
        var admin = ctx("ten_g4", "admin");
        gates.set(admin, ClinicalGate.NEWS2_SCORING, true, "S-N", "p-N", 0, "n2-1");
        var n = ctx("ten_g4", "clinician");
        assertThatThrownBy(() -> news2.evaluate(n, n2(12, "SCALE_1", 16, 98, 120, 70, 36.8, "A"))).isInstanceOf(InpatientException.class).hasMessageContaining("adults");   // no paediatric reuse
        assertThatThrownBy(() -> news2.evaluate(n, n2(15, "SCALE_1", 16, 98, 120, 70, 36.8, "A"))).isInstanceOf(InpatientException.class).hasMessageContaining("16 years");  // boundary: 15 refused
        assertThat(news2.evaluate(n, n2(16, "SCALE_1", 16, 98, 120, 70, 36.8, "A")).detail().score()).isZero();                                                             // boundary: 16 scored
        var pregnant = new News2Service.Input(30, 16.0, 98.0, "SCALE_1", false, 120.0, 70.0, 36.8, "A", "PREGNANT");
        assertThatThrownBy(() -> news2.evaluate(n, pregnant)).isInstanceOf(InpatientException.class).hasMessageContaining("pregnan");
        var unknown = new News2Service.Input(30, 16.0, 98.0, "SCALE_1", false, 120.0, 70.0, 36.8, "A", null);
        assertThatThrownBy(() -> news2.evaluate(n, unknown)).isInstanceOf(InpatientException.class).hasMessageContaining("never inferred");   // never assumed not pregnant
        assertThatThrownBy(() -> news2.evaluate(n, n2(40, null, 16, 98, 120, 70, 36.8, "A"))).isInstanceOf(InpatientException.class).hasMessageContaining("explicitly");
        assertThatThrownBy(() -> news2.evaluate(n, n2(40, "SCALE_2", 16, 98, 120, 70, 36.8, "A"))).isInstanceOf(InpatientException.class)
                .extracting(e -> ((InpatientException) e).kind()).isEqualTo(InpatientException.Kind.NOT_CONFIGURED);
        var normal = news2.evaluate(n, n2(40, "SCALE_1", 16, 98, 120, 70, 36.8, "A"));
        assertThat(normal.triggerCode()).isEqualTo("LOW");
        assertThat(normal.detail().singleParameterRed()).isFalse();
        // one parameter alone scores 3 (respiration 25) while the aggregate stays 3: LOW aggregate, red score
        var red = news2.evaluate(n, n2(40, "SCALE_1", 25, 98, 120, 70, 36.8, "A"));
        assertThat(red.detail().score()).isEqualTo(3);
        assertThat(red.detail().singleParameterRed()).isTrue();
        assertThat(red.detail().redParameters()).containsExactly("respiration");
        assertThat(red.triggerCode()).isEqualTo("RED_SINGLE_PARAMETER");
        assertThat(red.responseConfigured()).isFalse();                                                                // UNSET until the clinical lead fills it
        assertThat(red.response()).isNull();
        assertThat(news2.levels(n)).isEmpty();
        assertThatThrownBy(() -> news2.putLevel(n, "RED_SINGLE_PARAMETER", "x", "y", "z", 0)).isInstanceOf(InpatientException.class);                  // only admin configures; a clinician cannot
        news2.putLevel(admin, "RED_SINGLE_PARAMETER", "responder placeholder", "time placeholder", "S-ESC-1", 0);
        var after = news2.evaluate(n, n2(40, "SCALE_1", 25, 98, 120, 70, 36.8, "A"));
        assertThat(after.responseConfigured()).isTrue();
        assertThat(after.response().responder()).isEqualTo("responder placeholder");
        assertThat(count("ten_g1", "select count(*) from inpatient_acute.news2_escalation_level")).isZero();           // per tenant
        // the aggregate wins when higher; a 3 in consciousness is a red parameter
        assertThat(news2.evaluate(n, n2(40, "SCALE_1", 16, 98, 120, 70, 36.8, "V")).detail().redParameters()).containsExactly("consciousness");
    }
}
