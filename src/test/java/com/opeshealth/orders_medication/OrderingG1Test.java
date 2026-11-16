package com.opeshealth.orders_medication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.orders_medication.application.*;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.infrastructure.JdbcOrderingRepository;
import com.opeshealth.orders_medication.infrastructure.OutboxStockEvents;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.util.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import tools.jackson.databind.json.JsonMapper;

/** G1 modules 8, 9, 10 on real PostgreSQL as the app role (forced RLS): roles before body, empty catalogues, versions, co-sign rules, UNSET settings, critical-value bounds, tenant isolation. */
class OrderingG1Test {
    static EmbeddedPostgres pg;
    static JdbcTemplate app;
    static CpoeService cpoe;
    static MedicationManagementService med;
    static CdsRuleService cds;
    static final List<String> AUDIT = new ArrayList<>();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> loc = new ArrayList<>();
        for (java.io.File d : Objects.requireNonNull(new java.io.File(OrderingG1Test.class.getResource("/db/migration").toURI()).listFiles(java.io.File::isDirectory))) loc.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(loc.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE og_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_g1', 'G1'), ('ten_g2', 'G2')");
        }
        var ds = new DriverManagerDataSource(pg.getJdbcUrl("og_login", "postgres"), "og_login", "x");
        app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var repo = new JdbcOrderingRepository(app, JsonMapper.builder().build());
        var ev = new OutboxStockEvents(app);
        var idem = new JdbcIdempotencyKeys(app);
        var audit = (com.opeshealth.platform.application.AuditRecorder) (c, f, a, e, d) -> AUDIT.add(c.tenantId() + "|" + a + "|" + e);
        cpoe = new CpoeService(tx, repo, ev, idem, Clock.systemUTC()).withAudit(audit);
        med = new MedicationManagementService(tx, repo, ev, idem, Clock.systemUTC()).withAudit(audit);
        cds = new CdsRuleService(tx, repo, ev, idem, Clock.systemUTC()).withAudit(audit);
    }

    @AfterAll static void stop() throws Exception { pg.close(); }

    static TenantContext ctx(String t, String role, String actor) { return new TenantContext(t, Set.of("*"), actor, Set.of(role), false); }
    static void kind(Runnable r, Kind k) { assertThatThrownBy(r::run).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(k)); }

    @Test
    void orderSetsStartEmptyAreVersionedAndEditsReturnToDraft() {
        var admin = ctx("ten_g1", "admin", "adm");
        assertThat(cpoe.listOrderSets(admin, null, null, 50).items()).isEmpty();
        kind(() -> cpoe.createOrderSet(ctx("ten_g1", "clinician", "d"), null, "k"), Kind.FORBIDDEN);          // role before body (null body never read)
        var in = new CpoeService.OrderSetInput("fac_a", "Set A", "", List.of(new CpoeService.ItemInput("lab", "L-1", "Lab one", "")));
        var o = cpoe.createOrderSet(admin, in, "os-1");
        assertThat(cpoe.createOrderSet(admin, in, "os-1").id()).isEqualTo(o.id());                           // idempotent replay
        kind(() -> cpoe.createOrderSet(admin, new CpoeService.OrderSetInput("fac_a", "Other", "", List.of()), "os-1"), Kind.IDEMPOTENCY_CONFLICT);
        var a = cpoe.activateOrderSet(admin, o.id(), o.version());
        assertThat(a.status()).isEqualTo("active");
        kind(() -> cpoe.activateOrderSet(admin, o.id(), o.version()), Kind.PRECONDITION_FAILED);
        var e = cpoe.updateOrderSet(admin, o.id(), a.version(), new CpoeService.OrderSetInput("fac_a", "Set A2", "", List.of(new CpoeService.ItemInput("imaging", "I-1", "Img", ""))));
        assertThat(e.status()).isEqualTo("draft");
        assertThat(e.contentRev()).isEqualTo(2);
        assertThat(app.queryForObject("select count(*) from orders_medication.order_set_revision", Integer.class)).isZero();   // RLS: no tenant context sees nothing
        kind(() -> cpoe.createOrderSet(admin, new CpoeService.OrderSetInput("fac_a", "Bad", "", List.of(new CpoeService.ItemInput("zzz", "r", "l", ""))), "os-2"), Kind.INVALID);
        var empty = cpoe.createOrderSet(admin, new CpoeService.OrderSetInput("fac_a", "Empty", "", List.of()), "os-3");
        kind(() -> cpoe.activateOrderSet(admin, empty.id(), empty.version()), Kind.NOT_CONFIGURED);
        assertThat(cpoe.listOrderSets(ctx("ten_g2", "admin", "x"), null, null, 50).items()).isEmpty();      // tenant isolation
        assertThat(AUDIT).anyMatch(s -> s.startsWith("ten_g1|UPDATE_SYSTEM_CONFIG|"));
    }

    @Test
    void verbalOrderNeedsReadBackAndTheNamedPrescriberCosigns() {
        var nurse = ctx("ten_g1", "clinician", "rec");
        var doc = ctx("ten_g1", "clinician", "doc");
        kind(() -> cpoe.recordVerbal(ctx("ten_g1", "pharmacist", "p"), null, "v0"), Kind.FORBIDDEN);
        kind(() -> cpoe.recordVerbal(nurse, new CpoeService.VerbalInput("fac_a", "p1", null, "verbal", "text", "doc", false), "v1"), Kind.INVALID);
        kind(() -> cpoe.recordVerbal(nurse, new CpoeService.VerbalInput("fac_a", "p1", null, "verbal", "text", "rec", true), "v1b"), Kind.INVALID);
        var v = cpoe.recordVerbal(nurse, new CpoeService.VerbalInput("fac_a", "p1", null, "telephone", "text", "doc", true), "v2");
        assertThat(v.overdue()).isNull();                                                                       // window UNSET
        kind(() -> cpoe.cosign(nurse, v.order().id(), v.order().version()), Kind.FORBIDDEN);                  // recorder cannot co-sign
        var c = cpoe.cosign(doc, v.order().id(), v.order().version());
        assertThat(c.order().state()).isEqualTo("cosigned");
        kind(() -> cpoe.cosign(doc, v.order().id(), c.order().version()), Kind.CONFLICT);
        var admin = ctx("ten_g1", "admin", "adm");
        kind(() -> cpoe.putSetting(admin, "verbal_order_cosign_hours", 1, 24), Kind.PRECONDITION_FAILED);   // UNSET is version 0
        var s = cpoe.putSetting(admin, "verbal_order_cosign_hours", 0, 24);
        assertThat(cpoe.putSetting(admin, "verbal_order_cosign_hours", s.version(), 48).version()).isEqualTo(2);
        assertThat(cpoe.getVerbal(doc, v.order().id()).overdue()).isFalse();
        kind(() -> cpoe.putSetting(admin, "nope", 0, 1), Kind.INVALID);
    }

    @Test
    void reconciliationAndRefillWorklist() {
        var doc = ctx("ten_g1", "clinician", "doc");
        var r = med.createRecon(doc, new MedicationManagementService.ReconInput("fac_a", "p9", null, "admission", List.of(new MedicationManagementService.LineInput("Med X", "", "", "patient_reported", null, ""))), "r1");
        kind(() -> med.completeRecon(doc, r.id(), r.version()), Kind.CONFLICT);                               // unreviewed line
        var u = med.updateRecon(doc, r.id(), r.version(), List.of(new MedicationManagementService.LineInput("Med X", "", "", "patient_reported", "continue", "")));
        var done = med.completeRecon(doc, r.id(), u.version());
        assertThat(done.state()).isEqualTo("completed");
        kind(() -> med.updateRecon(doc, r.id(), done.version(), List.of()), Kind.CONFLICT);
        var q = med.requestRefill(ctx("ten_g1", "admin", "adm"), new MedicationManagementService.RefillInput("fac_a", "p9", null, "Med X", "refill", ""), "f1");
        assertThat(q.expired()).isNull();
        kind(() -> med.deny(doc, q.request().id(), q.request().version(), " "), Kind.INVALID);
        var ok = med.approve(doc, q.request().id(), q.request().version());
        assertThat(ok.request().state()).isEqualTo("approved");
        kind(() -> med.approve(ctx("ten_g1", "admin", "adm"), q.request().id(), ok.request().version()), Kind.FORBIDDEN);
    }

    @Test
    void cdsCatalogueStartsEmptyAndEvaluatesOnlyTheClinicsOwnBounds() {
        var admin = ctx("ten_g2", "admin", "adm");
        var doc = ctx("ten_g2", "clinician", "doc");
        assertThat(cds.list(admin, null, null, null, 50).items()).isEmpty();
        var none = cds.evaluateCriticalValue(doc, "fac_a", "K", new BigDecimal("9"));
        assertThat(none.configured()).isFalse();
        assertThat(none.alerts()).isEmpty();
        Map<String, String> p = new LinkedHashMap<>(); p.put("analyte", "K"); p.put("low", null); p.put("high", null);
        var r = cds.create(admin, new CdsRuleService.RuleInput("fac_a", "critical_value", "K rule", "critical", "msg", p), "c1");
        kind(() -> cds.activate(admin, r.id(), r.version()), Kind.NOT_CONFIGURED);                            // UNSET thresholds never activate
        Map<String, String> p2 = new LinkedHashMap<>(); p2.put("analyte", "K"); p2.put("low", "2"); p2.put("high", "5");
        var u = cds.update(admin, r.id(), r.version(), new CdsRuleService.UpdateInput("K rule", "critical", "msg", p2));
        var a = cds.activate(admin, r.id(), u.version());
        assertThat(cds.evaluateCriticalValue(doc, "fac_a", "k", new BigDecimal("5.1")).alerts()).extracting(CdsRuleService.Alert::direction).containsExactly("above_high");
        assertThat(cds.evaluateCriticalValue(doc, "fac_a", "K", new BigDecimal("5")).alerts()).isEmpty();
        var e = cds.update(admin, r.id(), a.version(), new CdsRuleService.UpdateInput("K rule", "critical", "msg", p2));
        assertThat(e.status()).isEqualTo("draft");                                                             // edit => not live
        assertThat(cds.evaluateCriticalValue(doc, "fac_a", "K", new BigDecimal("9")).configured()).isFalse();
        kind(() -> cds.create(doc, null, "c9"), Kind.FORBIDDEN);
    }
}
